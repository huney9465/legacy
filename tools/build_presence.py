#!/usr/bin/env python3
"""Discord Rich Presence - step 1: take the Discord Social SDK native libs out of libs/discord_partner_sdk.aar
and put them in build/presence/<abi>/libdiscord_partner_sdk.so.
tools/build_native.py (step 2) then compiles native/lmpresence.cpp against them, and tools/inject_java.py adds the
libs + the SDK java jar into the APK.

If libs/discord_partner_sdk.aar is missing, the DISCORD_SDK_URL secret (direct link to the .aar) is tried.
Safe: when nothing is available it prints a warning and exits 0 -> the APK is built without Discord presence."""
import os, sys, zipfile, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
AAR = os.path.join(ROOT, "libs", "discord_partner_sdk.aar")
PRES = os.path.join(ROOT, "build", "presence")
ABIS = ("arm64-v8a", "armeabi-v7a")

if not os.path.exists(AAR):
    url = os.environ.get("DISCORD_SDK_URL", "").strip()
    if url:
        try:
            os.makedirs(os.path.dirname(AAR), exist_ok=True)
            print("downloading the Discord SDK from DISCORD_SDK_URL ...")
            urllib.request.urlretrieve(url, AAR)
        except Exception as e:
            print("::warning::could not download the Discord SDK:", e)
if not os.path.exists(AAR):
    print("::warning::libs/discord_partner_sdk.aar not found -> building WITHOUT Discord presence")
    sys.exit(0)

try:
    got = []
    with zipfile.ZipFile(AAR) as z:
        names = set(z.namelist())
        for abi in ABIS:
            n = "jni/%s/libdiscord_partner_sdk.so" % abi
            if n not in names:
                continue
            d = os.path.join(PRES, abi)
            os.makedirs(d, exist_ok=True)
            with open(os.path.join(d, "libdiscord_partner_sdk.so"), "wb") as f:
                f.write(z.read(n))
            got.append(abi)
    if got:
        print("Discord SDK libs extracted for:", ", ".join(got))
    else:
        print("::warning::no jni/<abi>/libdiscord_partner_sdk.so inside the AAR -> building WITHOUT Discord presence")
except Exception as e:
    print("::warning::Discord SDK extract failed (%s) -> building WITHOUT Discord presence" % e)
sys.exit(0)
