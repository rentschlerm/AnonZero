import subprocess,re,time,sys
P='com.rentschler.anonzero';bad=[]
def sh(*a): return subprocess.run(['adb','shell',*a],capture_output=True,text=True).stdout
def shot(n): open(f'shots/{n}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
def nodes():
    x=''
    for _ in range(9):
        sh('rm','-f','/sdcard/u.xml');sh('uiautomator','dump','/sdcard/u.xml');x=sh('cat','/sdcard/u.xml')
        if '<node' in x: break
        time.sleep(1)
    return [(m[0],m[1],*map(int,m[2:])) for m in re.findall(r'text="([^"]*)".*?class="([^"]*)".*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)]
def tap(t,cls=''):
    for _ in range(5):
        for n in nodes():
            if (t in n[0] and cls in n[1]): sh('input','tap',str((n[2]+n[4])//2),str((n[3]+n[5])//2));time.sleep(1);return True
        time.sleep(2)
    bad.append('cannot find '+t);return False
def typ(t): tap('','EditText');sh('input','text',"'"+t.replace(' ','%s')+"'");sh('input','keyevent','66');time.sleep(5)
def see(t):
    ok=any(t in n[0] for n in nodes());print('PASS' if ok else 'FAIL','sees',t,'' if ok else [n[0] for n in nodes()])
    if not ok: bad.append('missing '+t)
sh('am','start','-W','-n',P+'/.MainActivity');time.sleep(3);shot('1-start')
typ('add eggs and rice to groceries');see('Added Eggs and Rice to groceries')
typ('remind me to drink water at 5 pm');see('remind you')
typ('set an alarm for 6 am');see('Alarm set for')
sh('am','start','-W','-n',P+'/.MainActivity');typ('clear my groceries');see('Yes, do it');shot('2-confirm');tap('No','Button');time.sleep(2)
sh('input','keyevent','111');tap('Lists');shot('3-lists');see('Eggs')
tap('Setup');shot('4-setup');see('Teach my voice')
tap('Talk','Button');tap('Listening for','Button');time.sleep(6);shot('5-listening');see('Listening for Sofia: on')
sh('input','keyevent','3');time.sleep(3);s=sh('dumpsys','activity','services',P);ok='isForeground=true' in s;print('PASS' if ok else 'FAIL','keeps listening in background');ok or bad.append('service')
sh('am','start','-W','-n',P+'/.MainActivity');time.sleep(1);typ('open settings');top=sh('dumpsys','activity','activities');ok='com.android.settings' in ''.join(re.findall(r'(?:topResumedActivity|ResumedActivity).*',top));print('PASS' if ok else 'FAIL','opens another app');ok or bad.append('open')
from PIL import Image;import io,base64
f=['1-start','2-confirm','3-lists','4-setup','5-listening'];o=Image.new('RGB',(5*330,740))
for i,n in enumerate(f):
    m=Image.open(f'shots/{n}.png').convert('RGB');m.thumbnail((320,740));o.paste(m,(i*330,0))
b=io.BytesIO();o.save(b,'JPEG',quality=62);t=base64.b64encode(b.getvalue()).decode()
for i in range(0,len(t),3000): print('SHOT',t[i:i+3000])
print('PROBLEMS',bad);sys.exit(bool(bad))
