#!/usr/bin/env bash
set -euo pipefail

action=${1:-}
device=${2:-}
case "$action" in enable|restore|status) ;; *) echo "Usage: $0 {enable|restore|status} IP:5555" >&2; exit 2;; esac
if [[ ! "$device" =~ ^[a-zA-Z0-9.-]+:[0-9]+$ ]]; then
    echo "Specify the projector address as IP:port." >&2
    exit 2
fi

adb_bin=${ADB_BIN:-adb}
if [[ "$adb_bin" = adb ]] && ! command -v adb >/dev/null; then
    adb_bin="$HOME/Library/Android/sdk/platform-tools/adb"
fi
adb=("$adb_bin" -P "${ADB_SERVER_PORT:-5037}")
"${adb[@]}" connect "$device"
"${adb[@]}" -s "$device" shell "sh -s $action" <<'DEVICE'
set -eu
voice=com.keylab.speech.view.vidaa
vod=com.jamdeo.tv.vod
vida=ru.vida.launcher/.MainActivity

resolve_home() {
    cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME
}

package_state() {
    dumpsys package "$1" | sed -n 's/^ *User 0: .* enabled=\([0-9]*\) .*/\1/p' | head -n 1
}

restore_state() {
    case "$2" in
        0) pm default-state --user 0 "$1" ;;
        1) pm enable --user 0 "$1" ;;
        3) pm disable-user --user 0 "$1" ;;
    esac
}

if [ "$1" = status ]; then
    resolve_home
    exit
fi

# Check both known HOME components before modifying packages on this device.
for package in "$voice" "$vod" ru.vida.launcher; do
    pm path "$package" | grep -q '^package:' || {
        echo "Required package missing: $package" >&2
        exit 1
    }
done

if [ "$1" = restore ]; then
    pm default-state --user 0 "$vod"
    pm default-state --user 0 "$voice"
    cmd package set-home-activity --user 0 "$vod/com.ju.main.launcher.LauncherActivity"
    resolve_home
    exit
fi

voice_state=$(package_state "$voice")
vod_state=$(package_state "$vod")
for state in "$voice_state" "$vod_state"; do
    case "$state" in 0|1|3) ;; *) echo "Unsupported package state: $state" >&2; exit 1;; esac
done

previous_home=$(cmd role get-role-holders --user 0 android.app.role.HOME)
rollback() {
    result=$?
    set +e
    restore_state "$vod" "$vod_state"
    restore_state "$voice" "$voice_state"
    if [ -n "$previous_home" ]; then
        cmd role add-role-holder --user 0 android.app.role.HOME "$previous_home"
    else
        cmd role remove-role-holder --user 0 android.app.role.HOME ru.vida.launcher
    fi
    exit "$result"
}
trap rollback EXIT
pm disable-user --user 0 "$voice"
pm disable-user --user 0 "$vod"
cmd package set-home-activity --user 0 "$vida"
home=$(resolve_home)
printf '%s\n' "$home"
case "$home" in
    *"$vida") trap - EXIT ;;
    *) echo "Android did not select Vida Launcher. Restoring package states." >&2; exit 1 ;;
esac
DEVICE
