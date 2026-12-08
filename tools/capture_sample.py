import subprocess,time,sys,re,xml.etree.ElementTree as ET
from pathlib import Path
def adb(*args,timeout=100,raw=False):
 b=subprocess.check_output(['adb',*map(str,args)],timeout=timeout)
 return b if raw else b.decode(errors='replace').strip()
def tree():
 adb('shell','uiautomator','dump','/sdcard/bokashi-window.xml')
 txt=adb('shell','cat','/sdcard/bokashi-window.xml')
 return ET.fromstring(txt)
def box(label):
 for attempt in range(5):
  root=tree()
  for n in root.iter('node'):
   if label in (n.get('text'),n.get('content-desc')):
    return tuple(map(int,re.findall(r'\d+',n.get('bounds'))))
  if any('System UI isn' in (n.get('text') or '') for n in root.iter('node')):
   wait=next((n for n in root.iter('node') if n.get('text')=='Wait'),None)
   if wait is not None:
    l,t,r,b=map(int,re.findall(r'\d+',wait.get('bounds')))
    adb('shell','input','tap',(l+r)//2,(t+b)//2)
  time.sleep(1)
 raise ValueError(label)

def tap(label):
 l,t,r,b=box(label);adb('shell','input','tap',(l+r)//2,(t+b)//2)
def shot(path):
 Path(path).write_bytes(adb('exec-out','screencap','-p',raw=True))
def mark():
 l,t,r,b=box('モザイク範囲の編集')
 h=min(b-t,(r-l)*2/3);top=(t+b-h)/2
 adb('shell','input','swipe',round(l+(r-l)*.31),round(top+h*.39),round(l+(r-l)*.71),round(top+h*.73),750)
def main(folder):
 adb('shell','am','start','-W','-n','jp.local.bokashi/.MainActivity')
 box('写真を選ぶ');shot(folder+'/home.png');tap('サンプルで試す');box('隠す場所を選ぶ');mark()
 shot(folder+'/edit.png')
 adb('shell','input','swipe',230,760,230,295,400)
 tap('加工した写真を保存');time.sleep(2)
 adb('shell','input','swipe',230,760,230,295,400);box('保存した結果を開く')
 shot(folder+'/saved.png')
 adb('shell','am','force-stop','jp.local.bokashi')
 adb('shell','am','start','-W','-n','jp.local.bokashi/.MainActivity')
 box('写真を選ぶ');shot(folder+'/home.png')
if __name__=='__main__': main(sys.argv[1])
