# MuoniumPlayer AI Stem

Minecraft Java 26.2 · Fabric · Java 25

[MuoniumPlayer](https://github.com/zihe114514/MuoniumPlayer-multiversion) 的非官方源码补丁。通过 HTDemucs 对整首歌曲进行分块分离，实时调整人声与伴奏，或独立控制鼓、贝斯和其他乐器。支持原声旁路、KTV 预设、队列预处理和[多人房间同步](https://github.com/ex55kk/mpsync-AI-Stem)。

## 从源码构建

1. 准备 Git、Python 3.10+ 和 JDK 25，设置 JAVA_HOME。下载本仓库并解压到短路径。
2. 在仓库根目录运行 `python build.py`。脚本在新建的 work 目录获取指定的上游提交，应用 changes.patch、复制 overlay 中的新增源码，然后只构建和测试 Fabric 26.2。首次构建需要联网。重新构建前请自行移走原 work 目录。
3. 从 work/26.2/fabric/build/libs 取主 JAR。在 Fabric 26.2 实例安装 Fabric API，移出原版 MuoniumPlayer 后将新模组放入 mods。本地验证组合为 Loader 0.19.3 和 Fabric API 0.158.0+26.2。
4. 右 Shift 打开播放器，点击麦克风，进入「模型与缓存」。按[模型与显卡指南](AI模型与GPU.md)配置，再按[使用教程](使用教程.md)试听。Windows GPU 安装器需要用户版 Python 3.13 x64。分轨缓存可还原音频，请勿公开。

## 发布范围

[查看客户端二进制再分发核查记录](REDISTRIBUTION.md)，包括各平台实际许可、构建差异和待核实事项。

仓库只分发修改补丁与新增源码。模型、歌曲、CUDA 运行库、游戏本体和整合客户端 JAR 均未包含。上游完整构建另含 [Folia Sonnet 改编代码](https://github.com/zihe114514/MuoniumPlayer-multiversion/tree/9068ce7c052a09e5563a2272ff79704e9d5d5c6c/muonium-common/src/main/resources/META-INF/licenses/folia-sonnet)（AGPL-3.0）、Rhino（MPL-2.0）及 [FFmpeg 原生依赖](https://github.com/zihe114514/MuoniumPlayer-multiversion/tree/9068ce7c052a09e5563a2272ff79704e9d5d5c6c/native/ffmpeg/licenses)。整合产物再分发前需另行核对整体许可、依赖及对应源码供应条件。

## 许可与署名

由 [ex55kk](https://github.com/ex55kk) 维护的非官方修改版。原作 © 2026 MuoniumPlayer Team（云杉、心事抱抱、N0ne、eyz2021）。保留原作者和贡献者署名。与上游团队、Mojang、Microsoft 及音乐平台无官方隶属或背书关系。仅用于获授权的音源，请遵守各平台条款。

本仓库的分轨改动采用 [Apache-2.0](LICENSE)。请随再分发保留 [NOTICE](NOTICE)、原许可及署名，显著标明后续修改。上游基线和文件清单见 [CHANGES.md](CHANGES.md)。第三方代码及资源仍按各自的许可证授权。

另见 [26.2 原版声明](UPSTREAM.txt)、[内嵌房间引擎许可](mpsync-LICENSE)与[房间引擎署名](mpsync-NOTICE)。修改记录涵盖实时混音、设备选择、缓存、安装器、房间协议及测试。双客户端实际试听尚未验证。
