#!/usr/bin/env python3
"""UI + real MediaSession playback smoke/stress, on disposable Android 15 emulator."""
import os, pathlib, re, subprocess, tempfile, time, wave, xml.etree.ElementTree as ET, json, struct, math
PKG="com.coldrain.music"
OUT=pathlib.Path("music-stress")
OUT.mkdir(exist_ok=True)
def adb(*args, timeout=45):
    return subprocess.check_output(["adb",*args],text=True,stderr=subprocess.STDOUT,timeout=timeout)
def shell(*args):
    return adb("shell",*args)
def wait(fn, seconds=35):
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        value=fn()
        if value:return value
        time.sleep(.35)
    raise AssertionError("Timed out: "+str(fn))
def nodes():
    try:
        shell("uiautomator","dump","/sdcard/music-window.xml")
        return list(ET.fromstring(shell("cat","/sdcard/music-window.xml")).iter("node"))
    except (subprocess.SubprocessError,ET.ParseError):return []
def tap(n):
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.attrib["bounds"]))
    shell("input","tap",str((x1+x2)//2),str((y1+y2)//2))
def find(label):
    return next((n for n in nodes() if n.get("text")==label or n.get("content-desc")==label),None)
def session():
    data=shell("dumpsys","media_session")
    i=data.find("ColdrainMusic")
    return data[i:i+6000] if i>=0 else ""
def state(code):
    return bool(re.search(r"state="+str(code)+r"\b",session()))
def sample(label,records):
    data=shell("dumpsys","meminfo",PKG)
    (OUT/(label+".txt")).write_text(data)
    match=re.search(r"TOTAL PSS:\s*(\d+)",data)
    if not match:match=re.search(r"^\s*TOTAL\s+(\d+)",data,re.M)
    if not match:raise AssertionError("No PSS in meminfo")
    records.append({"phase":label,"pss_kib":int(match.group(1))})
def fixtures():
    shell("mkdir","-p","/sdcard/Music/ColdrainStress")
    with tempfile.TemporaryDirectory() as d:
        for i in range(1,4):
            name=f"CMStress{i:02d}.wav";p=pathlib.Path(d)/name
            rate=8000
            block=b"".join(struct.pack("<h",int(200*math.sin(2*math.pi*220*n/rate))) for n in range(rate))
            with wave.open(str(p),"wb") as w:w.setparams((1,2,rate,0,"NONE","not compressed"));w.writeframes(block*120)
            dest="/sdcard/Music/ColdrainStress/"+name
            adb("push",str(p),dest)
            shell("am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file://"+dest)
records=[]
try:
    adb("logcat","-c")
    adb("install","-r","-g","app/build/outputs/apk/debug/app-debug.apk")
    fixtures()
    shell("am","force-stop",PKG)
    launch=shell("am","start","-W","-n",PKG+"/.MainActivity")
    (OUT/"launch.txt").write_text(launch)
    wait(lambda:find("CMStress01") or find("CMStress01.wav"),60)
    sample("idle",records)
    tap(wait(lambda:find("CMStress01") or find("CMStress01.wav")))
    wait(lambda:state(3) and "CMStress01" in session())
    pid=shell("pidof",PKG).strip()
    assert pid
    sample("playing",records)
    for i in range(20):
        shell("input","keyevent","87")
        time.sleep(.3)
        expected=f"CMStress{((i+1)%3)+1:02d}"
        wait(lambda:state(3) and expected in session(),15)
        assert shell("pidof",PKG).strip()==pid
        if (i+1)%5==0:sample("switch_"+str(i+1),records)
    shell("input","keyevent","3") # Home
    time.sleep(3)
    assert state(3),"Playback did not survive Home"
    sample("background",records)
    shell("input","keyevent","127")
    wait(lambda:state(2))
    shell("input","keyevent","126")
    wait(lambda:state(3))
    shell("am","start","-W","-n",PKG+"/.MainActivity")
    wait(lambda:find("Музыка"))
    assert shell("pidof",PKG).strip()==pid
    sample("return",records)
    (OUT/"result.json").write_text(json.dumps({"status":"passed","switches":20,"samples":records},indent=2))
finally:
    (OUT/"media-session.txt").write_text(shell("dumpsys","media_session"))
    (OUT/"logcat.txt").write_text(adb("logcat","-d","-t","3000"))
    (OUT/"memory.json").write_text(json.dumps(records,indent=2))
