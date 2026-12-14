#!/usr/bin/env python3
"""
Builds a Stuff channel and publishes the beta APK to ~/Documents/ota-server.

The live OTA server reads that folder through the Cloud Run bridge, so a
publish is visible immediately.

Usage:
  python3 scripts/publish_ota.py --changelog "What changed"
  python3 scripts/publish_ota.py --smp --changelog "What changed"
  python3 scripts/publish_ota.py --channel fdroid

--smp publishes a stable merge preparation build ("-smpN") on the beta channel. Those exist
outside the beta numbering on purpose: they are not betas, they are the tree getting ready to
merge, and their version codes continue from where beta100 stopped.
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import zipfile
from datetime import date, datetime, timezone

STUFF = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OTA_DIR = os.path.expanduser("~/Documents/ota-server")
BETA_PACKAGE = "com.yilai.stuff.beta"
STABLE_PACKAGE = "com.yilai.stuff"


def read_base_version():
    gradle = open(os.path.join(STUFF, "app/build.gradle.kts")).read()
    code = int(re.search(r"val stableVersionCode\s*=\s*(\d+)", gradle).group(1))
    name = re.search(r'versionName\s*=\s*"([^"]+)"', gradle).group(1)
    return code, name


BETA_LABEL_FLOOR = 100  # betas stopped there; the channel moved on to smp builds


def latest_beta_build(base_code):
    """Number from the "-betaN" label, not from the version code.

    The two used to be the same arithmetic, which broke as soon as the stable code moved.
    """
    root = os.path.join(OTA_DIR, "apps", BETA_PACKAGE)
    if not os.path.isdir(root):
        return 0
    builds = []
    for entry in os.listdir(root):
        manifest = os.path.join(root, entry, "manifest.json")
        if not os.path.isfile(manifest):
            continue
        try:
            name = str(json.load(open(manifest)).get("versionName", ""))
        except (ValueError, TypeError, OSError):
            continue
        match = re.search(r"-beta(\d+)$", name)
        if match:
            builds.append(int(match.group(1)))
    return max(builds, default=BETA_LABEL_FLOOR)


def latest_smp_build():
    root = os.path.join(OTA_DIR, "apps", BETA_PACKAGE)
    if not os.path.isdir(root):
        return 0
    builds = []
    for entry in os.listdir(root):
        manifest = os.path.join(root, entry, "manifest.json")
        if not os.path.isfile(manifest):
            continue
        try:
            name = str(json.load(open(manifest)).get("versionName", ""))
        except (ValueError, TypeError, OSError):
            continue
        match = re.search(r"-smp(\d+)$", name)
        if match:
            builds.append(int(match.group(1)))
    return max(builds, default=0)


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as file:
        for chunk in iter(lambda: file.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def prune_old_beta_versions(keep=2):
    root = os.path.join(OTA_DIR, "apps", BETA_PACKAGE)
    versions = []
    for entry in os.listdir(root):
        manifest = os.path.join(root, entry, "manifest.json")
        if not os.path.isfile(manifest):
            continue
        try:
            code = int(json.load(open(manifest)).get("versionCode", 0))
        except (ValueError, TypeError):
            code = 0
        versions.append((code, os.path.getmtime(manifest), os.path.join(root, entry)))
    versions.sort(key=lambda item: (item[0], item[1]), reverse=True)
    for _, _, old_dir in versions[keep:]:
        shutil.rmtree(old_dir, ignore_errors=True)
        print(f"Removed older beta OTA version: {old_dir}")


COUNTER_FILE = os.path.join(OTA_DIR, "apps", BETA_PACKAGE, ".version-code")


def highest_published_code(base_code):
    """Newest version code ever published on the beta channel.

    Read from the counter file as well as the manifests, because pruning keeps only two
    versions and a pruned folder must not lower the next number.
    """
    best = base_code
    if os.path.isfile(COUNTER_FILE):
        try:
            best = max(best, int(open(COUNTER_FILE).read().strip()))
        except ValueError:
            pass
    root = os.path.join(OTA_DIR, "apps", BETA_PACKAGE)
    if os.path.isdir(root):
        for entry in os.listdir(root):
            manifest = os.path.join(root, entry, "manifest.json")
            if not os.path.isfile(manifest):
                continue
            try:
                best = max(best, int(json.load(open(manifest)).get("versionCode", 0)))
            except (ValueError, TypeError, OSError):
                continue
    return best


def remember_code(code):
    os.makedirs(os.path.dirname(COUNTER_FILE), exist_ok=True)
    with open(COUNTER_FILE, "w") as handle:
        handle.write(str(code))


def build_beta(changelog, keep, smp=False):
    base_code, base_name = read_base_version()
    if smp:
        build = latest_smp_build() + 1
        version_name = f"{base_name}-smp{build}"
        build_flag = f"-PsmpBuild={build}"
    else:
        build = latest_beta_build(base_code) + 1
        version_name = f"{base_name}-beta{build}"
        build_flag = f"-PbetaBuild={build}"

    # The beta channel numbers itself. It does not inherit stableVersionCode, because a stable
    # release would then rewind the sequence and phones on the newest build would refuse the next.
    version_code = highest_published_code(base_code) + 1

    subprocess.run(
        [
            "./gradlew",
            ":core-hub:testDebugUnitTest",
            ":app:assembleBetaRelease",
            build_flag,
            f"-PchannelVersionCode={version_code}",
        ],
        cwd=STUFF,
        check=True,
    )

    apk = os.path.join(STUFF, "app/build/outputs/apk/beta/release/app-beta-release.apk")
    if not os.path.exists(apk):
        raise SystemExit(f"APK not found: {apk}")

    dest = os.path.join(OTA_DIR, "apps", BETA_PACKAGE, version_name)
    os.makedirs(dest, exist_ok=True)
    zip_path = os.path.join(dest, "app.apk.zip")
    raw_path = os.path.join(dest, "app.apk")
    if os.path.exists(raw_path):
        os.remove(raw_path)
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
        archive.write(apk, arcname="app.apk")

    manifest = {
        "packageName": BETA_PACKAGE,
        "name": "Stuff Beta",
        "versionCode": version_code,
        "versionName": version_name,
        "tagline": "Beta build with the same mini-app hub",
        "changelog": changelog,
        "releaseDate": str(date.today()),
        "minSdk": 33,
        "targetSdk": 37,
        "archiveFormat": "apk.zip",
        "fileName": "app.apk.zip",
        "fileSize": os.path.getsize(zip_path),
        "sha256": sha256(zip_path),
        "publishedBy": "publish_ota.py",
        "publishedAt": datetime.now(timezone.utc).isoformat(),
    }
    with open(os.path.join(dest, "manifest.json"), "w") as file:
        json.dump(manifest, file, indent=2)

    remember_code(version_code)
    print(f"Published {BETA_PACKAGE} v{version_name} ({version_code})")
    print(f"  {zip_path}")
    print(f"  sha256 {manifest['sha256']}")
    prune_old_beta_versions(keep)


def build_fdroid():
    subprocess.run(
        ["./gradlew", ":core-hub:testDebugUnitTest", ":app:assembleFdroidRelease"],
        cwd=STUFF,
        check=True,
    )
    apk = os.path.join(STUFF, "app/build/outputs/apk/fdroid/release/app-fdroid-release-unsigned.apk")
    if not os.path.exists(apk):
        raise SystemExit(f"APK not found: {apk}")
    print(f"Built unsigned F-Droid APK for {STABLE_PACKAGE}:")
    print(f"  {apk}")

    # The stable build must not carry beta code. Check the dex, not the flags.
    subprocess.run([os.path.join(STUFF, "scripts/check_stable_clean.sh")], cwd=STUFF, check=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--channel", choices=["beta", "fdroid"], default="beta")
    parser.add_argument("--changelog", default="Beta build.")
    parser.add_argument("--keep", type=int, default=2, help="Beta versions to keep on the OTA server")
    parser.add_argument("--smp", action="store_true", help="Publish a stable merge preparation build")
    args = parser.parse_args()

    if args.channel == "fdroid":
        build_fdroid()
    else:
        build_beta(args.changelog, args.keep, smp=args.smp)


if __name__ == "__main__":
    main()
