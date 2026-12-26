"""Usage: python test_full_stems.py path/to/htdemucs.onnx [AUTO|CUDA|CPU] [seconds]"""
import hashlib
import numpy as np
import pathlib
import subprocess
import sys
import tempfile

runner = pathlib.Path(__file__).resolve().parents[2]/"main/resources/muonium/automix/full_stems.py"
model = pathlib.Path(sys.argv[1]).resolve()
assert hashlib.sha256(model.read_bytes()).hexdigest() == "099b5be76c1f6922124d07f850250f39d1f33f254a0b8cc90f4ec0dfd0912329"
rate = 48000
seconds = int(sys.argv[3]) if len(sys.argv)>3 else 15
t = np.arange(rate*seconds+73)/rate
chord = sum(.08*np.sin(2*np.pi*f*t) for f in [110,220,330,554,659])
kick = .35*np.exp(-20*(t%.5))*np.sin(2*np.pi*55*t)
noise = np.random.default_rng(3).normal(size=len(t))*.08*np.exp(-40*(t%.25))
audio = np.stack([chord + kick + noise,.75*chord + kick - noise],axis=1).astype("<f4")
with tempfile.TemporaryDirectory() as tmp:
    root = pathlib.Path(tmp)
    src = root/"in.pcm"
    out = root/"out.pcm"
    audio.tofile(src)
    mode = sys.argv[2] if len(sys.argv)>2 else "AUTO"
    log = subprocess.check_output([sys.executable,"-I","-u",str(runner),str(src),"0",str(len(t)),"2",
        str(rate),"f4",str(out),str(model),mode,"2","2048",str(root/"pause")],text=True)
    print(log)
    if mode == "CUDA":
        assert "RETRY" not in log and "DEVICE CPUExecutionProvider" not in log
        assert "DEVICE CUDAExecutionProvider" in log
    if mode == "CPU":
        assert "DEVICE CPUExecutionProvider" in log
    y = np.fromfile(out,dtype="<f4").reshape(-1,4,2)
    assert len(y)==(len(t)*44100+rate-1)//rate
    assert np.isfinite(y).all()
    rms = np.sqrt(np.mean(y**2, axis=(0,2)))
    assert np.all(rms>1e-6)
    back = y.sum(axis=1)
    ref = np.interp(np.arange(len(y))/44100,t,audio[:,0])
    corr = np.corrcoef(back[:,0],ref)[0,1]
    print("shape",y.shape,"rms",rms,"reconstruction correlation",corr)
    assert corr>.8
    edges = [int(x.split()[1]) for x in log.splitlines() if x.startswith("FRAMES ")]
    assert len(edges)>1 and edges[-1]==len(y)
    for e in edges[:-1]:
        jump = np.max(abs(y[e]-y[e-1]))
        print("boundary",e,"delta",jump)
        assert jump < .2
