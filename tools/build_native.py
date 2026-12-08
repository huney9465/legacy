#!/usr/bin/env python3
"""Compile native/lmpresence.cpp (JNI bridge to the Discord Social SDK) with the Android NDK that GitHub's ubuntu runner already has.
Needs build/presence/<abi>/libdiscord_partner_sdk.so  (made by tools/build_presence.py).  Output: build/presence/<abi>/liblmpresence.so
Also puts the SDK's java jars in build/presence/jars/ so inject_java.py can dex them into the APK.
Safe: if anything is missing it prints a warning and exits 0 -> APK is built without Discord presence."""
import glob, os, subprocess, sys, zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PRES = os.path.join(ROOT, "build", "presence")
AAR = os.path.join(ROOT, "libs", "discord_partner_sdk.aar")
TRIPLE = {"arm64-v8a": "aarch64-linux-android24", "armeabi-v7a": "armv7a-linux-androideabi24"}

if not glob.glob(os.path.join(PRES, "*", "libdiscord_partner_sdk.so")):
    print("no SDK libs -> skipping native presence bridge"); sys.exit(0)
ndk = os.environ.get("ANDROID_NDK_LATEST_HOME") or os.environ.get("ANDROID_NDK_HOME") or os.environ.get("ANDROID_NDK_ROOT")
if not ndk or not os.path.isdir(ndk):
    c = glob.glob("/usr/local/lib/android/sdk/ndk/*")
    ndk = sorted(c)[-1] if c else None
if not ndk:
    print("::warning::Android NDK not found -> building WITHOUT Discord presence"); 
    for f in glob.glob(os.path.join(PRES, "*", "*.so")): os.remove(f)
    sys.exit(0)
bin_ = os.path.join(ndk, "toolchains", "llvm", "prebuilt", "linux-x86_64", "bin")
inc = os.path.join(ROOT, "build", "aar_inc"); os.makedirs(inc, exist_ok=True)
jars = os.path.join(PRES, "jars"); os.makedirs(jars, exist_ok=True)
with zipfile.ZipFile(AAR if os.path.exists(AAR) else glob.glob(os.path.join(ROOT, "libs", "*.aar"))[0]) as z:
    for n in z.namelist():
        if n.startswith("prefab/modules/discord_partner_sdk/include/") and n.endswith(".h"):
            open(os.path.join(inc, os.path.basename(n)), "wb").write(z.read(n))
        if n.startswith("libs/") and n.endswith(".jar"):
            open(os.path.join(jars, os.path.basename(n)), "wb").write(z.read(n))
ok = True
for abi, tr in TRIPLE.items():
    d = os.path.join(PRES, abi)
    if not os.path.exists(os.path.join(d, "libdiscord_partner_sdk.so")): continue
    cmd = [os.path.join(bin_, tr + "-clang++"), "-std=c++17", "-shared", "-fPIC", "-O2", "-static-libstdc++", "-Wl,--no-undefined", "-I", inc,
           os.path.join(ROOT, "native", "lmpresence.cpp"), "-L", d, "-ldiscord_partner_sdk", "-llog",
           "-o", os.path.join(d, "liblmpresence.so")]
    print("+", " ".join(cmd), flush=True)
    r = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    print(r.stdout[-4000:])
    if r.returncode != 0: ok = False
if not ok:
    print("::warning::native bridge did not compile -> building WITHOUT Discord presence")
    for f in glob.glob(os.path.join(PRES, "*", "*.so")): os.remove(f)
    for f in glob.glob(os.path.join(jars, "*.jar")): os.remove(f)
else:
    print("native bridge OK:", glob.glob(os.path.join(PRES, "*", "liblmpresence.so")))
