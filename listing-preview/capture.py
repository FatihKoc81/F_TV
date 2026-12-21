import pathlib, re, struct, subprocess, time, unicodedata, xml.etree.ElementTree as ET
from PIL import Image
from io import BytesIO
OUT = pathlib.Path('listing-images')
OUT.mkdir(exist_ok=True)
def adb(*args):
    return subprocess.check_output(['adb', *args], timeout=25)
def tap(node):
    x1,y1,x2,y2 = map(int,re.findall(r'\d+',node.attrib['bounds']))
    adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))
def ui():
    adb('shell','uiautomator','dump','/data/local/tmp/ftvlisting.xml')
    return ET.fromstring(adb('shell','cat','/data/local/tmp/ftvlisting.xml'))
def get(predicate, wait=35):
    end=time.monotonic()+wait
    while time.monotonic()<end:
        try:
            for n in ui().iter('node'):
                if predicate(n.attrib): return n
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(1)
    print('Last UI:', [(n.get('class'), n.get('text'), n.get('content-desc')) for n in ui().iter('node') if n.get('text') or n.get('content-desc')],flush=True)
    raise RuntimeError('Expected app UI not found')
def label(n):
    return n.get('text','') or n.get('content-desc','')
def normalized(n):
    return ''.join(ch for ch in unicodedata.normalize('NFKD', label(n).casefold().replace('ı','i')) if not unicodedata.combining(ch))
def capture(name):
    png = adb('exec-out','screencap','-p')
    assert png[:8] == bytes.fromhex('89504e470d0a1a0a') and struct.unpack('>II',png[16:24]) == (1080,1920)
    (OUT / name).write_bytes(png)
get(lambda n: normalized(n) == 'gizlilik politikasi')
capture('01_F_TV_kurulum.png')
tap(get(lambda n:n.get('class','')=='android.widget.EditText'))
source = 'https://raw.githubusercontent.com/FatihKoc81/F_TV/verify/ftv-play-listing-352/d.m3u'
for i in range(0,len(source),18):
    adb('shell','input','text',source[i:i+18])
    time.sleep(.28)
field=get(lambda n:n.get('class','')=='android.widget.EditText' and n.get('text','')==source, 10)
if re.search(r'(mInputShown|mIsInputViewShown)=true', adb('shell','dumpsys','input_method').decode(errors='replace')):
    adb('shell','input','keyevent','KEYCODE_BACK')
field=get(lambda n:n.get('class','')=='android.widget.EditText' and n.get('text','')==source, 8)
print('Synthetic URL typed:',field.attrib['text'],flush=True)
capture('02_F_TV_baglanti.png')
button=get(lambda n: normalized(n) == 'm3u listesi ac' and 'Button' in n.get('class',''), 12)
print('Actual list button:', button.attrib,flush=True)
tap(button)
demo=get(lambda n:'f tv demo' in normalized(n),22)
capture('03_F_TV_M3U_listesi.png')
tap(demo)
end=time.monotonic()+18
while time.monotonic()<end:
    png=adb('exec-out','screencap','-p')
    img=Image.open(BytesIO(png)).convert('RGB')
    thumb=img.resize((108,192))
    colored=sum(1 for (r,g,b) in list(thumb.getdata())[108*50:] if r<115 and g>130 and 110<b<235 and g>r+50)
    if colored>=50:
        assert img.size==(1080,1920)
        (OUT/'04_F_TV_demo_oynatici.png').write_bytes(png)
        break
    time.sleep(1)
else:
    raise RuntimeError('Demo video frame not observed in the actual player')
