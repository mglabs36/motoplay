"""Sanal telefonda güncelleme denemesi: eski derlemeyi kurar, uygulama içinden Releases'teki sürüme günceller."""
import json, os, re, subprocess, sys, time, urllib.request
P = "com.motoplay.app"; OUT = "device"; os.makedirs(OUT, exist_ok=True)

def adb(*a, inp=None):
    return subprocess.run(["adb", *a], capture_output=True, text=True, input=inp, timeout=120).stdout
def sh(c): return adb("shell", c)
def shot(n):
    with open(f"{OUT}/{n}.png", "wb") as f: f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def nodes():
    sh("uiautomator dump /sdcard/u.xml"); x = sh("cat /sdcard/u.xml")
    r = []
    for m in re.finditer(r"<node [^>]*>", x):
        t = re.search(r' text="([^"]*)"', m[0]); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', m[0])
        if t and b and t[1]: r.append((t[1], (int(b[1]) + int(b[3])) // 2, (int(b[2]) + int(b[4])) // 2))
    return r
def tap(pattern, timeout=60):
    end = time.time() + timeout; n = []
    while time.time() < end:
        n = nodes()
        for t, x, y in n:
            if re.fullmatch(pattern, t, re.I): print("dokun:", t); sh(f"input tap {x} {y}"); return True
        time.sleep(1.5)
    print("bulunamadı:", pattern, "| ekranda:", [t for t, _, _ in n]); return False
def version():
    m = re.search(r"versionCode=(\d+)", sh(f"dumpsys package {P}")); return int(m[1]) if m else 0
def fatal(): return re.findall(r"FATAL EXCEPTION[\s\S]{0,1500}", adb("logcat", "-d", "-s", "AndroidRuntime:E"))
def finish(ok, why=""):
    shot("99_son"); open(f"{OUT}/logcat.txt", "w").write(adb("logcat", "-d"))
    for f in fatal(): print(f)
    print("KAYIT:", adb("logcat", "-d", "-s", "MotoPlayUpdate"))
    print("SONUÇ:", "BAŞARILI" if ok else "BAŞARISIZ", why); sys.exit(0 if ok else 1)

req = urllib.request.Request("https://api.github.com/repos/mglabs36/motoplay/releases/latest", headers={"Authorization": "Bearer " + os.environ["GH_TOKEN"]})
want = int(json.load(urllib.request.urlopen(req))["tag_name"].split(".")[-1])
adb("root"); time.sleep(3); adb("wait-for-device")
print(adb("install", "-g", sys.argv[1])); old = version(); print("yüklü:", old, "yayındaki:", want)
uid = re.search(r"(?:userId|appId)=(\d+)", sh(f"dumpsys package {P}"))[1]
d = f"/data/data/{P}/shared_prefs"
xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"settings\">{&quot;onboarded&quot;:true}</string></map>"
open("p.xml", "w").write(xml); adb("push", "p.xml", "/data/local/tmp/p.xml")
sh(f"mkdir -p {d}; cp /data/local/tmp/p.xml {d}/motoplay.xml; chown -R {uid}:{uid} {d}; chmod 771 {d}; chmod 660 {d}/motoplay.xml; restorecon -R /data/data/{P}")
sh("settings put secure immersive_mode_confirmations confirmed")
adb("logcat", "-c"); sh(f"am start -n {P}/.MainActivity"); time.sleep(12); tap("Got it", 5); shot("01_acilis")
if fatal(): finish(False, "açılışta çöktü")
if not tap("Güncelle", 60): finish(False, "güncelleme kartı çıkmadı")
time.sleep(1); shot("02_indirme")
if tap("Allow from this source", 90):
    time.sleep(2); shot("03_izin"); sh("input keyevent 4"); time.sleep(4)
for k in range(3):
    if tap("Update|Install", 20): break
    # Android izin değişince uygulamayı kapatmış olabilir: yeniden aç, kaldığı dosyayla sürsün
    shot(f"04_deneme{k}"); sh(f"am start -n {P}/.MainActivity"); time.sleep(5); tap("Güncelle|Kur|İndir ve kur", 10)
else: finish(False, "kurulum ekranı açılmadı")
shot("05_kurulum")
end = time.time() + 90
while time.time() < end and version() != want: time.sleep(2)
new = version(); print("kurulan:", new)
if new != want: finish(False, "sürüm değişmedi")
adb("logcat", "-c"); tap("Open", 15) or sh(f"am start -n {P}/.MainActivity"); time.sleep(12); shot("06_yeni_surum")
n = [t for t, _, _ in nodes()]; print(n[:20])
finish(not fatal() and bool(n) and "Yeni sürüm hazır" not in n and "Başlayalım" not in n and "km/sa" in n, f"{old} -> {new}")
