#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK_PATH="$ROOT_DIR/dist/FieldSpark-Android-arm64-debug.apk"
PKG="com.tianchi.minicpmv"

if [[ ! -f "$APK_PATH" ]]; then
  echo "ERROR: APK not found under $ROOT_DIR/dist/"
  echo "Build it first via: cd $ROOT_DIR/MiniCPM-V-demo-Android && ./gradlew assembleDebug"
  exit 1
fi

echo "==> Checking connected arm64-v8a Android devices..."
adb devices -l

DEVICE_COUNT=$(adb devices | awk 'NR>1 && $2=="device" {c++} END {print c+0}')
if [[ "$DEVICE_COUNT" -eq 0 ]]; then
  echo ""
  echo "未检测到通过 USB 连接的安卓设备（如 Nokia X6 等闲置 arm64 手机）。"
  echo "请按以下步骤操作："
  echo "  1. 在手机「设置 -> 关于手机 -> 连续点击版本号 7 次」开启开发者模式"
  echo "  2. 打开「开发者选项 -> USB 调试」并授权当前电脑"
  echo "  3. 用 USB 线连接电脑后重新运行本脚本，或直接将下方 APK 发送到手机安装："
  echo "     $APK_PATH"
  exit 1
fi

MODEL=$(adb shell getprop ro.product.model | tr -d '\r')
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
ABI=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')
echo "==> Target device: $MODEL (API $SDK, ABI $ABI)"

echo "==> Installing $APK_PATH (若华为鸿蒙系统弹出外部来源校验，请在手机屏幕点击「继续安装」) ..."
adb install -r -d "$APK_PATH" || {
  echo "WARN: adb install 需手机端授权，已将安装包推送至 /sdcard/Download/FieldSpark-Android-arm64-debug.apk，可在手机文件管理直接点击安装。"
  adb push "$APK_PATH" /sdcard/Download/FieldSpark-Android-arm64-debug.apk
}
echo "==> Launching FieldAgentActivity ..."
adb shell am start -n "$PKG/com.example.minicpm_v_demo.FieldAgentActivity"
echo ""
echo "安装并启动完成！下一步："
echo "  1. 在 Wi-Fi 环境下点击右上角「模型管理」："
echo "     - 存储空间紧张或老旧机型（如 Nokia X6）：推荐选择「MiniCPM-V-4.7-1B (4x 轻量版)」（~1.46 GB）"
echo "     - 空间充足或中高端旧机：可选择标准版「MiniCPM-V-4.7-1B (Q4_K_M)」（~1.67 GB）及「MiniCPM-OCR 1.0」"
echo "  2. 下载完成后开启手机「飞行模式」彻底断网，即可携带至户外实拍测试！"
