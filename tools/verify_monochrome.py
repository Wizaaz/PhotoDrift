"""Pure black/white capsule fills, persistence and large-font selection on the task AVD."""
import json
import re
import time
import verify_emulator as qa
import verify_features as features
from verify_palette import capsule_pixel, selected, open_settings


def reveal(name):
    for _ in range(4):
        nodes = list(qa.ui().iter("node"))
        for node in nodes:
            if node.get("content-desc") == name:
                x1,y1,x2,y2 = map(int,re.findall(r"\d+",node.get("bounds")))
                if x2>x1 and y2-y1>80:
                    return
        scroll = next(n for n in nodes if n.get("class") == "android.widget.ScrollView")
        x1,y1,x2,y2 = map(int,re.findall(r"\d+",scroll.get("bounds")))
        qa.adb("shell","input","swipe",str((x1+x2)//2),str(y2-25),str((x1+x2)//2),str(y1+25),"350")
        time.sleep(.4)
    raise AssertionError("theme not reachable: "+name)


def main():
    qa.check(qa.adb("shell","getprop","ro.kernel.qemu").strip()=="1" and "PhotoDrift_API37" in qa.adb("emu","avd","name"),"dedicated test AVD")
    qa.launch()
    for mode,name,label,expected in [("浅色","纯黑","mono-black-light",0),("浅色","纯白","mono-white-light",255),("深色","纯白","mono-white-dark",255),("深色","纯黑","mono-black-dark",0)]:
        features.appearance(mode,name,label)
        color,glyph=capsule_pixel()
        qa.check(max(abs(value-expected) for value in color)<=1,label+" uses a pure monochrome fill")
        count=sum(min(pixel)>250 for pixel in glyph.get_flattened_data()) if expected==0 else sum(max(pixel)<5 for pixel in glyph.get_flattened_data())
        qa.check(count>25,label+" has contrasting pure white/black glyphs")
    qa.launch();open_settings();reveal("纯黑")
    qa.check(selected("纯黑"),"black selection survives relaunch")
    qa.check({"纯黑","纯白"}.issubset({n.get("content-desc") for n in qa.ui().iter("node")}),"both neutral options are available alongside existing colors")
    qa.screenshot("mono-options")
    qa.adb("shell","input","keyevent","4")
    qa.adb("shell","settings","put","system","font_scale","2.0")
    qa.launch();open_settings();reveal("纯白");qa.screenshot("mono-font-200")
    qa.tap_text("纯白");qa.tap_text("完成");time.sleep(.6)
    color,_=capsule_pixel();qa.check(min(color)>253,"white option remains selectable at 200% font size")
    qa.adb("shell","settings","put","system","font_scale","1.0")
    qa.launch();features.appearance("跟随系统","蓝色","mono-restored-blue")
    qa.check(qa.APP not in qa.adb("logcat","-d","-b","crash"),"no crash during monochrome selection")
    (qa.OUT/"monochrome-results.json").write_text(json.dumps({"passed":qa.checks},ensure_ascii=False,indent=2),encoding="utf-8")


if __name__=="__main__":
    try:
        main()
    finally:
        qa.adb("shell","settings","put","system","font_scale","1.0")
        qa.adb("shell","cmd","uimode","night","no")
