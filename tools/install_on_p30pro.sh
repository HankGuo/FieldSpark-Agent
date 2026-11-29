#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK_PATH="$ROOT_DIR/dist/FieldSpark-P30Pro-debug.apk"
PKG="com.tianchi.minicpmv"

if [[ ! -f "$APK_PATH" ]]; then
  echo "ERROR: APK not found at $APK_PATH"
  echo "Build it first via: cd $ROOT_DIR/MiniCPM-V-demo-Android && ./gradlew assembleDebug"
  exit 1
fi

echo "==> Checking connected Android / HarmonyOS 4 devices..."
adb devices -l

DEVICE_COUNT=$(adb devices | awk 'NR>1 && $2=="device" {c++} END {print c+0}')
if [[ "$DEVICE_COUNT" -eq 0 ]]; then
  echo ""
  echo "未检测到通过 USB 连接的华为 P30 Pro。"
  echo "请按以下步骤操作："
  echo "  1. 在华为 P30 Pro 打开「设置 -> 关于手机 -> 连续点击版本号 7 次」开启开发者模式"
  echo "  2. 打开「设置 -> 系统和更新 -> 开发人员选项 -> USB 调试」并允许当前电脑调试"
  echo "  3. 用 USB 线连接电脑后重新运行本脚本，或直接将下方 APK 发送到手机点击安装："
  echo "     $APK_PATH"
  exit 1
fi

echo "==> Installing $APK_PATH ..."
adb install -r -d "$APK_PATH"
echo "==> Launching FieldAgentActivity ..."
adb shell am start -n "$PKG/com.example.minicpm_v_demo.FieldAgentActivity"
echo ""
echo "安装并启动完成！下一步："
echo "  1. 在 Wi-Fi 环境下点击右上角「模型管理」，选择「MiniCPM-V-4.7-1B (Q4_K_M)」点击下载并加载；"
echo "     (如需铭牌精确识别，可同时下载「MiniCPM-OCR 1.0」)"
echo "  2. 下载完成后开启华为 P30 Pro「飞行模式」彻底断网，即可前往成都兴隆湖实拍测试！"
