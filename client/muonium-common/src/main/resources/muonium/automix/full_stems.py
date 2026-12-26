"""One job per process. Publish only final OLA frames, in drums/bass/other/vocals order."""
import gc
import os
import sys
import time
import subprocess
import numpy as np
import onnxruntime as ort

RATE = 44100


def gpu_budget(limit):
    if "CUDAExecutionProvider" not in ort.get_available_providers():
        return 0
    try:
        free = int(subprocess.check_output(
            ["nvidia-smi", "--query-gpu=memory.free", "--format=csv,noheader,nounits", "-i", "0"],
            timeout=4, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0)).strip())
        print("FREE", free, flush=True)
        return min(limit, max(0, free - 2048))
    except (OSError, ValueError, subprocess.SubprocessError):
        return 0


def session(model, threads, budget):
    opt = ort.SessionOptions()
    opt.intra_op_num_threads = max(1, min(threads, 16))
    opt.inter_op_num_threads = 1
    opt.add_session_config_entry("session.intra_op.allow_spinning", "0")
    opt.add_session_config_entry("session.inter_op.allow_spinning", "0")
    providers = ["CPUExecutionProvider"]
    if budget:
        if hasattr(ort, "preload_dlls") and os.name == "nt":
            ort.preload_dlls()
        providers.insert(0, ("CUDAExecutionProvider", dict(device_id=0,
            gpu_mem_limit=budget << 20, arena_extend_strategy="kSameAsRequested",
            cudnn_conv_algo_search="HEURISTIC", cudnn_conv_use_max_workspace="0")))
    engine = ort.InferenceSession(model, sess_options=opt, providers=providers)
    engine.disable_fallback()
    actual = engine.get_providers()[0]
    print("DEVICE", actual, budget if actual.startswith("CUDA") else 0, flush=True)
    return engine


def separate(source, rate, dest, model, mode, threads, limit, pause):
    budget = 0 if mode == "CPU" else gpu_budget(limit)
    if budget < 512:
        budget = 0
    try:
        engine = session(model, threads, budget)
    except Exception:
        if not budget:
            raise
        engine = session(model, threads, 0)
    inp = engine.get_inputs()[0]
    length = inp.shape[2]
    if not isinstance(length, int) or length < 1024 or inp.shape[1] != 2:
        raise ValueError("Unexpected HTDemucs input")
    # HTDemucs has a fixed ONNX input. Reduce staging on OOM, keep the required
    # tensor shape and fall back if even one fixed forward pass cannot fit.
    stride = length - length // 4
    total = (len(source) * RATE + rate - 1) // rate
    x = np.zeros((1, 2, length), np.float32)
    tail = None
    start = 0
    began = time.monotonic()
    with open(dest, "wb") as out:
        while start < total:
            while os.path.exists(pause):
                time.sleep(.15)
            count = min(length, total - start)
            x.fill(0)
            pos = np.arange(start, start + count, dtype=np.float64) * (rate / RATE)
            ix = pos.astype(np.int64)
            frac = (pos - ix).astype(np.float32)[:, None]
            a = source[ix].astype(np.float32)
            b = source[np.minimum(ix + 1, len(source)-1)].astype(np.float32)
            samples = a + (b-a)*frac
            if source.dtype.kind == "i":
                samples /= float(1 << (source.dtype.itemsize*8-1))
            x[0, :, :count] = samples.T
            try:
                result = engine.run(None, {inp.name: x})[0]
            except Exception:
                if engine.get_providers()[0] != "CUDAExecutionProvider":
                    raise
                del engine
                gc.collect()
                stride = length // 2
                print("RETRY", stride, flush=True)
                # The export cannot shrink its internal graph. Retry the same
                # time offset on the CPU without discarding committed frames.
                engine = session(model, threads, 0)
                result = engine.run(None, {inp.name: x})[0]
            if result.shape != (1, 4, 2, length) or not np.isfinite(result).all():
                raise ValueError("Invalid HTDemucs audio")
            y = result[0].transpose(2, 0, 1)
            if tail is not None:
                n = min(count, len(tail))
                ramp = (.5 - .5*np.cos(np.linspace(0, np.pi, n))).astype(np.float32)[:, None, None]
                y[:n] = tail[:n]*(1-ramp) + y[:n]*ramp
            emit = count if start + count == total else stride
            tail = y[emit:count].copy()
            np.ascontiguousarray(y[:emit], dtype="<f4").tofile(out)
            out.flush()
            start += emit
            print("FRAMES", start, total, round(start/RATE/max(.001, time.monotonic()-began), 2), flush=True)
        os.fsync(out.fileno())


if __name__ == "__main__":
    src, offset, frames, channels, rate, fmt, dest, model, mode, threads, limit, pause = sys.argv[1:]
    pcm = np.memmap(src, mode="r", dtype="<"+fmt, offset=int(offset), shape=(int(frames), int(channels)))
    separate(pcm, int(rate), dest, model, mode, int(threads), int(limit), pause)
