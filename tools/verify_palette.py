"""Check the reference blue, nine theme choices and visible footer on the task AVD."""
import io
import json
import re
import time
from PIL import Image
import verify_emulator as qa
import verify_features as features

NAMES = {"蓝色", "薄荷", "紫色", "樱粉", "珊瑚", "杏黄", "湖青", "青柠", "莓果"}


def open_settings():
    qa.tap_text("更多")
    qa.tap_text("外观")


def image():
    return Image.open(io.BytesIO(qa.adb("exec-out", "screencap", "-p", binary=True))).convert("RGB")


def capsule_pixel():
    node = next(n for n in qa.ui().iter("node") if n.get("content-desc") == "更多")
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    capture = image()
    return capture.getpixel((left + (right-left)//8, (top+bottom)//2)), capture.crop((left, top, right, bottom))


def selected(name):
    return any(n.get("content-desc") == name and n.get("selected") == "true" for n in qa.ui().iter("node"))


def main():
    qa.check(qa.adb("shell", "getprop", "ro.kernel.qemu").strip() == "1" and "PhotoDrift_API37" in qa.adb("emu", "avd", "name"), "dedicated test AVD")
    qa.launch()
    features.appearance("浅色", "蓝色", "palette-reference-blue")
    color, glyph = capsule_pixel()
    qa.check(max(abs(actual-reference) for actual, reference in zip(color, (65,102,232))) <= 3, "rendered capsule matches the supplied reference blue")
    qa.check(sum(min(pixel)>245 for pixel in glyph.get_flattened_data()) > 25, "blue capsule uses legible white glyphs")
    open_settings()
    choices = {n.get("content-desc") for n in qa.ui().iter("node")}
    qa.check(NAMES.issubset(choices), "all nine named theme choices are visible")
    qa.screenshot("palette-nine-choices")
    qa.tap_text("莓果")
    qa.check(selected("莓果"), "last palette item responds and shows selected state")
    qa.tap_text("完成")
    time.sleep(1)
    qa.screenshot("palette-berry")
    qa.launch()
    open_settings()
    qa.check(selected("莓果"), "ninth theme survives force-stop and relaunch")
    qa.adb("shell", "input", "keyevent", "4")
    features.appearance("浅色", "杏黄", "palette-apricot")
    color, glyph = capsule_pixel()
    qa.check(max(abs(actual-reference) for actual, reference in zip(color, (242,207,132))) <= 3, "new warm theme changes the whole capsule fill")
    qa.check(sum(max(pixel)<60 for pixel in glyph.get_flattened_data()) > 25, "light capsules use contrasting dark glyphs")
    features.appearance("深色", "蓝色", "palette-dark-blue")
    color, _ = capsule_pixel()
    qa.check(color[1]>90 and color[2]>200, "dark mode retains the clear blue instead of returning to navy")
    features.appearance("跟随系统", "蓝色", "palette-system-blue")
    qa.adb("shell", "settings", "put", "system", "font_scale", "2.0")
    qa.launch()
    open_settings()
    qa.screenshot("palette-font-200")
    qa.check(NAMES.issubset({n.get("content-desc") for n in qa.ui().iter("node")}), "nine theme names remain accessible at 200% font size")
    qa.tap_text("完成")
    qa.adb("shell", "settings", "put", "system", "font_scale", "1.0")
    qa.adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
    qa.adb("shell", "settings", "put", "system", "user_rotation", "1")
    time.sleep(.8)
    qa.launch()
    open_settings()
    qa.screenshot("palette-landscape")
    qa.check({"蓝色", "薄荷", "紫色", "樱粉", "珊瑚"}.issubset({n.get("content-desc") for n in qa.ui().iter("node")}), "landscape immediately shows the first five colors")
    done = next(n for n in qa.ui().iter("node") if n.get("text") == "完成")
    left, top, right, bottom = map(int, re.findall(r"\d+", done.get("bounds")))
    qa.check(right>left and bottom-top>80 and bottom<=image().height, "done action stays visible in landscape while choices can scroll")
    qa.tap_text("完成")
    qa.check(qa.APP not in qa.adb("logcat", "-d", "-b", "crash"), "no app crash in palette selection and resizing")
    (qa.OUT / "palette-results.json").write_text(json.dumps({"passed": qa.checks}, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    try:
        main()
    finally:
        qa.adb("shell", "settings", "put", "system", "font_scale", "1.0")
        qa.adb("shell", "settings", "put", "system", "user_rotation", "0")
        qa.adb("shell", "settings", "put", "system", "accelerometer_rotation", "1")
        qa.adb("shell", "cmd", "uimode", "night", "no")
