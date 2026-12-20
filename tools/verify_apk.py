#!/usr/bin/env python3
"""Offline package checks. Requires Android Build Tools 35.0.0 and Python 3.9+."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import zipfile


def require(ok, message):
    if not ok:
        raise SystemExit("检查未通过 · " + message)


def tool(name, *args):
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    local = Path(sdk, "build-tools", "35.0.0") if sdk else None
    exe = shutil.which(name, path=str(local)) if local else None
    exe = exe or shutil.which(name)
    require(exe, f"无法找到 {name}，请设置 ANDROID_HOME 或 PATH")
    return subprocess.run([exe, *map(str, args)], check=True, stdout=subprocess.PIPE,
                          encoding="utf-8", errors="replace").stdout


def main():
    cli = argparse.ArgumentParser(description="校验 MistPulse 1.0.1 安装包、权限、组件和签名")
    cli.add_argument("apk", type=Path)
    cli.add_argument("--debug", action="store_true", help="仅用于检查调试构建")
    args = cli.parse_args()
    apk = args.apk.resolve()
    require(apk.is_file(), "找不到 APK 文件")
    cert = tool("apksigner", "verify", "--print-certs", "--verbose", apk)
    tool("zipalign", "-c", "-P", "16", "4", apk)
    info = tool("aapt2", "dump", "badging", apk)
    permissions = tool("aapt2", "dump", "permissions", apk)
    manifest = tool("aapt2", "dump", "xmltree", apk, "--file", "AndroidManifest.xml")
    resources = tool("aapt2", "dump", "resources", apk)
    require("package: name='com.mistpulse'" in info and "versionName='1.0.1'" in info
            and "versionCode='2'" in info, "应用 ID 或版本不匹配")
    require("targetSdkVersion:'35'" in info and ("minSdkVersion:'31'" in info or "sdkVersion:'31'" in info),
            "Android SDK 版本不匹配")
    require(("application-debuggable" in info) == args.debug, "请检查构建类型")
    require("android.permission.INTERNET" not in manifest, "安装包请求了联网权限")
    require(re.search(r"android:allowBackup\([^)]*\)=false", manifest), "未关闭系统备份")
    used = set(re.findall(r"uses-permission: name='android\.permission\.([^']+)'", permissions))
    required = {"POST_NOTIFICATIONS", "SCHEDULE_EXACT_ALARM", "RECEIVE_BOOT_COMPLETED", "SYSTEM_ALERT_WINDOW"}
    allowed = required | {"FOREGROUND_SERVICE", "ACCESS_NETWORK_STATE", "WAKE_LOCK"}
    require(required <= used, "所需权限缺失 " + str(required - used))
    require(used <= allowed, "存在额外系统权限 " + str(used - allowed))
    for name in ("QuickEditorActivity", "HardLockActivity", "LargeWidgetReceiver", "CompactWidgetReceiver",
                 "FocusAccessibilityService", "DailyBoundaryReceiver"):
        require(name in manifest, f"缺少组件 {name}")
    for name in ("widget_preview_large", "widget_preview_compact", "widget_metric", "widget_countdown"):
        require(name in resources, f"缺少资源 {name}")
    with zipfile.ZipFile(apk) as package:
        require(package.testzip() is None, "压缩内容损坏")
        names = package.namelist()
        require(not any(n.endswith((".keystore", ".key", ".jks", ".db", ".p12")) for n in names),
                "请检查密钥和本地数据库是否被误打包")
        dex = [package.read(n) for n in names if n.endswith(".dex")]
        for cls in (b"widget/action/ToggleTaskAction", b"constraint/BoundaryWorker"):
            require(any(b"Lcom/mistpulse/" + cls + b";" in data for data in dex),
                    f"未保留回调 {cls.decode()}")
    print("检查通过 · MistPulse 1.0.1 · Android 12+")
    print("系统权限", "、".join(sorted(used)))
    print(next((line for line in cert.splitlines() if "certificate SHA-256 digest" in line), "签名校验通过"))
    print("APK SHA-256", hashlib.sha256(apk.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
