"""Exercise overview selection/undo and persisted appearance on the disposable task AVD.

Run after verify_emulator.py; needs the same PHOTODRIFT_ROOTED and ANDROID_HOME.
"""
import io
import json
import time
from PIL import Image
import verify_emulator as qa


def has_photo():
    try:
        return qa.photo_name()
    except StopIteration:
        return None


def choose_unused(used):
    for _ in range(18):
        name = has_photo()
        if name and name not in used:
            return name
        if name:
            qa.swipe("down")
        else:
            qa.tap_text("上一张")
    raise AssertionError("not enough remaining test photos")


def overview_select(name, capture):
    qa.tap_text("总览")
    qa.wait_for(lambda: any(n.get("content-desc") == name for n in qa.ui().iter("node")), "overview tile missing")
    time.sleep(1)
    qa.screenshot(capture)
    qa.tap_text(name)
    qa.wait_for(lambda: has_photo() == name, "overview selected a different photo")
    qa.check(True, capture + " selects the requested photo by media ID")


def appearance(mode, color, capture):
    qa.tap_text("更多")
    qa.tap_text("外观")
    qa.tap_text(mode)
    qa.tap_text(color)
    qa.screenshot(capture + "-settings")
    qa.tap_text("完成")
    qa.wait_for(lambda: any(n.get("resource-id", "").endswith("/review_progress") for n in qa.ui().iter("node")), "appearance did not return to review")
    time.sleep(1)
    qa.screenshot(capture)


def adaptations():
    try:
        qa.adb("shell", "settings", "put", "system", "font_scale", "2.0")
        qa.launch()
        qa.tap_text("更多")
        qa.tap_text("外观")
        qa.screenshot("feature-appearance-font-200")
        text = {n.get("text") for n in qa.ui().iter("node")}
        qa.check({"外观", "跟随系统", "浅色", "深色", "主题色", "蓝色", "薄荷", "紫色", "完成"}.issubset(text), "appearance labels remain visible at 200% font size")
        qa.adb("shell", "input", "keyevent", "4")
        qa.adb("shell", "settings", "put", "system", "font_scale", "1.0")
        qa.launch()
        qa.tap_text("收藏夹")
        before = qa.photo_name()
        qa.tap_text("总览")
        target = [n.get("content-desc") for n in qa.ui().iter("node") if n.get("content-desc", "").startswith("memory-")][-1]
        assert target != before, "rotation test needs a non-current favorite"
        qa.adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
        qa.adb("shell", "settings", "put", "system", "user_rotation", "1")
        time.sleep(1)
        qa.wait_for(lambda: any(n.get("content-desc") == target for n in qa.ui().iter("node")), "overview did not recover after rotation")
        qa.screenshot("feature-overview-landscape")
        qa.tap_text(target)
        qa.wait_for(lambda: has_photo() == target, "rotation lost overview selection")
        qa.check(True, "overview selection survives rotation and returns to the correct photo")
    finally:
        qa.adb("shell", "settings", "put", "system", "font_scale", "1.0")
        qa.adb("shell", "settings", "put", "system", "user_rotation", "0")
        qa.adb("shell", "settings", "put", "system", "accelerometer_rotation", "1")


def main():
    qa.check(qa.adb("shell", "getprop", "ro.kernel.qemu").strip() == "1" and "PhotoDrift_API37" in qa.adb("emu", "avd", "name"), "dedicated disposable AVD")
    qa.adb("shell", "appops", "set", qa.APP, "MANAGE_MEDIA", "deny")
    qa.launch()
    used = set()
    favorites, queued = [], []
    for _ in range(2):
        name = choose_unused(used)
        favorites.append(name)
        used.add(name)
        qa.swipe("left")
    for _ in range(3):
        name = choose_unused(used)
        queued.append(name)
        used.add(name)
        qa.swipe("right")
    qa.tap_text("待回收 ", prefix=True)
    qa.check(any(n.get("content-desc") == "总览" for n in qa.ui().iter("node")), "trash has an overview button")
    overview_select(queued[1], "feature-trash-overview")
    before = qa.queued()
    qa.tap_text("撤回这张")
    qa.check(qa.queued() == before - 1, "the photo found in overview can be restored immediately")
    qa.tap_text("收藏夹")
    overview_select(favorites[1], "feature-favorite-overview")
    before = qa.count(2)
    qa.tap_text("取消收藏")
    qa.check(qa.count(2) == before - 1, "the favorite found in overview can be unfavorited")
    qa.tap_text("返回整理")
    appearance("深色", "紫色", "feature-dark-purple")
    image = Image.open(io.BytesIO(qa.adb("exec-out", "screencap", "-p", binary=True))).convert("RGB")
    qa.check(max(image.getpixel((1, image.height//2))) < 25, "explicit dark theme uses the dark canvas")
    preferences = qa.adb("shell", "cat", f"/data/user/0/{qa.APP}/shared_prefs/appearance.xml")
    qa.check('name="mode" value="2"' in preferences and 'name="accent" value="2"' in preferences, "dark purple selection is persisted")
    qa.launch()
    image = Image.open(io.BytesIO(qa.adb("exec-out", "screencap", "-p", binary=True))).convert("RGB")
    qa.check(max(image.getpixel((1, image.height//2))) < 25, "appearance survives force-stop and relaunch")
    appearance("浅色", "蓝色", "feature-light-blue")
    image = Image.open(io.BytesIO(qa.adb("exec-out", "screencap", "-p", binary=True))).convert("RGB")
    qa.check(min(image.getpixel((1, image.height//2))) > 240, "explicit light theme uses the light canvas")
    appearance("跟随系统", "蓝色", "feature-system-blue")
    qa.adb("shell", "cmd", "uimode", "night", "yes")
    time.sleep(1)
    qa.launch()
    image = Image.open(io.BytesIO(qa.adb("exec-out", "screencap", "-p", binary=True))).convert("RGB")
    qa.check(max(image.getpixel((1, image.height//2))) < 25, "follow-system responds to system dark mode")
    qa.screenshot("feature-system-dark-blue")
    qa.adb("shell", "cmd", "uimode", "night", "no")
    time.sleep(1)
    qa.launch()
    qa.tap_text("更多")
    qa.tap_text("外观")
    qa.check(any(n.get("selected") == "true" and n.get("content-desc") == "蓝色" for n in qa.ui().iter("node")), "selected accent is visible when reopening settings")
    qa.adb("shell", "input", "keyevent", "4")
    qa.check(qa.APP not in qa.adb("logcat", "-d", "-b", "crash"), "no app crash in overview and appearance flows")
    adaptations()
    (qa.OUT / "feature-results.json").write_text(json.dumps({"passed": qa.checks}, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    try:
        main()
    finally:
        qa.adb("shell", "cmd", "uimode", "night", "no")
