# SkyKey

SkyKey 是一款专为《光遇》（Sky: Children of the Light）玩家打造的开源辅助工具，让你在手机上也能完成弹琴、编曲、练习与自动演奏。

## 下载与安装

请前往右侧的 [**Releases 页面**](../../releases/latest) 下载最新版本的 `skykey-signed.apk` 并安装到安卓设备。

> 最低支持 Android 8.0 (API 26)，横屏体验。

## 核心特性

- **无损高音质**：内置纯净 PCM 音频采样，SoundPool 低延迟连击播放。
- **实时合成器**：正弦波、方波、锯齿波、三角波，支持调节 Attack、Decay、失谐与颤音。
- **实体键盘支持**：映射光遇键位（`U / J / N` 及其向右延伸），自动兼容大小写锁定与 Shift。
- **编曲与录制**：步进网格编辑、录制/播放/暂停继续、节拍器、步进与音符时长快捷调整。
- **练习模式**：步进、演示、跟练，支持 1.0 / 0.75 / 0.5 / 0.25 倍率与准确率统计。
- **曲谱导入导出**：支持 Sky Studio JSON、ABC1/5（含 `SKYKEY:` 元数据）、MusicXML、旧文本谱；支持从文件或网络 URL 导入。
- **自定义索引源**：可填写自备的索引 JSON 地址，按列表选择曲目下载导入；不内置第三方共享曲库。
- **个性化外观**：背景颜色 / 图片 / 视频，琴键、列表、侧边栏颜色可调，全屏 RGB 调色盘。
- **自由缩放**：可实时调整键盘与侧边栏大小，适配不同屏幕比例与 DPI。
- **自动保存**：调色、缩放、合成器参数与编曲内容自动记录。

## 开发者编译指南

项目使用纯命令行构建（Termux 等环境适用），依赖 `openjdk-17`、`android-tools`、`aapt2`、`d8`、`zipalign`、`apksigner`、`wget`。

```bash
git clone git@github.com:ixix-info/skykey.git
cd skykey
python3 build.py --verbose
termux-open build/skykey-signed.apk
```

构建配置见 build.conf.toml；本地依赖 JAR 放在 libs/ 并通过 [dependencies].local_jars 引入。APK 输出在 build/skykey-signed.apk。

开源协议

本项目基于 MIT License 开源，欢迎提交 PR 或 Issue。

---

⚠️ 免责声明

1. 本软件为第三方非官方工具，与 Thatgamecompany (TGC)、网易 (NetEase) 无任何从属或授权关系。游戏相关版权归原公司所有。
2. 本软件按 “现状 (As-Is)” 提供，不对稳定性、可靠性提供保证。使用本工具产生的任何风险（如账号异常、数据丢失等）由用户自行承担。
3. 网络导入仅提供通用下载与解析能力，不内置任何第三方共享曲库；请确保你拥有所导入曲谱的使用/分发授权。
4. 本项目涉及的第三方资源（如阿里云镜像提供的 android.jar、OkHttp/Okio 等）不提供任何安全性与可用性保证。

详细条款请参阅 DISCLAIMER.md。
