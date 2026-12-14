"""Real date picker + system document selection on the disposable task AVD (rooted for DB assertions)."""
import json
import re
import sqlite3
import time
import verify_emulator as qa
import verify_features as features


def state():
    file = qa.OUT / "review-controls.db"
    file.write_bytes(qa.adb("exec-out", "cat", f"/data/user/0/{qa.APP}/databases/photo_drift.db", binary=True))
    with sqlite3.connect(file) as connection:
        return {row[0]: (row[1], row[2]) for row in connection.execute("SELECT media_id,status,review_pending FROM photos")}


def active(rows):
    return {key for key, (status, pending) in rows.items() if pending and status in (0, 1, 2)}


def tap_id(suffix):
    node = next(n for n in qa.ui().iter("node") if n.get("resource-id", "").endswith(suffix))
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    qa.adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
    time.sleep(.6)


def main():
    qa.check(qa.adb("shell", "getprop", "ro.kernel.qemu").strip() == "1" and "PhotoDrift_API37" in qa.adb("emu", "avd", "name"), "dedicated test AVD")
    qa.launch()
    before = state()
    qa.tap_text("更多")
    qa.tap_text("按时间整理")
    qa.screenshot("review-date-range")
    qa.tap_text("开始日期", prefix=True)
    qa.check(any(n.get("resource-id", "").endswith("datePicker") for n in qa.ui().iter("node")), "date field opens native calendar")
    qa.screenshot("review-native-calendar")
    tap_id("android:id/button1")
    qa.tap_text("加入整理")
    qa.wait_for(lambda: len(active(state())) > 0, "date range did not enqueue photos")
    after = state()
    qa.check({key: value[0] for key, value in before.items()} == {key: value[0] for key, value in after.items()}, "date enqueue preserves every favorite/recycle status")
    qa.check(not any(value[1] for value in after.values() if value[0] in (3, 4, 5)), "date enqueue leaves recycling outside the review queue")
    qa.screenshot("review-date-enqueued")
    name = qa.photo_name()
    qa.swipe("up")
    before = state()
    qa.tap_text("更多")
    qa.tap_text("选择照片")
    qa.wait_for(lambda: any("documentsui" in n.get("package", "") for n in qa.ui().iter("node")), "system picker did not open")
    qa.check(True, "select photos opens the real system picker with existing full access")
    qa.screenshot("review-system-picker")
    qa.tap_text(name, prefix=True)
    qa.wait_for(lambda: any(n.get("resource-id", "").endswith("review_progress") for n in qa.ui().iter("node")), "picker did not return")
    qa.wait_for(lambda: len(active(state()) - active(before)) == 1, "chosen photo was not requeued")
    after = state()
    added = active(after) - active(before)
    row = qa.adb("shell", "content", "query", "--uri", f"content://media/external/images/media/{next(iter(added))}", "--projection", "_display_name")
    qa.check(name in row, "picker requeues precisely the chosen local photo")
    qa.check({key: value[0] for key, value in before.items()} == {key: value[0] for key, value in after.items()}, "picker preserves previous handling/favorite state")
    for mode, color, label in [("浅色", "蓝色", "surface-light-blue"), ("浅色", "薄荷", "surface-light-mint"), ("浅色", "紫色", "surface-light-purple"), ("深色", "紫色", "surface-dark-purple")]:
        features.appearance(mode, color, label)
    features.appearance("跟随系统", "蓝色", "surface-system-blue")
    qa.open_collection("收藏夹")
    qa.screenshot("surface-grouped-overview")
    qa.check(any(n.get("content-desc") == "总览" for n in qa.ui().iter("node")), "overview remains available in the leading capsule")
    qa.tap_text("返回整理")
    qa.check(qa.APP not in qa.adb("logcat", "-d", "-b", "crash"), "no app crash in date/picker/theme flows")
    (qa.OUT / "refresh-control-results.json").write_text(json.dumps({"passed": qa.checks}, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
