# =============================================================================
# SYNWAVE - tools/screenshots.py
# Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
# GPL-3.0-or-later - see LICENSE
# =============================================================================
"""Takes the screenshots of the README in docs/screenshots from the application running in an emulator: see .github/workflows/screenshots.yml."""
import subprocess
import time
import xml.etree.ElementTree as ElementTree
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs" / "screenshots"
APP = "es.electrohobby3d.synwave"


def adb(*arguments: str) -> bytes:
    return subprocess.run(["adb", *arguments], check=True, capture_output=True, timeout=180).stdout


def shell(*arguments: str) -> None:
    adb("shell", *arguments)


def nodes() -> list[ElementTree.Element]:
    """What is on the screen now, as Android describes it."""
    shell("uiautomator", "dump", "/sdcard/screen.xml")
    return list(ElementTree.fromstring(adb("exec-out", "cat", "/sdcard/screen.xml")).iter("node"))


def wait_for(text: str) -> ElementTree.Element:
    for _ in range(60):
        for node in nodes():
            if node.get("text", "").startswith(text):
                return node
        time.sleep(1)
    raise SystemExit(f"the screen never showed {text!r}: {[n.get('text') for n in nodes() if n.get('text')]}")


def capture(name: str, width: int) -> None:
    time.sleep(2)
    OUT.mkdir(parents=True, exist_ok=True)
    path = OUT / f"{name}.png"
    path.write_bytes(adb("exec-out", "screencap", "-p"))
    image = Image.open(path).convert("RGB")
    image.resize((width, round(image.height * width / image.width))).quantize(128).save(path, optimize=True)
    print(f"{path.name}: {path.stat().st_size} bytes")


def main() -> None:
    adb("install", "-r", str(ROOT / "wear" / "build" / "outputs" / "apk" / "debug" / "wear-debug.apk"))
    # A watch that has just booted goes back to its watch face; it is woken and the application is started until it stays.
    for _ in range(6):
        shell("input", "keyevent", "KEYCODE_WAKEUP")
        shell("am", "start", "-W", "-n", f"{APP}/.watch.MainActivity")
        time.sleep(10)
        if any(node.get("text") == "Not connected" for node in nodes()):
            break
    else:
        print(adb("logcat", "-d", "-t", "200", "AndroidRuntime:E", "ActivityTaskManager:I", "*:S").decode(errors="replace"))
    wait_for("Not connected")
    capture("watch", 320)


if __name__ == "__main__":
    main()
