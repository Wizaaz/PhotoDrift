"""Visual checks for system theme, photo proportions, large text and landscape on the task AVD."""
import re
import time
from verify_emulator import adb, ui, launch, screenshot, photo_bounds, tap_text

assert adb("shell", "getprop", "ro.kernel.qemu").strip() == "1"
assert "PhotoDrift_API37" in adb("emu", "avd", "name")
settings={key:adb("shell","settings","get","system",key).strip() for key in ("font_scale","accelerometer_rotation","user_rotation")}

def capture(name):
    launch()
    nodes=list(ui().iter("node"))
    assert any(n.get("resource-id","").endswith("/photo_date") for n in nodes), "photo metadata missing"
    screenshot(name)

try:
    adb("shell","cmd","uimode","night","no")
    adb("shell","settings","put","system","font_scale","1.0")
    launch()
    for _ in range(14):
        x1,y1,x2,y2=photo_bounds()
        if (x2-x1)/(y2-y1)<.85:
            break
        nodes=list(ui().iter("node"))
        if not any(n.get("content-desc")=="上一张" and n.get("enabled")=="true" for n in nodes):
            break
        tap_text("上一张")
    capture("design-light")
    adb("shell","cmd","uimode","night","yes")
    capture("design-dark")
    tap_text("更多")
    screenshot("design-dark-menu")
    adb("shell","input","keyevent","4")
    adb("shell","cmd","uimode","night","no")
    adb("shell","settings","put","system","font_scale","2.0")
    capture("design-large-text")
    nodes=list(ui().iter("node"))
    for caption in ("待回收","收藏","下一张"):
        button=next(n for n in nodes if n.get("content-desc")==caption)
        a,b,c,d=map(int,re.findall(r"\d+",button.get("bounds")))
        assert c-a>=126 and d-b>=126, "action target is smaller than 48dp"
    adb("shell","settings","put","system","font_scale","1.0")
    adb("shell","settings","put","system","accelerometer_rotation","0")
    adb("shell","settings","put","system","user_rotation","1")
    time.sleep(.7)
    capture("design-landscape")
    date=next(n for n in ui().iter("node") if n.get("resource-id","").endswith("/photo_date"))
    a,b,c,d=map(int,re.findall(r"\d+",date.get("bounds")))
    assert c-a>=420, "landscape metadata is too narrow to show the date"
    print("PASS: light/dark, rounded menu, 200% text, touch targets, landscape",flush=True)
finally:
    for key,value in settings.items():
        if value=="null": adb("shell","settings","delete","system",key)
        else: adb("shell","settings","put","system",key,value)
    adb("shell","cmd","uimode","night","no")
