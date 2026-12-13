#  SkyKey

SkyKey 是一款专为《光遇》（Sky: Children of the Light）玩家打造的开源辅助工具，让你在手机上也能享受极致的弹琴体验。

##  下载与安装

请前往右侧的 [**Releases 页面**](../../releases/latest) 下载最新版本的 `skykey-signed.apk` 并安装到你的安卓设备上。

> 最低支持 Android 5.0 (API 21)，支持横屏体验。

##  核心特性

-  **无损高音质**：内置纯净 PCM 音频采样，并通过 SoundPool 引擎实现极低延迟的连击播放。
-  **实时合成器**：不想听原声？内置正弦波、方波、锯齿波、三角波合成器，支持调节 Attack、Decay、失谐与颤音。
-  **实体键盘支持**：完美映射光遇键位（`U / J / N` 及其向右延伸的按键），自动兼容大小写锁定与 Shift 键。
-  **个性化外观**：全屏 RGB 调色盘，自由定义背景色与琴键的发光颜色。
-  **自由缩放**：遇到不同屏幕比例或 DPI，可实时调整键盘与侧边栏大小。
-  **自动保存**：你的所有调色、缩放、合成器参数都会被自动记录。

##  开发者编译指南

如果你想自己动手编译，或者基于此项目二次开发：

### 环境准备
本项目使用纯命令行构建（Termux 等环境适用）。
确保安装好以下依赖：`openjdk-17`、`android-tools`、`aapt2`、`d8`、`zipalign`、`apksigner`。

### 编译步骤
```bash
# 克隆仓库
git clone git@github.com:ixix-info/skykey.git
cd skykey

# 赋予脚本执行权限并运行构建脚本
chmod +x build.sh
./build.sh
```

编译成功后，APK 文件将生成在 build/skykey-signed.apk。

 开源协议

本项目基于 MIT License 开源，欢迎提交 PR 或 Issue！

---

## ⚠️ 免责声明

1. **本软件为第三方非官方工具**，与 **Thatgamecompany (TGC)**、**网易 (NetEase)** 无任何从属或授权关系。游戏相关版权归原公司所有。
2. 本软件按 **“现状 (As-Is)”** 提供，不对稳定性、可靠性提供保证。使用本工具产生的任何风险（如账号异常、数据丢失等）由用户自行承担。
3. 本项目涉及的第三方编译资源（如**阿里云镜像提供的 android.jar** 等）不提供任何安全性与可用性保证。

详细条款请参阅 [DISCLAIMER.md](DISCLAIMER.md)。
