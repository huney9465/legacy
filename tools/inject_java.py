#!/usr/bin/env python3
"""Compile ./java/*.java and inject them into the unsigned APK made by tools/build.py.

Why: this repo has no Kotlin/Java source - classes.dex is already compiled. The 5 fixed classes
(MainActivity, PlaybackService, Announcer, FileChooser, MediaButtonRx) live in ./java and are
compiled here against the app's OWN classes, then:
  * the new classes become classes.dex  (Android loads classes.dex first, so they win)
  * the old classes.dex becomes classes2.dex (everything else keeps working)
  * AndroidManifest.xml gets  stopWithTask=false  on the service + the MediaButtonRx receiver
    (only the manifest is taken from the apktool rebuild; resources.arsc stays the original -
     the resource IDs were checked to be identical)

usage: python3 tools/inject_java.py build/unsigned.apk [out.apk]      (default: in place)
Needs: java + javac 17, python3, internet (downloads android.jar, dex2jar, apktool once).
"""
import glob, os, re, shutil, subprocess, sys, urllib.request, zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APK_IN = os.path.abspath(sys.argv[1])
APK_OUT = os.path.abspath(sys.argv[2]) if len(sys.argv) > 2 else APK_IN
WORK = os.path.join(ROOT, "build", "inject")
TOOLS = os.path.join(ROOT, "build", "tools")
JAVA_SRC = sorted(glob.glob(os.path.join(ROOT, "java", "**", "*.java"), recursive=True))

URLS = {
    "android.jar": "https://github.com/Sable/android-platforms/raw/master/android-34/android.jar",
    "dex2jar.zip": "https://github.com/pxb1988/dex2jar/releases/download/v2.4/dex-tools-v2.4.zip",
    "apktool.jar": "https://github.com/iBotPeaches/Apktool/releases/download/v2.9.3/apktool_2.9.3.jar",
}

# ---- v27: native ExoPlayer (androidx.media3) -------------------------------------------------------
# The song is played by ExoPlayer inside PlaybackService (a foreground service), NOT by the WebView's <audio>.
# media3 + guava are downloaded here, compiled against, and dexed with D8 (R8 jar) into extra dex files.
MEDIA3_VER = "1.4.1"
GMAVEN = "https://dl.google.com/dl/android/maven2"
MEDIA3_MODULES = ["media3-common", "media3-exoplayer", "media3-container", "media3-datasource",
                  "media3-decoder", "media3-extractor", "media3-database"]
LIB_JARS = {   # name -> list of candidate urls (first that downloads wins)
    "guava.jar": ["https://repo1.maven.org/maven2/com/google/guava/guava/33.0.0-android/guava-33.0.0-android.jar",
                  "https://repo1.maven.org/maven2/com/google/guava/guava/32.1.3-android/guava-32.1.3-android.jar"],
    "failureaccess.jar": ["https://repo1.maven.org/maven2/com/google/guava/failureaccess/1.0.2/failureaccess-1.0.2.jar",
                          "https://repo1.maven.org/maven2/com/google/guava/failureaccess/1.0.1/failureaccess-1.0.1.jar"],
    "r8.jar": [GMAVEN + "/com/android/tools/r8/8.5.35/r8-8.5.35.jar",
               GMAVEN + "/com/android/tools/r8/8.3.37/r8-8.3.37.jar",
               GMAVEN + "/com/android/tools/r8/8.2.47/r8-8.2.47.jar",
               "https://maven.google.com/com/android/tools/r8/8.5.35/r8-8.5.35.jar"],
}


def run(cmd, **kw):
    print("+", " ".join(cmd) if isinstance(cmd, list) else cmd, flush=True)
    r = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, **kw)
    out = "\n".join(l for l in r.stdout.splitlines() if "JAVA_TOOL_OPTIONS" not in l)
    if r.returncode != 0:
        print(out)
        sys.exit(f"FAILED ({r.returncode}): {cmd}")
    return out


def fetch(name):
    p = os.path.join(TOOLS, name)
    if os.path.exists(p) and os.path.getsize(p) > 1_000_000:
        return p
    os.makedirs(TOOLS, exist_ok=True)
    for i in range(3):
        try:
            print("downloading", URLS[name], flush=True)
            urllib.request.urlretrieve(URLS[name], p)
            if os.path.getsize(p) > 1_000_000:
                return p
        except Exception as e:
            print("retry:", e)
    sys.exit(f"could not download {name}")


def fetch_any(name, urls, min_size=10_000):
    p = os.path.join(TOOLS, name)
    if os.path.exists(p) and os.path.getsize(p) > min_size:
        return p
    os.makedirs(TOOLS, exist_ok=True)
    vend = os.path.join(ROOT, "tools", "vendor", name)   # v25.16: a copy committed in the repo is used first (no download at all)
    if os.path.exists(vend) and os.path.getsize(vend) > min_size:
        shutil.copy(vend, p)
        print("using", vend, flush=True)
        return p
    last = None
    # v25.16: Maven Central answers 429 (too many requests) to CI runners. Try the same file on other Maven Central mirrors,
    # send a normal User-Agent, and wait a little between rounds.
    import time
    MIRRORS = ["https://maven-central.storage-download.googleapis.com/maven2/", "https://repo.maven.apache.org/maven2/",
               "https://maven.aliyun.com/repository/central/"]
    all_urls = []
    for u in urls:
        all_urls.append(u)
        if u.startswith("https://repo1.maven.org/maven2/"):
            all_urls += [m + u[len("https://repo1.maven.org/maven2/"):] for m in MIRRORS]
    for rnd in range(4):
        for u in all_urls:
            try:
                print("downloading", u, flush=True)
                req = urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0 (X11; Linux x86_64) LegacyMusicBuild/1.0"})
                with urllib.request.urlopen(req, timeout=120) as r, open(p, "wb") as f:
                    shutil.copyfileobj(r, f)
                if os.path.getsize(p) > min_size:
                    return p
            except Exception as e:
                last = e
                print("retry/next:", e, flush=True)
        time.sleep(10 * (rnd + 1))
    sys.exit(f"could not download {name}: {last}")


def fetch_media3_jars():
    """media3 modules are .aar files: take classes.jar out of each one."""
    out = []
    for m in MEDIA3_MODULES:
        jar = os.path.join(TOOLS, f"{m}-{MEDIA3_VER}.jar")
        if not (os.path.exists(jar) and os.path.getsize(jar) > 1000):
            aar = os.path.join(TOOLS, f"{m}-{MEDIA3_VER}.aar")
            fetch_any(os.path.basename(aar), [f"{GMAVEN}/androidx/media3/{m}/{MEDIA3_VER}/{m}-{MEDIA3_VER}.aar"], 1000)
            with zipfile.ZipFile(aar) as z:
                open(jar, "wb").write(z.read("classes.jar"))
        out.append(jar)
    return out


if not JAVA_SRC:
    sys.exit("no .java files in ./java - nothing to inject")
shutil.rmtree(WORK, ignore_errors=True)
os.makedirs(WORK)

android_jar = fetch("android.jar")
apktool = fetch("apktool.jar")
d2j_zip = fetch("dex2jar.zip")
d2j_dir = os.path.join(TOOLS, "dex-tools-v2.4")
if not os.path.isdir(d2j_dir):
    with zipfile.ZipFile(d2j_zip) as z:
        z.extractall(TOOLS)
    d2j_dir = glob.glob(os.path.join(TOOLS, "dex-tools*"))[0]

# 1. the app's own classes (for compiling against): classes.dex -> jar, class version 50 -> 52
with zipfile.ZipFile(APK_IN) as z:
    names = z.namelist()
    open(os.path.join(WORK, "orig.dex"), "wb").write(z.read("classes.dex"))
if any(re.fullmatch(r"classes\d+\.dex", n) for n in names):
    sys.exit("the APK already has classes2.dex - this script expects a single classes.dex")
run(["bash", os.path.join(d2j_dir, "d2j-dex2jar.sh"), "-f", "-o", os.path.join(WORK, "app.jar"), os.path.join(WORK, "orig.dex")])
with zipfile.ZipFile(os.path.join(WORK, "app.jar")) as src, \
        zipfile.ZipFile(os.path.join(WORK, "app52.jar"), "w", zipfile.ZIP_DEFLATED) as dst:
    for i in src.infolist():
        d = src.read(i.filename)
        if i.filename.endswith(".class") and d[:4] == b"\xca\xfe\xba\xbe":
            d = d[:6] + b"\x00\x34" + d[8:]
        dst.writestr(i.filename, d)

# 2. javac (-source 8: media3 is Java 8 code; D8 below desugars lambdas / interface methods for the phone)
media3_jars = fetch_media3_jars()
guava = fetch_any("guava.jar", LIB_JARS["guava.jar"])
failure = fetch_any("failureaccess.jar", LIB_JARS["failureaccess.jar"], 1000)   # this jar is tiny (~5 KB)
r8 = fetch_any("r8.jar", LIB_JARS["r8.jar"], 1_000_000)
LIBS = media3_jars + [guava, failure]
SDK_JARS = sorted(glob.glob(os.path.join(ROOT, "build", "presence", "jars", "*.jar")))   # Discord Social SDK java part (optional)
LIBS += SDK_JARS
cls = os.path.join(WORK, "classes")
os.makedirs(cls)
cp = os.pathsep.join([os.path.join(WORK, "app52.jar")] + LIBS)
out = run(["javac", "-encoding", "UTF-8", "-nowarn", "-source", "8", "-target", "8",
           "-bootclasspath", android_jar, "-classpath", cp, "-d", cls] + JAVA_SRC)
nclass = len(glob.glob(os.path.join(cls, "**", "*.class"), recursive=True))
print(f"compiled {len(JAVA_SRC)} java files -> {nclass} classes")
run(["jar", "cf", os.path.join(WORK, "new.jar"), "-C", cls, "."])

def d8(out_dir, inputs, classpath):
    os.makedirs(out_dir, exist_ok=True)
    cmd = ["java", "-cp", r8, "com.android.tools.r8.D8", "--release", "--min-api", "24",
           "--lib", android_jar, "--output", out_dir]
    for c in classpath:
        cmd += ["--classpath", c]
    run(cmd + inputs)
    names = sorted(os.listdir(out_dir), key=lambda n: (len(n), n))   # classes.dex, classes2.dex, ...
    return [os.path.join(out_dir, n) for n in names if n.endswith(".dex")]

# our own classes -> one dex (it must come FIRST: it replaces MainActivity / PlaybackService of the old dex)
new_dex_files = d8(os.path.join(WORK, "d8_new"), [os.path.join(WORK, "new.jar")], LIBS + [os.path.join(WORK, "app52.jar")])
assert len(new_dex_files) == 1, "our classes should fit in ONE dex file"
# the libraries (media3 + guava) -> their own dex files (D8 splits them by itself if they exceed 64K methods)
lib_dex_files = d8(os.path.join(WORK, "d8_libs"), LIBS, [])
for f in new_dex_files + lib_dex_files:
    assert open(f, "rb").read(4) == b"dex\n", f + " is not a dex file"
print("dex: ours", [os.path.getsize(f) for f in new_dex_files], " libs", [os.path.getsize(f) for f in lib_dex_files])

# 3. manifest: text edit through apktool, then take ONLY the binary manifest of the rebuild
dec = os.path.join(WORK, "dec")
run(["java", "-jar", apktool, "d", "-s", "-f", "-o", dec, APK_IN])
mp = os.path.join(dec, "AndroidManifest.xml")
t = open(mp, encoding="utf-8").read()
if "stopWithTask" not in t:
    m = re.search(r'<service\b[^>]*android:name="com\.legacymusic\.app\.PlaybackService"[^>]*?/>', t)
    assert m, "PlaybackService <service> not found in manifest"
    t = t[:m.end() - 2] + ' android:stopWithTask="false"' + t[m.end() - 2:]
# v23.8-fix4: Android 16 Live Updates (the status-bar chip with the song name) need this non-runtime
# permission, otherwise the system refuses to promote the notification. On older Android it is
# simply an unknown permission and is ignored.
if "POST_PROMOTED_NOTIFICATIONS" not in t:
    m = re.search(r'<uses-permission\b[^>]*?/>', t)
    perm = '\n    <uses-permission android:name="android.permission.POST_PROMOTED_NOTIFICATIONS"/>'
    if m:
        t = t[:m.end()] + perm + t[m.end():]
    else:
        m = re.search(r'<application\b', t)
        assert m, "<application> not found in manifest"
        t = t[:m.start()] + perm.lstrip("\n") + "\n    " + t[m.start():]
# v25.16: legacymusic://listen?id=..&t=..&a=.. (the Discord / website "Play on Legacy Music" button) opens the song in the app
if 'android:host="listen"' not in t:
    i = t.find('com.legacymusic.app.MainActivity"')
    assert i >= 0, "MainActivity not found in manifest"
    j = t.find("</activity>", i)
    assert j >= 0, "</activity> of MainActivity not found"
    flt = ('\n            <intent-filter>\n                <action android:name="android.intent.action.VIEW"/>'
           '\n                <category android:name="android.intent.category.DEFAULT"/>'
           '\n                <category android:name="android.intent.category.BROWSABLE"/>'
           '\n                <data android:scheme="legacymusic" android:host="listen"/>'
           '\n            </intent-filter>\n        ')
    t = t[:j] + flt + t[j:]
if "MediaButtonRx" not in t:
    rx = ('\n        <receiver android:enabled="true" android:exported="true" android:name="com.legacymusic.app.MediaButtonRx">'
          '\n            <intent-filter>\n                <action android:name="android.intent.action.MEDIA_BUTTON"/>'
          '\n            </intent-filter>\n        </receiver>')
    m = re.search(r'<service\b[^>]*android:name="com\.legacymusic\.app\.PlaybackService"[^>]*?/>', t)
    t = t[:m.end()] + rx + t[m.end():]
if "<queries>" not in t and "com.discord.socialsdk.rpc.IDiscordRpcService" not in t:   # SDK manifest part: lets the SDK see the Discord app / Custom Tabs (Android 11+)
    m = re.search(r'<application\b', t)
    assert m, "<application> not found in manifest"
    t = t[:m.start()] + ('<queries>\n        <intent><action android:name="android.support.customtabs.action.CustomTabsService"/></intent>\n'
                         '        <intent><action android:name="com.discord.socialsdk.rpc.IDiscordRpcService"/></intent>\n'
                         '        <package android:name="com.discord"/>\n    </queries>\n    ') + t[m.start():]
PRES_LIBS = sorted(glob.glob(os.path.join(ROOT, "build", "presence", "*", "*.so")))
if PRES_LIBS and "socialsdk.AuthenticationActivity" not in t:   # Discord login page returns to  discord-<appid>:/authorize/callback
    j = t.rfind("</application>")
    assert j >= 0, "</application> not found in manifest"
    t = t[:j] + ('    <activity android:name="com.discord.socialsdk.AuthenticationActivity" android:exported="true" android:launchMode="singleTask"'
                 ' android:theme="@android:style/Theme.Translucent.NoTitleBar">\n            <intent-filter>\n'
                 '                <action android:name="android.intent.action.VIEW"/>\n                <category android:name="android.intent.category.DEFAULT"/>\n'
                 '                <category android:name="android.intent.category.BROWSABLE"/>\n'
                 '                <data android:scheme="discord-1522619721659318353" android:path="/authorize/callback"/>\n'
                 '            </intent-filter>\n        </activity>\n    ') + t[j:]
    if "android.permission.INTERNET" not in t:
        t = t.replace("<application", '<uses-permission android:name="android.permission.INTERNET"/>\n    <application', 1)   # v25.16: Discord presence libs (optional)
if PRES_LIBS and 'android:extractNativeLibs="false"' in t:
    t = t.replace('android:extractNativeLibs="false"', 'android:extractNativeLibs="true"')   # libs are unpacked at install -> no zip alignment trouble
open(mp, "w", encoding="utf-8").write(t)
rebuilt = os.path.join(WORK, "rebuilt.apk")
run(["java", "-jar", apktool, "b", "-f", "-o", rebuilt, dec])
with zipfile.ZipFile(rebuilt) as z:
    new_manifest = z.read("AndroidManifest.xml")

# 4. assemble: manifest swapped, new classes.dex first, old one kept as classes2.dex
tmp = APK_OUT + ".tmp"
with zipfile.ZipFile(APK_IN) as zin, zipfile.ZipFile(tmp, "w") as zout:
    def put(info, data):
        zi = zipfile.ZipInfo(info.filename, (2026, 1, 1, 0, 0, 0))
        zi.compress_type = info.compress_type
        zi.external_attr = info.external_attr
        zout.writestr(zi, data)
    for info in zin.infolist():
        data = zin.read(info.filename)
        if info.filename == "AndroidManifest.xml":
            put(info, new_manifest)
        elif info.filename == "classes.dex":
            put(info, open(new_dex_files[0], "rb").read())
            nxt = 2
            for f in lib_dex_files:   # media3 + guava
                zi = zipfile.ZipInfo(f"classes{nxt}.dex"); zi.compress_type = info.compress_type; zi.external_attr = info.external_attr
                put(zi, open(f, "rb").read()); nxt += 1
            i2 = zipfile.ZipInfo(f"classes{nxt}.dex"); i2.compress_type = info.compress_type; i2.external_attr = info.external_attr
            put(i2, data)
        else:
            put(info, data)
if PRES_LIBS:
    with zipfile.ZipFile(tmp, "a") as zout:
        for f in PRES_LIBS:
            abi = os.path.basename(os.path.dirname(f))
            zi = zipfile.ZipInfo(f"lib/{abi}/{os.path.basename(f)}", (2026, 1, 1, 0, 0, 0)); zi.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi, open(f, "rb").read())
    print("presence libs added:", [os.path.relpath(f, ROOT) for f in PRES_LIBS])
os.replace(tmp, APK_OUT)
with zipfile.ZipFile(APK_OUT) as z:
    assert z.testzip() is None
    print("OK:", APK_OUT, "->", [n for n in z.namelist() if n.endswith(".dex")], "manifest", len(new_manifest), "bytes")
