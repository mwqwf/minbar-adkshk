#!/usr/bin/env bash
# 📱 برهان المحاكي: تثبيتٌ وإقلاعٌ وقراءةُ سجلّ — يُشغَّل داخل عدّاء المحاكي.
# ⛔ لا تُوزَّع أسطرُه في `script:` مباشرةً: عدّاءُ المحاكي ينفّذ كلَّ سطرٍ في
#    صدفةٍ مستقلّة، فتضيع المتغيّرات ويصير الحارس كاذباً (وقع 2026-09-13:
#    `PKG` فارغاً ⇒ `grep "ANR in "` طابق تجمّدَ تطبيقٍ آخر فأسقط التشغيلة).
set -euo pipefail

APK=app/build/outputs/apk/debug/app-debug.apk
adb install -r "$APK"

PKG=$(adb shell pm list packages | tr -d '\r' | grep -oE 'com\.ali\.menbaradkshk[A-Za-z0-9._]*' | head -1)
[ -n "$PKG" ] || { echo '⛔ لم تُثبَّت الحزمة'; exit 1; }
echo "الحزمة: $PKG"

SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
echo "مستوى واجهة أندرويد: $SDK"
if [ "${SDK:-0}" -ge 33 ]; then
  adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
fi
adb logcat -c || true
adb shell am start -n "$PKG/com.ali.menbaradkshk.MainActivity"
# على الواجهات الأقدم يطول التجميع الأوّل (dexopt)، وعمود topResumedActivity غير موجود.
if [ "${SDK:-0}" -le 30 ]; then
  sleep 70
else
  sleep 45
fi

adb logcat -d > logcat.txt || true
adb exec-out screencap -p > screen.png || true
FG=$(adb shell dumpsys activity activities | tr -d '\r' | grep -m1 -E 'topResumedActivity|mResumedActivity' || true)
echo "المقدّمة: $FG"

if grep -q "FATAL EXCEPTION" logcat.txt; then
  echo '⛔ انهيار:'; grep -A25 "FATAL EXCEPTION" logcat.txt | head -30; exit 1
fi
if grep -q "ANR in $PKG" logcat.txt; then
  echo '⛔ تجمّد (ANR) في تطبيقنا:'; grep -A10 "ANR in $PKG" logcat.txt | head -15; exit 1
fi
case "$FG" in
  *"$PKG"*) echo "✅ أقلع وبقي في المقدّمة بلا انهيارٍ ولا تجمّد." ;;
  *) echo "⛔ التطبيق ليس في المقدّمة بعد مهلة الإقلاع"; exit 1 ;;
esac

adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

# إيقاف النشاط الذي أقلعه فحص الإقلاع، كي تبدأ كل فئة اختبار من نشاط جديد
# يراه ComposeTestRule. بلا ذلك يفشل الرجوع أحياناً بـ«لا تراتب تركيب».
# نُشغّل كل الفئات حتى لو فشلت واحدة، ثم نسقط في النهاية — حتى لا يحجب
# فشل الرجوع اختبارات تخطيط النص المشروح أو غيرها.
failed=0
instrument() {
  local class="$1" expected="$2"
  adb shell am force-stop "$PKG" || true
  sleep 1
  report=$(adb shell am instrument -w -r -e class "$class"     "$PKG.test/androidx.test.runner.AndroidJUnitRunner")
  echo "$report"
  if grep -Fq "$expected" <<< "$report"; then
    echo "✅ $class"
  else
    echo "⛔ $class: لم يظهر «$expected»"
    failed=1
  fi
}

instrument com.ali.menbaradkshk.ModeratorEntryTest 'OK (2 tests)'
instrument com.ali.menbaradkshk.ListenerMediaDeviceTest 'OK (1 test)'
instrument com.ali.menbaradkshk.AdminLoginLeaveTest 'OK (1 test)'
instrument com.ali.menbaradkshk.TranscriptShareActionsTest 'OK (3 tests)'
instrument com.ali.menbaradkshk.TabBackNavigationTest 'OK (8 tests)'
instrument com.ali.menbaradkshk.PlayerTranscriptLayoutTest 'OK (5 tests)'
instrument com.ali.menbaradkshk.LessonTitleWrapTest 'OK (5 tests)'

if [ "$failed" -ne 0 ]; then
  echo '⛔ فشلت فئة اختبار واحدة أو أكثر'
  exit 1
fi
