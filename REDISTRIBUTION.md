# Fabric 26.2 客户端再分发核查

[← MuoniumPlayer](README.md)　/　[改动清单](CHANGES.md)　/　[许可](LICENSE)　/　[署名](NOTICE)

> [!IMPORTANT]
> **完整二进制尚未通过发布核查。** 本仓库发布补丁、独立新增代码和说明，未授予任何额外的第三方权利。

| 核查范围 | 本地客户端构建 |
| --- | --- |
| 记录日期 | 2026-12-17 |
| 上游 | `9068ce7c052a09e5563a2272ff79704e9d5d5c6c` |
| AI Stem | `be73bb0695d256d0deeabc22e7c72a84614e45f3` |

[歌词渲染](#folia-sonnet)　·　[音频与运行库](#ffmpeg-与运行库)　·　[发布边界](#复核及发布边界)

## Folia Sonnet

[原作许可](https://github.com/chthollyphile/folia-major/blob/ccfe8214050af8df969ed4c7fade522127ee5160/LICENSE)与包内 AGPL-3.0.txt 在统一换行、去除首尾空白后相同。保留原作者 chthollyphile 及 Folia 贡献者署名。上游 [Sonnet 声明](https://github.com/zihe114514/MuoniumPlayer-multiversion/blob/9068ce7c052a09e5563a2272ff79704e9d5d5c6c/muonium-common/src/main/resources/META-INF/licenses/folia-sonnet/NOTICE.txt)列明移植和改编。本分支未修改该模块。WorldLyricsRenderer 直接调用 SonnetCanvasRenderer.render，SonnetProgram 引用播放器的歌词对象；仅凭文件分目录无法确认是独立聚合。

依 [AGPL 第 5、6、13 条](https://spdx.org/licenses/AGPL-3.0-only.html)，若构成一个受其约束的组合作品，需要按相应条款授权整体、标明改动和日期，向二进制接收者同时提供可用于修改、构建、安装和运行的对应源码与脚本。若修改版支持用户通过网络远程交互，还应核对向这些用户显著提供免费源码获取入口的义务。网络请求本身不足以判断适用范围。

需要核实与 Minecraft、其他依赖结合的授权兼容性，或取得覆盖有关权利人的额外许可。核查的原作许可、README 及移植说明中未见相应的 Minecraft 链接例外。不能以本分支的 Apache-2.0 声明覆盖这些要求。不得将游戏代码作为对应源码代为公开。

## FFmpeg 与运行库

从实际加载的内嵌运行包及 Android ZIP 逐项核验了 Windows x64 的 62 个文件和 Android arm64 的 11 个文件。十个 FFmpeg 核心共享库的配置均包含 --disable-gpl、--disable-nonfree 与 --enable-shared。按需获取的平台组件不在本次十库检查中。

| 平台 | 实际许可标识 | 构建核查 |
|---|---|---|
| Windows x64 | [LGPL 2.1 或更高版本](https://spdx.org/licenses/LGPL-2.1-or-later.html) | Schannel、zlib，五个库经过更名和导入表调整。当前默认脚本使用 OpenSSL，尚需对应 Schannel 的实际构建步骤和修改记录 |
| Android arm64 | [LGPL 3 或更高版本](https://spdx.org/licenses/LGPL-3.0-or-later.html) | OpenSSL、zlib，开启 version3。构建报告中两项输入散列均与现有文件不同，需找回原输入或从公开配方重新构建并验证 |

| Android 输入 | 原报告 SHA-256 | 当前上游文件 SHA-256 |
|---|---|---|
| sources.lock.json | `7c4a070035deff11709db94ea4300e6bf330e74947f4c306e22b38c6081662af` | `6c7526502182a56dd24fd80301672eda30cadbaef3ac64de103321f57e74ec7c` |
| capabilities.json | `5557c617b78a2a956ff1dcfa94552e9fa05ce1a0930d823c06ea36831eb718e6` | `44e655b1dbfd4c1aa5d0b18a97e38af45c720799e0e4dfde0e81b347b1234412` |

[上游配方与锁文件](https://github.com/zihe114514/MuoniumPlayer-multiversion/tree/9068ce7c052a09e5563a2272ff79704e9d5d5c6c/native/ffmpeg)中列明的 [FFmpeg 8.1.2](https://ffmpeg.org/releases/ffmpeg-8.1.2.tar.xz)、[OpenSSL 3.5.7](https://github.com/openssl/openssl/releases/download/openssl-3.5.7/openssl-3.5.7.tar.gz)及 [zlib 1.3.1](https://zlib.net/fossils/zlib-1.3.1.tar.gz) 源码包均通过本地 SHA-256 复核。默认 DTLS 补丁可通过配方校验应用。以上仅说明源码包和补丁与当前锁文件匹配。

按 [FFmpeg 发布建议](https://ffmpeg.org/legal.html)及对应 LGPL 版本，需一并提供许可文本、显著声明、实际库源码、补丁及构建材料。应允许为个人使用修改、为调试修改而逆向工程。选择共享库替换途径时须允许替换接口兼容的修改版，或按适用条款提供重新链接所需材料。上游有哈希校验和原生库暂存流程，尚需验证兼容修改版可替换或可重链接。发布时应把源码和获取说明放在下载页，保留相应访问途径。

还需核实 [Microsoft Visual C++ 运行库再分发资格](https://learn.microsoft.com/en-us/cpp/windows/redistributing-visual-cpp-files)，包内实际包含 msvcp140.dll、vcruntime140.dll、ucrtbase.dll 等。须核对各文件适用条款和来源，或改为系统先决条件并实测干净环境。Rhino 1.7.15 依 [MPL 2.0](https://www.mozilla.org/en-US/MPL/2.0/) 保留许可与源码入口，命名空间重定位见上游 26.2/fabric/build.gradle。其他捆绑代码、字体及素材也应保留各自的许可依据。

## 复核及发布边界

运行 build.py 在固定上游版本应用本分支变更。新增许可资源位于 overlay/muonium-common/src/main/resources/META-INF/licenses/ai-stem。原有 Folia 声明和嵌套 FFmpeg 许可仍在原位置。当前没有更改音频、歌词、GPU、网络或原生库功能。补丁源码及说明可以独立获取。以上事项核实完成前不在 Release 中分发整合 JAR。
