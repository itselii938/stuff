#!/usr/bin/env python3
"""
Builds Stuff (release by default, or --debug) and publishes the APK + manifest.json to ~/Documents/ota-server.
Usage:
  python3 scripts/publish_ota.py --bump --changelog "..."   # Bump version, build release, publish
  python3 scripts/publish_ota.py --debug                    # Build debug and publish
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import zipfile
from datetime import date

STUFF = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OTA_DIR = os.path.expanduser("~/Documents/ota-server")


def read_version():
    bg = open(os.path.join(STUFF, "app/build.gradle.kts")).read()
    code = int(re.search(r"versionCode\s*=\s*(\d+)", bg).group(1))
    name = re.search(r'versionName\s*=\s*"([^"]+)"', bg).group(1)
    return code, name


def bump_version():
    bg_path = os.path.join(STUFF, "app/build.gradle.kts")
    bg = open(bg_path).read()
    code = int(re.search(r"versionCode\s*=\s*(\d+)", bg).group(1)) + 1
    name = re.search(r'versionName\s*=\s*"([^"]+)"', bg).group(1)
    parts = name.split(".")
    if len(parts) == 3 and parts[2].isdigit():
        parts[2] = str(int(parts[2]) + 1)
        new_name = ".".join(parts)
    else:
        new_name = f"{name}.{code}"
    bg = re.sub(r"versionCode\s*=\s*\d+", f"versionCode = {code}", bg, count=1)
    bg = re.sub(r'versionName\s*=\s*"[^"]+"', f'versionName = "{new_name}"', bg, count=1)
    open(bg_path, "w").write(bg)
    return code, new_name


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--debug", action="store_true", help="Build debug APK instead of release")
    parser.add_argument("--release", action="store_true", help="Build release APK (default)")
    parser.add_argument("--bump", action="store_true", help="Auto-increment versionCode and patch versionName")
    parser.add_argument("--changelog", default="Updated bundled mini-apps.")
    args = parser.parse_args()

    if args.bump:
        c, n = bump_version()
        print(f"Bumped Stuff to v{n} (versionCode {c})")

    is_release = not args.debug
    task = ":app:assembleRelease" if is_release else ":app:assembleDebug"
    subprocess.run(["./gradlew", ":core-hub:testDebugUnitTest", task], cwd=STUFF, check=True)

    apk_rel = "app/build/outputs/apk/release/app-release.apk" if is_release else "app/build/outputs/apk/debug/app-debug.apk"
    apk_src = os.path.join(STUFF, apk_rel)
    if not os.path.exists(apk_src):
        apk_src = os.path.join(STUFF, "app/build/outputs/apk/release/app-release-unsigned.apk")

    ver_code, ver_name = read_version()
    dest_dir = os.path.join(OTA_DIR, "apps", "com.yilai.stuff", ver_name)
    os.makedirs(dest_dir, exist_ok=True)
    zip_dst = os.path.join(dest_dir, "app.apk.zip")
    raw_apk_dst = os.path.join(dest_dir, "app.apk")
    if os.path.exists(raw_apk_dst):
        os.remove(raw_apk_dst)
    with zipfile.ZipFile(zip_dst, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
        zf.write(apk_src, arcname="app.apk")

    h = hashlib.sha256()
    with open(zip_dst, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)

    manifest = {
        "packageName": "com.yilai.stuff",
        "name": "Stuff",
        "versionCode": ver_code,
        "versionName": ver_name,
        "tagline": "All mini-apps in one multi-window hub",
        "description": "Monolithic SuperApp bundling mini-apps with foldered Launcher hub, customizable process isolation, and an internal permission broker.",
        "changelog": args.changelog,
        "releaseDate": str(date.today()),
        "minSdk": 33,
        "targetSdk": 37,
        "archiveFormat": "apk.zip",
        "fileName": "app.apk.zip",
        "fileSize": os.path.getsize(zip_dst),
        "sha256": h.hexdigest(),
    }
    with open(os.path.join(dest_dir, "manifest.json"), "w") as f:
        json.dump(manifest, f, indent=2)
    print(f"Published com.yilai.stuff v{ver_name} ({manifest['fileSize']} bytes, app.apk.zip) -> {dest_dir}")

    # Keep only the latest 2 versions in OTA_DIR/apps/com.yilai.stuff
    app_ota_root = os.path.join(OTA_DIR, "apps", "com.yilai.stuff")
    versions = []
    for entry in os.listdir(app_ota_root):
        vdir = os.path.join(app_ota_root, entry)
        mpath = os.path.join(vdir, "manifest.json")
        if os.path.isdir(vdir) and os.path.exists(mpath):
            try:
                vc = json.load(open(mpath)).get("versionCode", 0)
            except Exception:
                vc = 0
            versions.append((vc, os.path.getmtime(mpath), vdir))
    versions.sort(key=lambda x: (x[0], x[1]), reverse=True)
    for _, _, old_dir in versions[2:]:
        shutil.rmtree(old_dir, ignore_errors=True)
        print(f"Removed older OTA version: {old_dir}")


if __name__ == "__main__":
    main()
