"""Real album scope/requeue and unrelated-state preservation on the disposable AVD."""
import json
import re
import sqlite3
import time
import verify_emulator as qa


def state():
    file=qa.OUT/'album-state.db'
    file.write_bytes(qa.adb('exec-out','run-as',qa.APP,'cat','databases/photo_drift.db',binary=True))
    with sqlite3.connect(file) as db:
        return {row[0]:(row[1],row[2]) for row in db.execute('SELECT media_id,status,review_pending FROM photos')}


def current():
    try:return qa.photo_name()
    except StopIteration:return None


def choose(name):
    qa.tap_text('更多');qa.tap_text('按相册整理');qa.tap_text(name,prefix=True)
    qa.wait_for(lambda:any(n.get('resource-id','').endswith('/review_progress') for n in qa.ui().iter('node')),'album selection did not return')


def main():
    qa.check(qa.adb('shell','getprop','ro.kernel.qemu').strip()=='1' and 'PhotoDrift_API37' in qa.adb('emu','avd','name'),'dedicated task AVD')
    qa.adb('shell','input','keyevent','4')
    ids={}
    for album,count in [('PhotoDrift-Album-A',3),('PhotoDrift-Album-B',2)]:
        qa.adb('shell','mkdir','-p','/sdcard/Pictures/'+album)
        for index in range(count):
            name=f'memory-album-{album[-1].lower()}-{index}.jpg'
            target=f'/sdcard/Pictures/{album}/{name}'
            qa.adb('push',str(qa.OUT/'photos'/f'memory-{index+1:02}.jpg'),target)
            qa.adb('shell','am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://'+target)
            time.sleep(.15)
    qa.launch()
    query=qa.adb('shell','content','query','--uri','content://media/external/images/media','--projection','_id:_display_name')
    for line in query.splitlines():
        match=re.search(r'_id=(\d+), _display_name=(memory-album-[ab]-\d.jpg)',line)
        if match:ids[match[2]]=int(match[1])
    qa.check(len(ids)==5,'real photos in two distinct MediaStore albums')
    before=state();others={key:value for key,value in before.items() if key not in ids.values()}
    b_ids={value for name,value in ids.items() if '-b-' in name}
    choose('PhotoDrift-Album-A')
    qa.wait_for(lambda:current() is not None and current().startswith('memory-album-a-'),'scope did not choose an album A photo')
    qa.check(any(n.get('text')=='PhotoDrift-Album-A' for n in qa.ui().iter('node')),'current album is visible in the header')
    qa.screenshot('album-scope-a')
    favorite=current();qa.swipe('left')
    qa.wait_for(lambda:current() is not None and current()!=favorite,'favorite did not advance')
    recycled=current();qa.swipe('right')
    qa.wait_for(lambda:current() is not None and current()!=recycled,'recycle did not advance')
    skipped=current();qa.swipe('up')
    qa.wait_for(lambda:current() is None,'finished album leaked into another album')
    after=state()
    qa.check(all(after[key]==before[key] for key in b_ids),'album B pending flags/statuses stay unchanged')
    qa.check({key:value for key,value in after.items() if key in others}==others,'all unrelated photo states are preserved')
    qa.check(after[ids[favorite]]==(2,0) and after[ids[recycled]][0] in (4,5) and after[ids[skipped]]==(1,0),'favorite/recycle/skip commit within scope')
    choose('PhotoDrift-Album-A')
    again=state()
    qa.check(again[ids[favorite]]==(2,1) and again[ids[skipped]]==(1,1),'reopening an album requeues eligible photos and keeps favorite')
    qa.check(again[ids[recycled]][1]==0,'queued photo stays outside the album review')
    qa.launch()
    qa.check(current() is not None and current().startswith('memory-album-a-'),'album scope survives restart')
    qa.open_collection('收藏夹');qa.tap_text('总览')
    qa.check(any(n.get('content-desc')==favorite for n in qa.ui().iter('node')),'global favorite overview remains available inside album scope')
    qa.tap_text(favorite);qa.tap_text('返回整理')
    choose('全部相册')
    qa.check(not any(n.get('text')=='PhotoDrift-Album-A' for n in qa.ui().iter('node') if not n.get('resource-id','').endswith('photo_album')),'all-albums restores the global range')
    qa.check(state()==again,'leaving scope never resets handling or pending state')
    qa.check(qa.APP not in qa.adb('logcat','-d','-b','crash'),'no app crash during album switching')
    qa.tap_text('更多');qa.tap_text('按相册整理');qa.screenshot('album-sheet')
    qa.adb('shell','input','keyevent','4')
    (qa.OUT/'album-results.json').write_text(json.dumps({'passed':qa.checks},ensure_ascii=False,indent=2),encoding='utf-8')


if __name__=='__main__':main()
