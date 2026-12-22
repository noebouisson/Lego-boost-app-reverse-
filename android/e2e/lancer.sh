#!/bin/sh
# Lancé dans l'émulateur par GitHub Actions : « lancer.sh complet » ou « lancer.sh court ».
set -e
mkdir -p captures
adb install -r Blockwork.apk
# Sans la bulle « plein écran » du système, qui cache l'app au premier lancement.
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global window_animation_scale 0
adb shell settings put system screen_off_timeout 1800000
adb shell settings put system accelerometer_rotation 0
forme() {
    adb shell wm size "$1"
    adb shell wm density "$2"
    sleep 3
}
status=0
forme 1080x2340 420
python3 android/e2e/essai.py telephone "$1" || status=1
if [ "$1" = complet ]; then
    forme 1600x2560 320
    python3 android/e2e/essai.py tablette complet || status=1
fi
adb logcat -d -s AndroidRuntime:E > captures/plantages.txt
exit $status
