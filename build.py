#!/usr/bin/env python3
"""通用 Android APK 构建脚本 (Python3 + TOML + 本地 AAR 支持)

用法:
    python3 build.py [--config build.conf.toml] [--verbose] [--app-name NAME] ...

优先级: CLI 参数 > 环境变量 > TOML 配置 > 脚本默认值
"""

import argparse
import os
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

# ---- TOML 读取: 3.11+ 内置 tomllib，否则回退到 tomli ----
try:
    import tomllib
except ImportError:
    try:
        import tomli as tomllib
    except ImportError:
        print("❌ 需要 tomllib (Python 3.11+) 或 tomli (pip install tomli)",
              file=sys.stderr)
        sys.exit(1)

SCRIPT_DIR = Path(__file__).resolve().parent

ANDROID_NS = "http://schemas.android.com/apk/res/android"
TOOLS_NS = "http://schemas.android.com/tools"

DEFAULT_CONFIG = {
    "app": {"name": "", "package": ""},
    "paths": {
        "source_dir": "java",
        "res_dir": "res",
        "manifest": "AndroidManifest.xml",
        "build_dir": "build",
        "output_apk": "",
    },
    "sdk": {
        "android_jar": "~/android-sdk/android.jar",
        "android_jar_url": "https://mirrors.aliyun.com/android.googlesource.com/prebuilts/sdk/31/system/android.jar",
    },
    "signing": {
        "keystore": "~/.android/debug.keystore",
        "alias": "androiddebugkey",
        "store_pass": "android",
        "key_pass": "android",
        "dname": "CN=Android Debug,O=Android,C=US",
    },
    "build": {
        "verbose": False,
        "java_version": 8,
        "min_api": 21,
    },
    "dependencies": {
        "local_aars": [],
        "local_jars": [],
    },
}

# 环境变量 → 配置点号路径
ENV_MAP = {
    "APP_NAME": "app.name",
    "PACKAGE": "app.package",
    "SOURCE_DIR": "paths.source_dir",
    "RES_DIR": "paths.res_dir",
    "MANIFEST": "paths.manifest",
    "BUILD_DIR": "paths.build_dir",
    "OUTPUT_APK": "paths.output_apk",
    "ANDROID_JAR": "sdk.android_jar",
    "ANDROID_JAR_URL": "sdk.android_jar_url",
    "KEYSTORE": "signing.keystore",
    "KS_ALIAS": "signing.alias",
    "KS_PASS": "signing.store_pass",
    "KEY_PASS": "signing.key_pass",
    "KS_DNAME": "signing.dname",
    "MIN_API": "build.min_api",
}

# CLI 参数名 → 配置点号路径
CLI_MAP = {
    "app_name": "app.name",
    "package": "app.package",
    "source_dir": "paths.source_dir",
    "res_dir": "paths.res_dir",
    "manifest": "paths.manifest",
    "build_dir": "paths.build_dir",
    "output_apk": "paths.output_apk",
    "android_jar": "sdk.android_jar",
    "android_jar_url": "sdk.android_jar_url",
    "keystore": "signing.keystore",
    "ks_alias": "signing.alias",
    "ks_pass": "signing.store_pass",
    "key_pass": "signing.key_pass",
    "ks_dname": "signing.dname",
    "min_api": "build.min_api",
}

# 需要自动展开为绝对 Path 的字段
PATH_FIELDS = (
    "paths.source_dir",
    "paths.res_dir",
    "paths.manifest",
    "paths.build_dir",
    "paths.output_apk",
    "sdk.android_jar",
    "signing.keystore",
)


# ============================================================
# 通用工具
# ============================================================

def log(msg, verbose_only=False, cfg=None):
    if verbose_only and cfg is not None and not cfg.get("build", {}).get("verbose", False):
        return
    print(msg, flush=True)


def expand_path(p: str) -> Path:
    """展开 ~ 和 $VAR，相对路径以脚本目录为基准。"""
    p = os.path.expanduser(os.path.expandvars(p))
    path = Path(p)
    if not path.is_absolute():
        path = (SCRIPT_DIR / path).resolve()
    return path


def deep_merge(base: dict, override: dict) -> dict:
    result = {k: (v.copy() if isinstance(v, dict) else v)
              for k, v in base.items()}
    for k, v in override.items():
        if k in result and isinstance(result[k], dict) and isinstance(v, dict):
            result[k] = deep_merge(result[k], v)
        else:
            result[k] = v
    return result


def set_nested(cfg: dict, dotted_key: str, value):
    keys = dotted_key.split(".")
    node = cfg
    for k in keys[:-1]:
        node = node.setdefault(k, {})
    node[keys[-1]] = value


def get_nested(cfg: dict, dotted_key: str, default=None):
    node = cfg
    for k in dotted_key.split("."):
        if not isinstance(node, dict) or k not in node:
            return default
        node = node[k]
    return node


def expand_all_paths(cfg: dict):
    """配置合并完成后，统一把路径字段展开为绝对 Path。"""
    for dotted in PATH_FIELDS:
        value = get_nested(cfg, dotted)
        if isinstance(value, str) and value:
            set_nested(cfg, dotted, expand_path(value))
        elif isinstance(value, Path):
            set_nested(cfg, dotted, expand_path(str(value)))


def run(cmd, cwd=None, check=True, cfg=None, capture=False):
    cmd = [str(c) for c in cmd]
    log(f"  $ {' '.join(cmd)}", verbose_only=True, cfg=cfg)
    kw = {"cwd": cwd, "capture_output": capture, "text": capture}
    result = subprocess.run(cmd, **kw)
    if check and result.returncode != 0:
        print(f"❌ 命令失败: {cmd[0]} (rc={result.returncode})",
              file=sys.stderr)
        if capture and result.stderr:
            print(result.stderr, file=sys.stderr)
        sys.exit(1)
    return result


# ============================================================
# 配置加载
# ============================================================

def load_toml_config(path: Path) -> dict:
    if not path.exists():
        print(f"⚠️  配置文件不存在: {path} (使用默认值)", file=sys.stderr)
        return {}
    print(f">>> 加载配置: {path}")
    with path.open("rb") as f:
        return tomllib.load(f)


def load_env_overrides() -> dict:
    overrides = {}
    for env, dotted in ENV_MAP.items():
        if env in os.environ:
            set_nested(overrides, dotted, os.environ[env])
    return overrides


def load_cli_overrides(args) -> dict:
    overrides = {}
    for cli_key, dotted in CLI_MAP.items():
        value = getattr(args, cli_key, None)
        if value is not None:
            set_nested(overrides, dotted, value)
    if args.verbose:
        set_nested(overrides, "build.verbose", True)
    return overrides


def build_config(args) -> dict:
    cfg = deep_merge(DEFAULT_CONFIG, {})
    config_path = expand_path(args.config)
    cfg = deep_merge(cfg, load_toml_config(config_path))
    cfg = deep_merge(cfg, load_env_overrides())
    cfg = deep_merge(cfg, load_cli_overrides(args))
    expand_all_paths(cfg)
    return cfg


# ============================================================
# 依赖检查 & SDK
# ============================================================

def check_dependencies():
    required = {
        "javac": "openjdk-17",
        "keytool": "openjdk-17",
        "aapt2": "aapt2",
        "d8": "d8",
        "zipalign": "zipalign",
        "apksigner": "apksigner",
        "zip": "zip",
        "wget": "wget",
    }
    missing = [c for c in required if shutil.which(c) is None]
    if missing:
        print("❌ 缺少依赖:", file=sys.stderr)
        for c in missing:
            print(f"   - {c}  (Termux: pkg install {required[c]})",
                  file=sys.stderr)
        return False
    return True


def ensure_android_jar(jar_path: Path, jar_url: str, cfg: dict) -> bool:
    if jar_path.exists() and jar_path.stat().st_size >= 10_000_000:
        log(f"✅ android.jar 已存在: {jar_path}")
        return True
    log(">>> 下载 android.jar (~54MB) ...")
    jar_path.parent.mkdir(parents=True, exist_ok=True)
    run(["wget", "-q", "-O", str(jar_path), jar_url], check=False, cfg=cfg)
    if not jar_path.exists() or jar_path.stat().st_size < 10_000_000:
        print(f"❌ android.jar 下载失败或损坏: {jar_path}", file=sys.stderr)
        return False
    log("✅ android.jar 下载完成")
    return True


# ============================================================
# Manifest / R 相关
# ============================================================

def extract_package(manifest: Path) -> str:
    content = manifest.read_text(encoding="utf-8")
    m = re.search(r'package\s*=\s*"([^"]+)"', content)
    return m.group(1) if m else ""


def extract_app_name(manifest: Path, res_dir: Path) -> str:
    content = manifest.read_text(encoding="utf-8")
    # 1) 字面量
    m = re.search(r'android:label\s*=\s*"([^"@][^"]*)"', content)
    if m:
        return m.group(1)
    # 2) @string 引用
    m = re.search(r'android:label\s*=\s*"@string/([^"]+)"', content)
    if m:
        strings_xml = res_dir / "values" / "strings.xml"
        if strings_xml.exists():
            s = strings_xml.read_text(encoding="utf-8")
            m2 = re.search(
                rf'<string\s+name\s*=\s*"{re.escape(m.group(1))}"[^>]*>(.*?)</string>',
                s, re.DOTALL)
            if m2:
                return m2.group(1).strip()
    return ""


# ============================================================
# 本地依赖处理
# ============================================================

def load_local_deps(cfg: dict):
    dep_cfg = cfg.get("dependencies", {}) or {}
    aars = [expand_path(p) for p in dep_cfg.get("local_aars", []) if p]
    jars = [expand_path(p) for p in dep_cfg.get("local_jars", []) if p]
    for p in aars + jars:
        if not p.exists():
            print(f"❌ 依赖文件不存在: {p}", file=sys.stderr)
            sys.exit(1)
    return aars, jars


def unpack_aars(aar_paths: list, work_dir: Path):
    """解包 AAR，返回 (classes_jars, res_dirs, manifests, packages)"""
    classes_jars, res_dirs, manifests, packages = [], [], [], []
    for aar in aar_paths:
        target = work_dir / aar.stem
        if target.exists():
            shutil.rmtree(target)
        target.mkdir(parents=True)
        with zipfile.ZipFile(aar) as z:
            z.extractall(target)

        cj = target / "classes.jar"
        if cj.exists():
            classes_jars.append(cj)
        libs = target / "libs"
        if libs.exists():
            classes_jars.extend(libs.glob("*.jar"))
        res = target / "res"
        if res.exists() and any(res.iterdir()):
            res_dirs.append(res)
        mf = target / "AndroidManifest.xml"
        if mf.exists():
            manifests.append(mf)
            pkg = extract_package(mf)
            if pkg:
                packages.append(pkg)
    return classes_jars, res_dirs, manifests, packages


def merge_manifests(main_manifest: Path, lib_manifests: list, out: Path) -> Path:
    """把库 <application> 子元素按 (tag, android:name) 去重后追加到主 Manifest。"""
    if not lib_manifests:
        return main_manifest
    ET.register_namespace("android", ANDROID_NS)
    ET.register_namespace("tools", TOOLS_NS)
    main_tree = ET.parse(main_manifest)
    main_app = main_tree.getroot().find("application")
    if main_app is None:
        return main_manifest

    name_attr = f"{{{ANDROID_NS}}}name"

    def _key(elem):
        return (elem.tag, elem.get(name_attr))

    existing = {_key(e) for e in main_app}
    for lm in lib_manifests:
        try:
            lib_app = ET.parse(lm).getroot().find("application")
        except ET.ParseError:
            continue
        if lib_app is None:
            continue
        for child in lib_app:
            k = _key(child)
            if k not in existing:
                main_app.append(child)
                existing.add(k)

    out.parent.mkdir(parents=True, exist_ok=True)
    main_tree.write(out, encoding="utf-8", xml_declaration=True)
    return out


# ============================================================
# 资源编译 / Java 编译
# ============================================================

def compile_all_resources(res_dirs: list, build_dir: Path, cfg) -> list:
    """逐个 res 目录 compile，返回 zip 列表（aapt2 link 接受多个）。"""
    if not res_dirs:
        empty = build_dir / "_empty_res"
        empty.mkdir(exist_ok=True)
        out = build_dir / "compiled_res_empty.zip"
        run(["aapt2", "compile", "--dir", empty, "-o", out], cfg=cfg)
        return [out]
    outs = []
    for i, res_dir in enumerate(res_dirs):
        out = build_dir / f"compiled_res_{i}.zip"
        run(["aapt2", "compile", "--dir", res_dir, "-o", out], cfg=cfg)
        outs.append(out)
    return outs


def detect_javac_flags(java_version: int):
    """根据 JDK 版本选 --release (9+) 或 -source/-target (8)。"""
    try:
        help_out = subprocess.run(["javac", "--help"],
                                  capture_output=True, text=True)
        help_text = help_out.stdout + help_out.stderr
    except FileNotFoundError:
        help_text = ""
    if "--release" in help_text:
        return ["--release", str(java_version), "-nowarn"]
    return ["-source", str(java_version), "-target", str(java_version),
            "-nowarn"]


# ============================================================
# 主流程
# ============================================================

def parse_args():
    ap = argparse.ArgumentParser(
        description="通用 Android APK 构建脚本 (Python3 + TOML)")
    ap.add_argument("--config", default="build.conf.toml",
                    help="TOML 配置文件 (默认 build.conf.toml)")
    for name in ("app-name", "package", "source-dir", "res-dir", "manifest",
                 "build-dir", "output-apk", "android-jar", "android-jar-url",
                 "keystore", "ks-alias", "ks-pass", "key-pass", "ks-dname",
                 "min-api"):
        ap.add_argument(f"--{name}", default=None)
    ap.add_argument("--verbose", action="store_true",
                    help="打印每条执行的命令")
    return ap.parse_args()


def main():
    args = parse_args()
    cfg = build_config(args)

    manifest = get_nested(cfg, "paths.manifest")
    source_dir = get_nested(cfg, "paths.source_dir")
    res_dir = get_nested(cfg, "paths.res_dir")
    build_dir = get_nested(cfg, "paths.build_dir")
    android_jar = get_nested(cfg, "sdk.android_jar")
    keystore = get_nested(cfg, "signing.keystore")

    if not manifest.exists():
        print(f"❌ 找不到 AndroidManifest.xml: {manifest}", file=sys.stderr)
        sys.exit(1)
    if not source_dir.exists():
        print(f"❌ 找不到源码目录: {source_dir}", file=sys.stderr)
        sys.exit(1)

    package = get_nested(cfg, "app.package") or extract_package(manifest)
    if not package:
        print("❌ 无法检测包名，请在配置中设置 [app].package",
              file=sys.stderr)
        sys.exit(1)
    if not get_nested(cfg, "app.package"):
        log(f">>> 自动检测包名: {package}")

    app_name = (get_nested(cfg, "app.name")
                or extract_app_name(manifest, res_dir)
                or package.rsplit(".", 1)[-1])
    if not get_nested(cfg, "app.name"):
        log(f">>> 自动检测应用名: {app_name}")

    output_apk_raw = get_nested(cfg, "paths.output_apk")
    output_apk = (output_apk_raw if output_apk_raw
                  else build_dir / f"{app_name}-signed.apk")

    # ---- 打印配置 ----
    log("")
    log(">>> 构建配置:")
    rows = [
        ("app.name", app_name),
        ("app.package", package),
        ("paths.source_dir", source_dir),
        ("paths.res_dir", res_dir),
        ("paths.manifest", manifest),
        ("paths.build_dir", build_dir),
        ("sdk.android_jar", android_jar),
        ("signing.keystore", keystore),
        ("paths.output_apk", output_apk),
        ("build.min_api", get_nested(cfg, "build.min_api", 21)),
    ]
    for k, v in rows:
        log(f"    {k:22s} = {v}")
    log("")

    # ---- 1) 依赖检查 ----
    log(">>> 1/10 检查依赖")
    if not check_dependencies():
        log("⚠️  依赖不完整，仍将尝试构建")
    else:
        log("✅ 依赖检查通过")

    # ---- 2) android.jar ----
    log(">>> 2/10 检查 android.jar")
    if not ensure_android_jar(android_jar,
                              get_nested(cfg, "sdk.android_jar_url"), cfg):
        sys.exit(1)

    # ---- 3) 清理 ----
    log(f">>> 3/10 清理构建目录: {build_dir}")
    if build_dir.exists():
        shutil.rmtree(build_dir)
    (build_dir / "gen").mkdir(parents=True)
    (build_dir / "classes").mkdir(parents=True)

    # ---- 4) 加载并解包本地依赖 ----
    log(">>> 4/10 加载本地依赖")
    aar_paths, local_jars = load_local_deps(cfg)
    deps_dir = build_dir / "_deps"
    deps_dir.mkdir(exist_ok=True)
    aar_classes_jars, aar_res_dirs, lib_manifests, lib_packages = \
        unpack_aars(aar_paths, deps_dir)
    all_jars = list(local_jars) + list(aar_classes_jars)
    lib_packages = list(dict.fromkeys(lib_packages))  # 保序去重

    if aar_paths or local_jars:
        log(f"    AAR: {len(aar_paths)}  JAR: {len(local_jars)}")
        for p in lib_packages:
            log(f"    extra package: {p}")
    else:
        log("    (无本地依赖)")

    # ---- 5) Manifest 合并 ----
    log(">>> 5/10 Manifest 合并")
    merged_manifest = manifest
    if lib_manifests:
        merged_manifest = build_dir / "AndroidManifest.merged.xml"
        merged_manifest = merge_manifests(manifest, lib_manifests,
                                          merged_manifest)
        log(f"    已合并 {len(lib_manifests)} 个库 Manifest → {merged_manifest}")
    else:
        log("    (无库 Manifest，使用原文件)")

    # ---- 6) 编译资源 ----
    log(">>> 6/10 编译资源 (aapt2 compile)")
    all_res_dirs = []
    if res_dir.exists() and any(res_dir.iterdir()):
        all_res_dirs.append(res_dir)
    all_res_dirs += aar_res_dirs
    compiled_res_zips = compile_all_resources(all_res_dirs, build_dir, cfg)
    log(f"    编译了 {len(compiled_res_zips)} 个资源包")

    # ---- 7) 链接资源 ----
    log(">>> 7/10 链接资源 (aapt2 link)")
    unsigned_apk = build_dir / "unsigned.apk"
    link_cmd = ["aapt2", "link",
                "-o", unsigned_apk,
                "-I", android_jar,
                "--manifest", merged_manifest,
                "--java", build_dir / "gen"]
    for pkg in lib_packages:
        link_cmd += ["--extra-packages", pkg]
    link_cmd += [str(z) for z in compiled_res_zips]
    run(link_cmd, cfg=cfg)

    # ---- 8) 编译 Java ----
    log(">>> 8/10 编译 Java (javac)")
    sources = [str(p) for p in source_dir.rglob("*.java")]
    sources += [str(p) for p in (build_dir / "gen").rglob("*.java")]
    if not sources:
        print("❌ 未找到任何 .java 文件", file=sys.stderr)
        sys.exit(1)
    sources_file = build_dir / "sources.txt"
    sources_file.write_text("\n".join(sources) + "\n", encoding="utf-8")

    java_version = int(get_nested(cfg, "build.java_version", 8))
    javac_flags = detect_javac_flags(java_version)

    cp_parts = [str(android_jar)] + [str(j) for j in all_jars]
    cp = os.pathsep.join(cp_parts)

    run(["javac", *javac_flags,
         "-cp", cp,
         "-d", build_dir / "classes",
         f"@{sources_file}"], cfg=cfg)

    # ---- 9) DEX ----
    log(">>> 9/10 转换为 DEX (d8)")
    classes_jar = (build_dir / "classes.jar").resolve()
    run(["jar", "cf", classes_jar, "."],
        cwd=build_dir / "classes", cfg=cfg)

    min_api = int(get_nested(cfg, "build.min_api", 21))
    d8_cmd = ["d8",
              "--lib", android_jar,
              "--min-api", str(min_api),
              "--output", build_dir,
              classes_jar]
    # 所有依赖 JAR 作为程序输入（不是 --classpath）
    d8_cmd += [str(j) for j in all_jars]
    run(d8_cmd, cfg=cfg)

    # ---- 10) 打包 DEX、对齐、签名 ----
    log(">>> 10/10 打包 DEX、对齐、签名")
    for dex in sorted(build_dir.glob("classes*.dex")):
        run(["zip", "-uj", unsigned_apk, dex], cfg=cfg)

    aligned_apk = build_dir / "aligned.apk"
    run(["zipalign", "-f", "4", unsigned_apk, aligned_apk], cfg=cfg)

    if not keystore.exists():
        log(f">>> 生成新 keystore: {keystore}")
        keystore.parent.mkdir(parents=True, exist_ok=True)
        run(["keytool", "-genkeypair",
             "-keystore", keystore,
             "-alias", get_nested(cfg, "signing.alias"),
             "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
             "-storepass", get_nested(cfg, "signing.store_pass"),
             "-keypass", get_nested(cfg, "signing.key_pass"),
             "-dname", get_nested(cfg, "signing.dname")], cfg=cfg)

    output_apk.parent.mkdir(parents=True, exist_ok=True)
    run(["apksigner", "sign",
         "--ks", keystore,
         "--ks-key-alias", get_nested(cfg, "signing.alias"),
         "--ks-pass", f"pass:{get_nested(cfg, 'signing.store_pass')}",
         "--key-pass", f"pass:{get_nested(cfg, 'signing.key_pass')}",
         "--out", output_apk,
         aligned_apk], cfg=cfg)

    log("")
    log(f">>> 🎉 构建成功: {output_apk}")


if __name__ == "__main__":
    main()