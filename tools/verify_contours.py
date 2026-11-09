"""Capture the continuous action dock on the dedicated disposable Android 17 AVD."""
import json
import subprocess
import time
import verify_emulator as qa
from verify_features import appearance


def photo():
    qa.launch()
    try:
        qa.photo_name()
    except StopIteration:
        qa.tap_text("上一张")


def hold(direction, name):
    photo()
    x1, y1, x2, y2 = qa.photo_bounds()
    x, y = (x1+x2)//2, (y1+y2)//2
    width = int(qa.adb("shell", "wm", "size").strip().split()[-1].split("x")[0])
    end = x+int(width*.7)*(1 if direction == "right" else -1)
    process = subprocess.Popen([str(qa.ADB), "-s", qa.SERIAL, "shell", "input", "swipe",
                                str(x), str(y), str(end), str(y), "2400"],
                               stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    time.sleep(1.65)
    qa.screenshot(name)
    process.communicate(timeout=8)
    assert process.returncode == 0
    time.sleep(.8)
    qa.screenshot(name+"-released")


def main():
    qa.check(qa.adb("shell", "getprop", "ro.kernel.qemu").strip() == "1"
             and "PhotoDrift_API37" in qa.adb("emu", "avd", "name"), "dedicated task AVD")
    photo()
    appearance("深色", "纯黑", "093-black-main")
    recorder = subprocess.Popen([str(qa.ADB), "-s", qa.SERIAL, "shell", "screenrecord",
                                 "--bit-rate", "2500000", "--time-limit", "40", "/sdcard/093-contours.mp4"],
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        output = qa.adb("shell", "am", "instrument", "-w", "-e", "suite", "feedback",
                        qa.APP+".test/"+qa.APP+".ViewerTestRunner")
        qa.check("9 dock/surface checks passed" in output, "black theme continuous dock pixel checks")
        qa.adb("pull", "/sdcard/Android/data/"+qa.APP+"/files/qa/continuous-dock-feedback.png",
               str(qa.OUT/"093-black-continuous-dock-feedback.png"))
        hold("right", "093-black-recycle-held")
        hold("left", "093-black-favorite-held")
        photo()
        appearance("浅色", "蓝色", "093-blue-main")
        hold("right", "093-blue-recycle-held")
        qa.check(qa.APP not in qa.adb("logcat", "-d", "-b", "crash"), "no crash through theme and real drag feedback")
    finally:
        recorder.wait(timeout=45)
        qa.adb("pull", "/sdcard/093-contours.mp4", str(qa.OUT/"093-contours.mp4"))
    (qa.OUT/"093-contour-results.json").write_text(json.dumps(qa.checks, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
