"""Rebuild only the Fabric 26.2 mod from the audited upstream revision and this overlay."""
from pathlib import Path
import os
import shutil
import subprocess

ROOT = Path(__file__).resolve().parent
BASE = "9068ce7c052a09e5563a2272ff79704e9d5d5c6c"
WORK = ROOT / "work"

def run(*args, cwd=ROOT):
    subprocess.run(args, cwd=cwd, check=True)

def apply_patch(target):
    run("git", "apply", "--whitespace=nowarn", ROOT / "changes.patch", cwd=target)
    shutil.copytree(ROOT / "overlay", target, dirs_exist_ok=True)

if __name__ == "__main__":
    if WORK.exists():
        raise SystemExit("Move the previous work directory before rebuilding.")
    run("git", "init", "--quiet", WORK)
    run("git", "config", "core.autocrlf", "false", cwd=WORK)
    run("git", "fetch", "--depth=1", "https://github.com/zihe114514/MuoniumPlayer-multiversion.git", BASE, cwd=WORK)
    run("git", "checkout", "--detach", "FETCH_HEAD", cwd=WORK)
    apply_patch(WORK)
    run(str(WORK / "26.2" / "gradlew.bat") if os.name == "nt" else "sh", *([] if os.name == "nt" else ["gradlew"]),
        "-PfabricOnly", "--configure-on-demand", ":fabric:jar", ":fabric:test", cwd=WORK / "26.2")
