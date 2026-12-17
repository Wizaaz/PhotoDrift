"""End-to-end regression on the disposable PhotoDrift_API37 emulator only.

Requires Python + Pillow and ANDROID_HOME. Installs/clears only the test app,
creates synthetic photos, and saves screenshots and an actual motion recording.
"""
import json
import os
from pathlib import Path
import re
import sqlite3
import subprocess
import time
import xml.etree.ElementTree as ET

from PIL import Image, ImageDraw, ImageOps

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "qa-output"
OUT.mkdir(exist_ok=True)
ADB = Path(os.environ["ANDROID_HOME"]) / "platform-tools/adb.exe"
SERIAL = "emulator-5556"
APP = "com.wizaaa.photodrift"
checks = []


def adb(*args, binary=False):
    result = subprocess.run([str(ADB), "-s", SERIAL, *args], capture_output=True, check=True)
    return result.stdout if binary else result.stdout.decode("utf-8", errors="replace")


def wait_for(condition, label, seconds=12):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        result = condition()
        if result:
            return result
        time.sleep(.2)
    raise AssertionError(label)


def check(condition, label):
    assert condition, label
    checks.append(label)
    print("PASS", label, flush=True)


def ui():
    for attempt in range(3):
        try:
            adb("shell", "uiautomator", "dump", "/sdcard/photodrift-window.xml")
            break
        except subprocess.CalledProcessError as error:
            if error.returncode != 137 or attempt == 2:
                raise
            time.sleep(.5)
    return ET.fromstring(adb("shell", "cat", "/sdcard/photodrift-window.xml"))


def screenshot(name):
    (OUT / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def tap_text(text, prefix=False):
    nodes = ui().iter("node")
    node = next(n for n in nodes if any(value.startswith(text) if prefix else value == text
                for value in (n.get("text", ""), n.get("content-desc", ""))))
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
    time.sleep(.6)


def open_collection(label):
    tap_text("更多")
    tap_text(label + " ", prefix=True)


def photo_bounds():
    node = next(n for n in ui().iter("node") if n.get("class") == "android.widget.ImageView" and n.get("content-desc", "").startswith("memory-"))
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def photo_name():
    return next(n.get("content-desc").split("，")[0] for n in ui().iter("node")
                if n.get("class") == "android.widget.ImageView" and n.get("content-desc", "").startswith("memory-"))


def previous_photo():
    # The completion screen has no foreground card. Swipe the empty stage.
    try:
        bounds = photo_bounds()
    except StopIteration:
        bounds = tuple(map(int, re.findall(r"\d+", next(ui().iter("node")).get("bounds"))))
    swipe("down", bounds)


def swipe(direction, bounds=None, small=False):
    x1, y1, x2, y2 = bounds or photo_bounds()
    x, y = (x1+x2)//2, (y1+y2)//2
    end = {"up": (x, y-max(350, (y2-y1)//2-20)), "down": (x, y+max(350, (y2-y1)//2-20)),
           "left": (x1+8, y), "right": (x2-8, y)}[direction]
    if small:
        end = (x+45, y+45)
    adb("shell", "input", "swipe", str(x), str(y), str(end[0]), str(end[1]), "350")
    time.sleep(.9)


def statuses():
    command = ("cat", f"/data/user/0/{APP}/databases/photo_drift.db") if os.environ.get("PHOTODRIFT_ROOTED") == "1" else ("run-as", APP, "cat", "databases/photo_drift.db")
    data = adb("exec-out", *command, binary=True)
    file = OUT / "state.db"
    file.write_bytes(data)
    with sqlite3.connect(file) as connection:
        return dict(connection.execute("SELECT media_id,status FROM photos"))


def count(status):
    return list(statuses().values()).count(status)


def queued():
    return sum(value in (4, 5) for value in statuses().values())


def launch():
    adb("shell", "am", "force-stop", APP)
    adb("shell", "am", "start", "-n", APP + "/.MainActivity")
    wait_for(lambda: any(n.get("resource-id", "").endswith("/review_progress") and "/" in n.get("text", "") for n in ui().iter("node")), "review screen did not load")


def seed():
    fixture = OUT / "photos"
    fixture.mkdir(exist_ok=True)
    design = sorted(Path(os.environ["PHOTODRIFT_DESIGN_PHOTOS"]).glob("*.jpg")) if os.environ.get("PHOTODRIFT_DESIGN_PHOTOS") else []
    # The AVD is reused by album, stage and navigation suites. Remove only their synthetic names so
    # an older fixture from another PhotoDrift suite cannot become this run's random first card.
    adb("shell", "content", "delete", "--uri", "content://media/external/images/media",
        "--where", "_display_name LIKE 'memory-%' OR _display_name LIKE 'photodrift-%'")
    adb("shell", "mkdir", "-p", "/sdcard/Pictures/PhotoDrift-QA")
    for i in range(12):
        image = Image.new("RGB", (900, 1200), (85+i*5, 124+i*4, 170+i*3))
        draw = ImageDraw.Draw(image)
        draw.ellipse((550, 140, 730, 320), fill=(255, 216, 147))
        draw.polygon([(0, 760), (300, 360+i*12), (640, 830), (900, 580), (900, 1200), (0, 1200)], fill=(50, 82+i*4, 105))
        draw.polygon([(0, 980), (420, 650), (900, 1000), (900, 1200), (0, 1200)], fill=(32, 65+i*3, 72))
        draw.text((65, 1060), f"PhotoDrift / test memory {i+1:02}", fill="white", font_size=30)
        file = fixture / f"memory-{i+1:02}.jpg"
        image.save(file)
        dimensions = [(900, 1200), (1600, 900), (1600, 400), (700, 1600)][i % 4]
        if design:
            image = ImageOps.fit(Image.open(design[i % len(design)]).convert("RGB"), dimensions, Image.Resampling.LANCZOS)
        image.resize(dimensions, Image.Resampling.LANCZOS).save(file)
        target = "/sdcard/Pictures/PhotoDrift-QA/" + file.name
        adb("push", str(file), target)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file://" + target)


def main():
    check(adb("shell", "getprop", "ro.kernel.qemu").strip() == "1", "target is an emulator")
    check("PhotoDrift_API37" in adb("emu", "avd", "name"), "target is this task's disposable AVD")
    check(adb("shell", "getprop", "ro.build.version.sdk").strip() == "37", "running Android 17 / API 37")
    if any("providers.media" in n.get("package", "") and n.get("text") == "Deny" for n in ui().iter("node")):
        tap_text("Deny")
    apk = Path(os.environ.get("PHOTODRIFT_APK", str(ROOT / "app/build/outputs/apk/debug/app-debug.apk")))
    adb("install", "-r", str(apk))
    adb("shell", "pm", "clear", APP)
    seed()
    adb("shell", "pm", "grant", APP, "android.permission.READ_MEDIA_IMAGES")
    launch()
    wait_for(lambda: len(statuses()) >= 12, "synthetic photos were not scanned")
    screenshot("01-review")
    first = photo_name()
    bounds = photo_bounds()
    original = Image.open(OUT / "photos" / first)
    check(abs((bounds[2]-bounds[0])/(bounds[3]-bounds[1])-original.width/original.height)<.025,
          "photo card follows the photograph's own aspect ratio")
    visible = ET.tostring(ui(), encoding="unicode")
    check("一次授权" not in visible and "一次，只看一张" not in visible and "上滑跳过" not in visible,
          "review contains no authorization banner, slogan, or gesture tutorial")
    initial = statuses()
    swipe("right", small=True)
    check(statuses() == initial, "short drag springs back without changing a photo")
    swipe("up")
    check(count(1) == 1 and count(2) == 0, "up swipe browses next without favoriting")
    swipe("down")
    check(photo_name() == first, "down swipe returns to the previous photograph")
    swipe("left")
    check(count(2) == 1, "left swipe favorites exactly one photo")
    swipe("down")
    swipe("up")
    check(count(2) == 1, "up/down browsing preserves an existing favorite")
    swipe("right")
    check(queued() == 1 and count(3) == 0, "right swipe queues without deleting")
    tap_text("更多")
    check(any(n.get("package") == APP and n.get("content-desc", "").startswith("待回收 1") for n in ui().iter("node")), "right swipe stays in app without an OS permission dialog")
    launch()
    check(queued() == 1, "pending trash survives force-stop and relaunch")
    open_collection("待回收")
    screenshot("02-pending-trash")
    tap_text("撤回这张")
    check(queued() == 0, "explicit undo in pending trash restores the photo")
    tap_text("返回整理")
    swipe("right")
    swipe("right")
    check(queued() == 2, "continuous right swipes queue distinct photos")
    open_collection("待回收")
    tap_text("全部回收")
    screenshot("03-single-batch-confirmation")
    batch_dialog = ui()
    check(any("providers.media" in n.get("package", "") and "2 photos" in n.get("text", "")
              for n in batch_dialog.iter("node")), "one OS confirmation covers the batch")
    tap_text("Deny")
    time.sleep(.8)
    check(queued() == 2 and count(3) == 0, "cancelling a batch preserves its photos and pending state")
    launch()
    tap_text("更多")
    screenshot("00-rounded-menu")
    check(not any(n.get("text") == "免确认回收" for n in ui().iter("node")),
          "there is no bypass for the batch confirmation")
    adb("shell", "input", "keyevent", "4")
    open_collection("待回收")
    tap_text("全部回收")
    tap_text("Allow")
    wait_for(lambda: queued() == 0 and count(3) == 2, "confirmed batch did not finish")
    check(True, "manual batch clears only the queued photos")
    tap_text("返回整理")
    swipe("right")
    wait_for(lambda: queued() == 1, "right swipe did not add to the queue")
    check(count(3) == 2, "right swipe still only queues after a manual batch")
    screenshot("04-queued-after-batch")
    adb("shell", "settings", "put", "global", "animator_duration_scale", "0")
    before_cancel = statuses()
    swipe("right", small=True)
    check(statuses() == before_cancel, "disabled system animations still cancel a short drag without processing")
    before = count(2)
    swipe("left")
    check(count(2) == before+1, "disabled system animations still commit exactly once")
    adb("shell", "settings", "put", "global", "animator_duration_scale", "1")
    before_details = statuses()
    x1, y1, x2, y2 = photo_bounds()
    x, y = (x1+x2)//2, (y1+y2)//2
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1)
    details_ui = ui()
    check(any(n.get("resource-id", "").endswith("/photo_zoom") for n in details_ui.iter("node")), "photo tap opens full-screen details")
    check(not any(n.get("text") for n in details_ui.iter("node") if n.get("package") == APP), "details contains no instructional text")
    screenshot("05-details-fit")
    # Double tap and two-pointer gestures use the native instrumentation runner;
    # separate `adb input tap` processes cannot guarantee double-tap timing.
    tap_text("在相册中打开")
    foreground = adb("shell", "dumpsys", "activity", "activities")
    top = [line for line in foreground.splitlines() if "topResumedActivity" in line]
    check(top and APP not in top[0], "gallery button launches an external photo viewer")
    adb("shell", "input", "keyevent", "4")
    time.sleep(.7)
    tap_text("返回")
    wait_for(lambda: any(n.get("resource-id", "").endswith("/review_progress") for n in ui().iter("node")), "details did not return to review")
    check(statuses() == before_details, "details and gallery navigation preserve photo decisions")
    bounds = photo_bounds()
    recorder = subprocess.Popen([str(ADB), "-s", SERIAL, "shell", "screenrecord", "--time-limit", "10", "/sdcard/photodrift-motion.mp4"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(.5)
    for direction in ("up", "down", "left", "down", "right"):
        swipe(direction, bounds)
    recorder.wait(timeout=15)
    adb("pull", "/sdcard/photodrift-motion.mp4", str(OUT / "motion.mp4"))
    crash = adb("logcat", "-d", "-b", "crash")
    check(APP not in crash, "no app crash during gestures and trash flows")
    (OUT / "results.json").write_text(json.dumps({"passed": checks, "android": 17, "api": 37}, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    try:
        main()
    except Exception:
        screenshot("failure")
        raise
    finally:
        adb("shell", "settings", "put", "global", "animator_duration_scale", "1")
