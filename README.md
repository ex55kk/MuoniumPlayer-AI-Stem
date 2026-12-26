<h1 align="center"><img src="docs/header.svg" alt="MuoniumPlayer AI Stem · Fabric 四轨混音" width="100%"></h1>

**[构建客户端](#构建客户端)**　·　[模型与显卡](AI模型与GPU.md)　·　[调音教程](使用教程.md)　·　[一起听](https://github.com/ex55kk/mpsync-AI-Stem)　·　[修改记录](CHANGES.md)

练歌的时候，最难跟上的往往是第一句。先把原唱留到 **25%**，跟着找准进拍的位置，唱熟了再切到 **KTV**。伴奏还在，歌也不用从头放。

这是 [MuoniumPlayer](https://github.com/zihe114514/MuoniumPlayer-multiversion) 的非官方 Fabric 26.2 修改版。HTDemucs 在本机把整首歌分块处理，分出人声、鼓、贝斯和其他乐器。已处理的片段可以来回听，拖动滑块就能调音量。

| 想听什么 | 试试这样调 |
| --- | --- |
| 留一点原唱带着唱 | 选「弱人声模式」，人声 25%，伴奏 100% |
| 专门听鼓点 | 切到高级模式，保留鼓，把另外三轨拉到 0% |
| 和朋友一起唱 | 让房主切到 KTV，成员在「房间同步」里选择跟随。Paper 服用 [mpsync](https://github.com/ex55kk/mpsync-AI-Stem) |
| 对照原曲 | 四轨都调回 100%，播放器直接使用原始采样 |

## 构建客户端

`client/` 展示已合并改动的文本源码。原生库、字体、音效等 120 个二进制文件单列在 [文件清单](BINARY-FILES.md)。如需构建，请下载 [完整源码 ZIP](https://github.com/ex55kk/MuoniumPlayer-AI-Stem/releases/download/v26.2-stem.2/MuoniumPlayer-26.2-Fabric-Stem-source.zip)，按其中的 `BUILD-STEM.md` 操作，或按下方步骤从上游重建。

> [!NOTE]
> [下载客户端 JAR](https://github.com/ex55kk/MuoniumPlayer-AI-Stem/releases/download/v26.2-stem.2/MuoniumPlayer-26.2-Fabric-Stem.jar) · [浏览源码](client/) · [源码包、第三方源码与 SHA-256](https://github.com/ex55kk/MuoniumPlayer-AI-Stem/releases/tag/v26.2-stem.2)
>
> 只玩单人时，无需安装服务端插件。

准备 Git、Python 3.10+ 和 JDK 25，设置好 `JAVA_HOME`。把仓库解压到较短的路径，在根目录运行

```shell
python build.py
```

[构建脚本](build.py) 会新建 `work/`，拉取[固定版本](CHANGES.md)的上游源码，应用 `changes.patch`，再复制 `overlay/` 文件并构建、测试 Fabric 26.2。首次运行需要联网。重跑前先移走旧的 `work/`。

1. 到 `work/26.2/fabric/build/libs/` 取主 JAR。
2. 在 Fabric 26.2 实例装好 Fabric API，把旧版 MuoniumPlayer 移出 `mods/`，再放入新 JAR。本地验证用的是 Loader 0.19.3 和 Fabric API 0.158.0+26.2。
3. 进游戏按 <kbd>右 Shift</kbd>，点底栏的麦克风，打开「模型与缓存 → 下载模型及运行组件」。先用 CPU 试听也可以。Windows 游戏内 GPU 安装器另需用户版 Python 3.13 x64。

## 第一首歌

挑一首能完整播放的歌，选「弱人声模式」。如果开头还是原唱，先看进度有没有追上播放位置。模型还没算到的部分会先播原声，分轨跟上后才淡入。KTV 模式偶尔也会留下和声或混响。

[查看全部预设](使用教程.md#单人调音)　·　[确认是否用上显卡](AI模型与GPU.md#运行与排障)　·　[和朋友同步](使用教程.md#房间同步)

> [!WARNING]
> 分轨缓存可以还原音频。分享整合包前，请排除 `config/muonium/stem-cache-v1/`，并单独检查播放器缓存和账户数据。

## 发布范围

[查看客户端二进制再分发核查记录](REDISTRIBUTION.md)，包括各平台实际许可、构建差异和待核实事项。

客户端 JAR 已随 v26.2-stem.2 发布。模型、歌曲、CUDA 运行库和游戏本体均未包含。上游完整构建另含 [Folia Sonnet 改编代码](https://github.com/zihe114514/MuoniumPlayer-multiversion/tree/9068ce7c052a09e5563a2272ff79704e9d5d5c6c/muonium-common/src/main/resources/META-INF/licenses/folia-sonnet)（AGPL-3.0）、Rhino（MPL-2.0）及 [FFmpeg 原生依赖](https://github.com/zihe114514/MuoniumPlayer-multiversion/tree/9068ce7c052a09e5563a2272ff79704e9d5d5c6c/native/ffmpeg/licenses)。上游自带的 `widevine_device.wvd` 也包含在构建和源码包内。其再分发授权、整体许可及原生依赖对应源码仍有待核实。

## 许可与署名

由 [ex55kk](https://github.com/ex55kk) 维护的非官方修改版。原作 © 2026 MuoniumPlayer Team（云杉、心事抱抱、N0ne、eyz2021）。保留原作者和贡献者署名。与上游团队、Mojang、Microsoft 及音乐平台无官方隶属或背书关系。仅用于获授权的音源，请遵守各平台条款。

本仓库的分轨改动采用 [Apache-2.0](LICENSE)。请随再分发保留 [NOTICE](NOTICE)、原许可及署名，显著标明后续修改。上游基线和文件清单见 [CHANGES.md](CHANGES.md)。第三方代码及资源仍按各自的许可证授权。

另见 [26.2 原版声明](UPSTREAM.txt)、[内嵌房间引擎许可](mpsync-LICENSE)与[房间引擎署名](mpsync-NOTICE)。修改记录涵盖实时混音、设备选择、缓存、安装器、房间协议及测试。双客户端实际试听尚未验证。
