"""Small phone, dynamic text, sheet, landscape separation and reduced motion on task AVD."""
import json
import re
import time
import verify_emulator as qa
from verify_albums import state


def bounds(node):return tuple(map(int,re.findall(r'\d+',node.get('bounds'))))
def node(caption):return next(n for n in qa.ui().iter('node') if n.get('content-desc')==caption)


def main():
    qa.check(qa.adb('shell','getprop','ro.kernel.qemu').strip()=='1' and 'PhotoDrift_API37' in qa.adb('emu','avd','name'),'dedicated task AVD')
    original={key:qa.adb('shell','settings','get','system',key).strip() for key in ('font_scale','accelerometer_rotation','user_rotation')}
    animation=qa.adb('shell','settings','get','global','animator_duration_scale').strip()
    size=qa.adb('shell','wm','size');override=re.search(r'Override size: (\d+x\d+)',size)
    try:
        qa.adb('shell','settings','put','system','accelerometer_rotation','0')
        qa.adb('shell','settings','put','system','user_rotation','0')
        qa.adb('shell','settings','put','system','font_scale','1.0')
        qa.adb('shell','cmd','uimode','night','no')
        qa.adb('shell','wm','size','984x2184');qa.launch()
        qa.screenshot('09-small-phone-light')
        for caption in ('上一张','收藏','回收','下一张','更多'):
            left,top,right,bottom=bounds(node(caption))
            qa.check(right-left>=126 and bottom-top>=126 and left>=0 and right<=984,caption+' keeps a full 48dp target at 375dp width')
        qa.tap_text('更多');qa.screenshot('09-small-phone-menu')
        qa.check(all(any(n.get('text')==label for n in qa.ui().iter('node')) for label in ('选择照片','按相册整理','按时间整理','刷新相册','外观','免确认回收')),'all grouped menu actions fit the small phone')
        qa.adb('shell','input','keyevent','4')
        qa.adb('shell','settings','put','system','font_scale','2.0');qa.launch();qa.screenshot('09-small-phone-font-200')
        progress=next(n for n in qa.ui().iter('node') if n.get('resource-id','').endswith('/review_progress'))
        a,b,c,d=bounds(progress);qa.check(d-b>=74,'200% progress gets its measured text height instead of a fixed clipped row')
        qa.adb('shell','settings','put','system','font_scale','1.0')
        qa.adb('shell','settings','put','global','animator_duration_scale','0');qa.launch()
        before=state();qa.tap_text('下一张');after=state()
        qa.check(sum(before[key]!=value for key,value in after.items())==1,'reduced-motion action commits exactly one photo')
        qa.adb('shell','settings','put','global','animator_duration_scale','1')
        qa.adb('shell','wm','size','reset');qa.adb('shell','settings','put','system','user_rotation','1');time.sleep(.6);qa.launch()
        qa.screenshot('09-landscape')
        photo=qa.photo_bounds();date=next(n for n in qa.ui().iter('node') if n.get('resource-id','').endswith('/photo_date'))
        qa.check(photo[2]<bounds(date)[0],'landscape photo and metadata occupy separate columns')
        for caption in ('收藏','回收','下一张'):
            qa.check(photo[2]<bounds(node(caption))[0],caption+' does not cover the resting landscape photo')
        qa.adb('shell','settings','put','system','user_rotation','0');qa.adb('shell','cmd','uimode','night','yes');qa.launch();qa.screenshot('09-dark')
        qa.tap_text('更多');qa.screenshot('09-dark-menu');qa.adb('shell','input','keyevent','4')
        qa.check(qa.APP not in qa.adb('logcat','-d','-b','crash'),'no app crash across final layout adaptations')
        (qa.OUT/'redesign-results.json').write_text(json.dumps({'passed':qa.checks},ensure_ascii=False,indent=2),encoding='utf-8')
    finally:
        qa.adb('shell','wm','size',override[1] if override else 'reset')
        for key,value in original.items():qa.adb('shell','settings','put','system',key,value)
        qa.adb('shell','settings','put','global','animator_duration_scale',animation)
        qa.adb('shell','cmd','uimode','night','no')


if __name__=='__main__':main()
