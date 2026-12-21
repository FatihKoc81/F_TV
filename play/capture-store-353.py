from pathlib import Path
import re, struct, subprocess, time, xml.etree.ElementTree as ET
out = Path('store-images')
out.mkdir()
def adb(*args):
    return subprocess.check_output(['adb', *args], timeout=30)
def get_nodes():
    path = '/data/local/tmp/ftv-353-store.xml'
    adb('shell', 'uiautomator', 'dump', path)
    return list(ET.fromstring(adb('shell', 'cat', path)).iter('node'))
def find(label):
    for _ in range(5):
        try:
            for node in get_nodes():
                if label in (node.get('text'), node.get('content-desc')):
                    return node
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(1)
    raise RuntimeError('Missing expected UI control: ' + label)
def tap(label):
    bounds = list(map(int, re.findall(r'\d+', find(label).get('bounds'))))
    adb('shell', 'input', 'tap', str((bounds[0]+bounds[2])//2), str((bounds[1]+bounds[3])//2))
def screenshot(name):
    time.sleep(1.2)
    png = adb('exec-out', 'screencap', '-p')
    assert png[:8] == b'\x89PNG\r\n\x1a\n' and struct.unpack('>II', png[16:24]) == (1080, 1920)
    assert len(png) > 10000
    (out / name).write_bytes(png)
    print('Real emulator capture: ' + name + ' 1080x1920')
adb('shell', 'cmd', 'statusbar', 'collapse')
adb('shell', 'settings', 'put', 'global', 'sysui_demo_allowed', '1')
for args in [('enter',), ('clock','hhmm','0941'), ('battery','level','100','plugged','false'), ('notifications','visible','false')]:
    adb('shell', 'am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command', args[0], *(part for i in range(1,len(args),2) for part in ('-e', args[i], args[i+1])))
find('KENDİ YAYINLARIN')
screenshot('01-ana-sayfa.png')
tap('Menü')
tap('Ayarlar')
find('Gizlilik Politikası')
screenshot('02-ayarlar.png')
assert (out/'01-ana-sayfa.png').read_bytes() != (out/'02-ayarlar.png').read_bytes()
