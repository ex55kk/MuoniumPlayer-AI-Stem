# HTDemucs 模型与显卡设置

[← MuoniumPlayer](README.md)　/　[首次安装](#首次安装)　/　[Windows 显卡](#windows-nvidia)　/　[调音教程](使用教程.md)

**先放一首没处理过的歌。** 已经有缓存的歌不会启动模型，面板上的设备名可能是上一次的，也可能是空白。

| 使用方式 | 需要准备 |
| --- | --- |
| 先用 CPU 试听 | 游戏内下载模型和桌面运行组件，Windows 包自带 Python 3.11 |
| Windows 上用 NVIDIA 显卡 | 完成基础安装，再准备 Python 3.13 x64 和数 GB 可用空间 |
| 电脑不能联网下载依赖 | 在另一台 Windows x64 电脑上按[离线安装](#离线安装)准备依赖包 |

## 首次安装

1. 打开「AI 人声分离 → 模型与缓存」，点「下载模型及运行组件」。这会使用原项目的下载镜像和校验机制。分轨只需 HTDemucs 和桌面运行组件。若使用 Automix 节拍分析，仍按原版流程安装 Beat This!。
2. 默认模型目录在实例的 `config/muonium/models`，若以前在 Automix 修改过模型目录，会沿用原设置。模型名 `htdemucs.onnx`，大小 108,644,650 字节，SHA-256 为 `099b5be76c1f6922124d07f850250f39d1f33f254a0b8cc90f4ec0dfd0912329`。缓存键绑定该模型。下载失败时先检查网络，再重试。文件损坏时关闭游戏，将损坏模型移出该目录后再下载。
3. 原版 Windows 运行包解压在模型目录的 runtime 下，含 Python 3.11、NumPy 和 ONNX Runtime 1.29.0。该包已通过 CPU 推理测试。选择 AUTO 时若当前 Python 只提供 CPU，也会使用 CPU。
4. 选一首允许完整播放的歌曲，打开总开关。面板显示实际输出帧比例、处理倍速、最近一次推理设备和缓存占用。缓存命中不启动模型，因此设备可能为上一次使用的值或空白。

## Windows NVIDIA

本机用 RTX 5080 Laptop GPU、驱动 616.92、Python 3.13 和 ONNX Runtime GPU 1.29.0 完成 CUDA 实测。不要同时在同一虚拟环境混装 CPU 和 GPU 两种 ONNX Runtime 包。

### 游戏内安装

先完成上面的基础安装。用户目录默认位置安装了 Python 3.13 时，点击「安装 GPU 组件」再确认下载。先校验现有环境，齐全时直接复用。缺少依赖时从 PyPI 下载约 1.3 GB，遇到网络或索引错误会尝试清华镜像。两种来源都按随包清单核对 SHA-256。安装器会在实例 `config/muonium/stem-gpu` 创建独立环境。请预留数 GB 空间。安装成功后自动保存解释器路径并选择 AUTO。程序只在用户点击确认后安装，服务端无法触发。按钮全流程未经过游戏内点击实测。

### 离线安装

在联网的 Windows x64 电脑上打开含 [gpu-windows.txt](gpu-windows.txt) 的仓库根目录，准备 Python 3.13，在 PowerShell 中执行下方命令。把生成的整个 stem-gpu-wheels 文件夹放入目标实例的 config/muonium 目录，随后在面板点击安装。该目录存在时仅使用本地安装包。若包不齐全可补齐，或将目录移走以恢复在线安装。

```powershell
py -3.13 -m pip download --only-binary=:all: --require-hashes -r ./gpu-windows.txt -d ./stem-gpu-wheels
```

### 故障定位

查看 `config/muonium/gpu-install.log`。每次点击确认后覆盖记录，包含校验、创建环境或安装阶段和退出码。首次出现 check 失败后若继续安装且最后 check exit=0 ok，说明已经修复。日志不保存原始 pip 输出、用户路径或代理凭据。显示就绪后播放一首尚未分轨的歌曲，确认设备为 CUDA。面板初始显示横线或命中缓存时未显示 CUDA 属正常现象。

### 手动安装

在游戏关闭时，从实例根目录执行下列 PowerShell 命令。可用 Python 3.13 的真实路径代替 py -3.13。

```powershell
py -3.13 -m venv .\config\muonium\stem-gpu
.\config\muonium\stem-gpu\Scripts\python.exe -m pip install "onnxruntime-gpu[cuda,cudnn]==1.29.0" "numpy==2.5.5"
.\config\muonium\stem-gpu\Scripts\python.exe -c "import onnxruntime as o; print(o.get_available_providers())"
nvidia-smi
```

把 `config/muonium/stems.json` 中的 python 字段改为该 python.exe 的完整路径。JSON 中建议使用正斜线，如 D:/Games/MC/config/muonium/stem-gpu/Scripts/python.exe。保留其他字段不变。device 可设为 AUTO、CUDA 或 CPU。清空 python 字段后会重新使用原项目运行组件。不要填入网络下载的未知可执行文件。

## 运行与排障

- AUTO 和 CUDA 优先使用第一张 NVIDIA 卡。需能运行 nvidia-smi 且 Python 提供 `CUDAExecutionProvider`。检测失败、可用显存扣除 2 GiB 后不足 512 MiB、CUDA 加载或推理失败时可退回 CPU。实际设备以面板为准。
- `gpuMiB` 是 ONNX Runtime 的 CUDA 分配器预算，无法涵盖驱动、上下文、第三方工作区和游戏自身显存。建议先用 2048 MiB。若有卡顿可改用 CPU 或降低线程数。设置在下一项任务生效。
- 该 ONNX 模型的输入固定为 1 × 2 × 172032。显存错误时可以缩短每次提交的步幅，无法缩小网络内部固定张量。实现会从失败位置用 CPU 重试，原生进程异常退出则可重开 CPU 进程。不要把预算当作整进程显存硬限制。
- 测试中 1.23.2 在逆 DFT 节点加载失败。优先使用实测的 1.29.0。仅看到提供程序列表不足以证明实际执行，需处理未缓存的音频并观察设备。
- Linux x64 和 macOS ARM64 沿用原有桌面运行包路径，未实机验证。其他 Python 环境可手工配置。Windows 一键安装路径不适用于这两个系统。
