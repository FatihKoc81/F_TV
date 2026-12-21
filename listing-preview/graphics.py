from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import sys
P = Path('listing-images')
P.mkdir(exist_ok=True)
if '--verify' in sys.argv:
    files = {'F_TV_ikon_512.png':(512,512), 'F_TV_feature_1024x500.png':(1024,500),
             '01_F_TV_kurulum.png':(1080,1920), '02_F_TV_baglanti.png':(1080,1920), '03_F_TV_M3U_listesi.png':(1080,1920),
             '04_F_TV_demo_oynatici.png':(1080,1920)}
    for name, size in files.items():
        p=P/name
        with Image.open(p) as im:
            assert im.size == size, (name, im.size)
            mode='RGBA' if name=='F_TV_ikon_512.png' else 'RGB'
            assert p.stat().st_size<8_000_000,(name,p.stat().st_size)
            im.convert(mode).save(p, optimize=True)
        if name=='F_TV_ikon_512.png':
            assert p.stat().st_size<=1_048_576, p.stat().st_size
        print(name, size,p.stat().st_size)
    sys.exit()
icons=Path('play/src/main/res/mipmap-xxxhdpi/ic_launcher.png')
Image.open(icons).convert('RGBA').resize((512,512),Image.Resampling.LANCZOS).save(P/'F_TV_ikon_512.png',optimize=True)
im=Image.new('RGB',(1024,500))
for x in range(1024):
    for y in range(500):
        s=max(0,1-(((x-784)/900)**2+((y-220)/450)**2)**.5)
        im.putpixel((x,y),(10+int(9*s),21+int(39*s),38+int(31*s)))
d=ImageDraw.Draw(im)
bold='/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
regular='/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'
d.text((86,99),'F TV',font=ImageFont.truetype(bold,72),fill='#FFFFFF')
d.rounded_rectangle((91,197,161,204),radius=4,fill='#66E0CB')
d.text((90,235),'Kendi yayınlarını izle',font=ImageFont.truetype(bold,38),fill='#F2FAFA')
d.text((91,303),'HTTPS yayınları ve M3U listeleri',font=ImageFont.truetype(regular,25),fill='#B1D6D6')
d.rounded_rectangle((654,123,935,326),radius=26,fill='#102A3C',outline='#62D9C8',width=3)
d.rounded_rectangle((677,145,913,302),radius=15,fill='#193E4E')
d.ellipse((752,187,838,273),fill='#317A78')
d.polygon([(786,209),(786,249),(817,229)],fill='#C5F7EF')
d.rounded_rectangle((762,340,827,348),radius=4,fill='#62D9C8')
im.save(P/'F_TV_feature_1024x500.png',optimize=True)
