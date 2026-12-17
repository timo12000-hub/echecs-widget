#!/bin/bash
# Installe l'appli, laisse l'appli afficher son propre widget, puis joue des coups en touchant les cases.
set -x
OUT=ci/out; mkdir -p $OUT
PKG=fr.echecs.widget
adb shell settings put global hide_error_dialogs 1
adb shell settings put global anr_show_background 0
adb install -r ci/app.apk
adb shell appwidget grantbind --package $PKG --user 0
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity
sleep 10
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity
timeout 1100 python3 ci/drive.py > $OUT/drive.txt 2>&1 || echo "drive.py a échoué" >> $OUT/drive.txt
adb logcat -d -s EchecsTest:* AndroidRuntime:E > $OUT/logcat.txt
adb logcat -d > $OUT/logcat_complet.txt
exit 0
