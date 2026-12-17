"""Capture real mode/activity/sheet transitions on this task's disposable Android 17 AVD."""
import json
import subprocess
import time
import verify_emulator as qa


def has_photo():
    try:return qa.photo_name()
    except StopIteration:return None


def main():
    qa.check(qa.adb('shell','getprop','ro.kernel.qemu').strip()=='1' and 'PhotoDrift_API37' in qa.adb('emu','avd','name'),'dedicated task AVD')
    qa.launch()
    if not has_photo():qa.previous_photo()
    if qa.count(2)==0:qa.swipe('left')
    if qa.queued()==0:qa.swipe('right')
    recorder=subprocess.Popen([str(qa.ADB),'-s',qa.SERIAL,'shell','screenrecord','--bit-rate','2500000','--time-limit','45','/sdcard/photodrift-transitions.mp4'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    try:
        qa.screenshot('091-main')
        qa.open_collection('收藏夹');qa.screenshot('091-favorites')
        qa.check(any(n.get('content-desc')=='总览' and n.get('enabled')=='true' for n in qa.ui().iter('node')),'leading capsule exposes overview in favorites')
        qa.tap_text('总览')
        qa.wait_for(lambda:any(n.get('resource-id','').endswith('/overview_grid') for n in qa.ui().iter('node')),'overview activity did not open')
        qa.screenshot('091-overview')
        target=next(n.get('content-desc') for n in qa.ui().iter('node') if n.get('content-desc','').startswith('memory-'))
        qa.tap_text(target);qa.wait_for(lambda:has_photo()==target,'overview did not return to selected photo')
        qa.check(True,'overview return selects the requested photo through the content handoff')
        qa.tap_text('返回整理');qa.open_collection('待回收');qa.screenshot('091-trash');qa.tap_text('返回整理')
        original=has_photo();x1,y1,x2,y2=qa.photo_bounds();qa.adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))
        qa.wait_for(lambda:any(n.get('resource-id','').endswith('/photo_zoom') for n in qa.ui().iter('node')),'detail did not open')
        qa.screenshot('091-detail');qa.tap_text('返回');qa.wait_for(lambda:has_photo()==original,'detail return lost the source photo')
        qa.check(True,'detail opens and returns to the same photo')
        for caption,capture in [('外观','091-appearance'),('按相册整理','091-albums'),('按时间整理','091-dates')]:
            qa.tap_text('更多');qa.tap_text(caption);qa.screenshot(capture)
            qa.check(any(n.get('text')==caption for n in qa.ui().iter('node')),caption+' remains visible in the shared sheet')
            qa.adb('shell','input','keyevent','4')
        qa.check(qa.APP not in qa.adb('logcat','-d','-b','crash'),'no crash in real mode/activity/sheet navigation')
    finally:
        recorder.wait(timeout=50)
        qa.adb('pull','/sdcard/photodrift-transitions.mp4',str(qa.OUT/'091-transitions.mp4'))
    (qa.OUT/'page-flow-results.json').write_text(json.dumps({'passed':qa.checks},ensure_ascii=False,indent=2),encoding='utf-8')


if __name__=='__main__':main()
