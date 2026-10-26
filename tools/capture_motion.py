"""Capture four actual held drags on this task's synthetic-photo emulator."""
import subprocess
import time
import re
from verify_emulator import adb, ADB, SERIAL, OUT, ui, photo_bounds, launch, screenshot, tap_text

assert adb("shell", "getprop", "ro.kernel.qemu").strip() == "1"
assert "PhotoDrift_API37" in adb("emu", "avd", "name")
launch()
try:
    photo_bounds()
except StopIteration:
    tap_text("上一张")
for _ in range(20):
    nodes = list(ui().iter("node"))
    previous = next((n for n in nodes if n.get("content-desc") == "上一张" and n.get("enabled") == "true"), None)
    if previous is None:
        break
    a, b, c, d = map(int, re.findall(r"\d+", previous.get("bounds")))
    adb("shell", "input", "tap", str((a+c)//2), str((b+d)//2))
    time.sleep(.65)

recorder = subprocess.Popen([str(ADB), "-s", SERIAL, "shell", "screenrecord", "--time-limit", "25", "/sdcard/photodrift-polished.mp4"],
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
time.sleep(.4)
for direction in ("left", "right", "up", "down"):
    node = next(n for n in ui().iter("node") if n.get("class") == "android.widget.ImageView" and n.get("content-desc", "").startswith("memory-"))
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    x, y = (x1+x2)//2, (y1+y2)//2
    ends = {"left": (x-420, y+30), "right": (x+420, y-30), "up": (x+70, y-500), "down": (x-120, y+500)}
    end_x, end_y = ends[direction]
    gesture = subprocess.Popen([str(ADB), "-s", SERIAL, "shell", "input", "swipe", str(x), str(y), str(end_x), str(end_y), "2000"],
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(1.25)
    screenshot("drag-"+direction)
    gesture.wait(timeout=5)
    time.sleep(.65)
recorder.wait(timeout=30)
adb("pull", "/sdcard/photodrift-polished.mp4", str(OUT / "motion-polished.mp4"))
print("Captured four held drags and their photo-edge clipping", flush=True)
tap_text("更多")
screenshot("rounded-menu-final")
adb("shell", "input", "keyevent", "4")
