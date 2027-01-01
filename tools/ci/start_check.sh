#!/usr/bin/env bash
set -euo pipefail

package=tv.soso.player
# The emulator is shut down as soon as this script returns.
trap 'adb logcat -b all -d > "$RUNNER_TEMP/start.log" || true' EXIT
adb install "${X86_SRC:?}"
# Android explains the full screen once, over the app, and takes the keys.
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -b crash -c
launch=$(adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$package/tv.own.owntv.MainActivity")
echo "$launch"
grep -q '^Status: ok' <<< "$launch"
sleep 20
crash=$(adb logcat -b crash -d)
if grep -Fq -e "$package" -e tv.own.owntv -e VerifyError <<< "$crash"; then
    echo "$crash" >&2
    exit 1
fi
adb shell pidof "$package"
