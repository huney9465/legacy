#!/usr/bin/env python3
"""Discord presence step of the build.

Takes libs/discord_partner_sdk.aar (or downloads it from the DISCORD_SDK_URL secret when the file
is not in the repo) and unpacks the native libraries into  build/presence/<abi>/*.so .
tools/inject_java.py then copies those files into the APK as lib/<abi>/*.so
(and switches extractNativeLibs to true in the manifest).

Safe to run when there is no SDK: it prints a note and exits 0, the APK is built without it.
"""
import os, shutil, sys, urllib.request, zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
AAR = os.path.join(ROOT, "libs", "discord_partner_sdk.aar")
OUT = os.path.join(ROOT, "build", "presence")
ABIS = ("arm64-v8a", "armeabi-v7a")

if not os.path.exists(AAR):
    url = os.environ.get("DISCORD_SDK_URL", "").strip()
    if not url:
        print("No libs/discord_partner_sdk.aar and no DISCORD_SDK_URL secret -> building WITHOUT Discord presence.")
        sys.exit(0)
    os.makedirs(os.path.dirname(AAR), exist_ok=True)
    print("downloading the SDK from DISCORD_SDK_URL ...")
    urllib.request.urlretrieve(url, AAR)

if os.path.getsize(AAR) < 1_000_000 or not zipfile.is_zipfile(AAR):
    print(f"::warning::{AAR} is not a valid .aar (too small / not a zip) -> building WITHOUT Discord presence.")
    sys.exit(0)

shutil.rmtree(OUT, ignore_errors=True)
found = []
with zipfile.ZipFile(AAR) as z:
    for n in z.namelist():
        p = n.split("/")
        if len(p) == 3 and p[0] == "jni" and p[1] in ABIS and p[2].endswith(".so"):
            d = os.path.join(OUT, p[1])
            os.makedirs(d, exist_ok=True)
            with open(os.path.join(d, p[2]), "wb") as f:
                f.write(z.read(n))
            found.append(f"{p[1]}/{p[2]}")
if not found:
    print("::warning::no jni/<abi>/*.so inside the .aar -> building WITHOUT Discord presence.")
    sys.exit(0)
print("Discord SDK libs ready for the APK:", ", ".join(sorted(found)))
