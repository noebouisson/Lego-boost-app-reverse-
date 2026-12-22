#!/bin/sh
# Lancé dans l'émulateur par GitHub Actions : « lancer.sh <nom> <complet|court> <taille> <densité> ».
set -e
mkdir -p captures
adb install -r Blockwork.apk
# Sans la bulle « plein écran » du système, qui cache l'app au premier lancement.
adb shell settings put secure immersive_mode_confirmations confirmed
# L'émulateur est lent : ses propres apps peuvent se plaindre. Les plantages de l'app sont lus dans le journal.
adb shell settings put global hide_error_dialogs 1
adb shell settings put global window_animation_scale 0
adb shell settings put system screen_off_timeout 1800000
adb shell settings put system accelerometer_rotation 0
adb shell wm size "$3"
adb shell wm density "$4"
sleep 10
python3 android/e2e/essai.py "$1" "$2"
