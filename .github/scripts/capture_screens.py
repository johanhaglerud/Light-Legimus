#!/usr/bin/env python3
"""Capture the real debug app on an Android emulator with the Light UI."""
import re, subprocess, time, xml.etree.ElementTree as ET
from pathlib import Path

OUT = Path('screenshots')
OUT.mkdir(exist_ok=True)

def adb(*args):
    return subprocess.check_output(['adb', *args], stderr=subprocess.STDOUT, timeout=30)

def nodes():
    raw = adb('shell', 'uiautomator', 'dump', '/sdcard/window.xml')
    doc = adb('shell', 'cat', '/sdcard/window.xml')
    return list(ET.fromstring(doc).iter('node'))

def tap(label, exact=True, timeout=15):
    end = time.time() + timeout
    while time.time() < end:
        for node in nodes():
            value = node.get('text', '') or node.get('content-desc', '')
            if (value == label if exact else label in value):
                b = list(map(int, re.findall(r'\d+', node.get('bounds', ''))))
                if len(b) == 4:
                    adb('shell', 'input', 'tap', str((b[0]+b[2])//2), str((b[1]+b[3])//2))
                    time.sleep(.35)
                    return
        time.sleep(1)
    labels = sorted({n.get('text', '') or n.get('content-desc', '') for n in nodes()})
    raise RuntimeError(f'Cannot find {label!r}; visible={labels[:80]}')

def shot(name):
    time.sleep(1)
    (OUT / (name+'.png')).write_bytes(adb('exec-out', 'screencap', '-p'))
    print('Captured', name, flush=True)

def dismiss_full_screen_tip():
    for node in nodes():
        if node.get('text') == 'GOT IT':
            b = list(map(int, re.findall(r'\d+', node.get('bounds', ''))))
            if len(b) == 4:
                adb('shell', 'input', 'tap', str((b[0]+b[2])//2), str((b[1]+b[3])//2))
                time.sleep(1)
            return

def type_swedish(value):
    symbols = capitals = False
    for char in value:
        if char == ' ':
            tap('MELLANSLAG')
            continue
        if char.isdigit() or char in '@:/.-_+&=!?,' :
            if not symbols: tap('123'); symbols = True
        elif symbols:
            tap('ABC'); symbols = False
        if char.isupper() != capitals and not symbols:
            tap('⇧'); capitals = not capitals
        tap(char)

def main():
    print('Starting emulator screen capture', flush=True)
    adb('shell', 'wm', 'size', '1080x1240')
    adb('shell', 'monkey', '-p', 'se.clearcountdown.legimus', '1')
    print('App launched', flush=True)
    time.sleep(4)
    dismiss_full_screen_tip()
    shot('01-bokhylla-utan-inloggning')
    tap('Inställningar')
    shot('02-installningar')
    tap('Textstorlek', exact=False)
    shot('03-textstorlek')
    tap('Tillbaka')
    tap('Navigeringsnivå', exact=False)
    shot('04-navigeringsniva')
    tap('Tillbaka')
    tap('Logga in')
    shot('05-inloggning')
    tap('Användarnamn', exact=False)
    shot('06-svenskt-tangentbord')
    adb('shell', 'run-as', 'se.clearcountdown.legimus', 'touch', 'files/screenshot-fixture')
    adb('shell', 'am', 'force-stop', 'se.clearcountdown.legimus')
    adb('shell', 'monkey', '-p', 'se.clearcountdown.legimus', '1')
    time.sleep(3)
    shot('07-bokhylla')
    tap('Inställningar')
    tap('Hantera böcker')
    shot('08-hantera-bocker')
    tap('Sök och lägg till', exact=False)
    type_swedish('harry potter')
    tap('SÖK')
    time.sleep(6)
    shot('09-sokresultat')
    tap('Tillbaka')
    tap('Ta bort', exact=False)
    shot('10-ta-bort')
    tap('Tillbaka')
    tap('Tillbaka')
    tap('Tillbaka')
    # The first book's title is a dynamic result, so select its first accessible row.
    tap('En bok i bokhyllan', exact=False)
    time.sleep(3)
    shot('11-bok')
    tap('SPELA')
    time.sleep(2)
    shot('12-spelare')
    tap('Tillbaka')
    time.sleep(2)
    shot('11-bok')
    print('Screen capture complete', flush=True)

if __name__ == '__main__':
    main()
