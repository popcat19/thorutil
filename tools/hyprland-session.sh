#!/usr/bin/env bash
# Purpose: Pair the Thor Android display with one nested Adreno Hyprland session
set -Eeuo pipefail
umask 077
check=false
pad=false
for arg in "$@"; do
	case $arg in
	--check) check=true ;;
	--pad) pad=true ;;
	*)
		echo 'Usage: thor-hyprland [--check] [--pad]' >&2; exit 2
		;;
	esac
done
palette=()
if $pad; then
	colors=$HOME/.termux/colors.properties
	for key in background foreground color4 color8; do
		value=$(awk -F= -v key="$key" '$1 == key {print substr($2,2)}' "$colors")
		[[ $value =~ ^[[:xdigit:]]{6}$ ]] || {
			echo "Expected $key in $colors" >&2; exit 1
		}
		palette+=(--es "$key" "$value")
	done
fi
exec 9>"$TMPDIR/thor-hyprland.lock"
flock -n 9 || {
	echo 'Thor Hyprland already running' >&2; exit 1
}
package=dev.popcat19.thorwayland
root() { timeout -k 1 7 su -c "$1" 9>&-; }
cleanup() {
	root "am force-stop $package" || :
}
trap cleanup EXIT
trap 'exit 130' INT TERM HUP
root "am start -W -S --display 0 -n $package/app.trierarch.wayland.ThorDisplay --ez check $check --ez pad $pad ${palette[*]}"
pid=$(root "pidof $package")
[[ $pid =~ ^[0-9]+$ ]]
root 'while :; do
  if [ -S /data/user/0/dev.popcat19.thorwayland/files/runtime/wayland-trierarch ] &&
     [ -S /data/user/0/dev.popcat19.thorwayland/files/runtime/dmabuf-feedback.sock ]; then exit 0; fi
  sleep .1
done'
if $check; then
	timeout -k 4 32 nix-chroot --wayland thor-hypr-session "$$" "$@" 9>&- &
else
	nix-chroot --wayland thor-hypr-session "$$" 9>&- &
fi
wait "$!"
if $check; then
	frames=$(root "logcat -d --pid=$pid -s ThorDisplay:I")
	if ! grep -Eq 'copy=0 varied=[1-9][0-9]{2,}' <<<"$frames"; then
		printf 'Android surface check failed\n%s\n' "$frames" >&2
		exit 1
	fi
	grep 'copy=0 varied=' <<<"$frames" | tail -3
	if $pad; then
		grep 'pad display=' <<<"$frames"
		grep 'IME show, input and hide passed' <<<"$frames" || {
			echo 'Keyboard check failed. Check the Android IME and companion version (0.4 or newer).' >&2
			exit 1
		}
		grep -F 'pad retained and Meta+A sent' <<<"$frames" || {
			echo 'Pad persistence or Meta check failed. Use companion 0.6 or newer.' >&2
			exit 1
		}
	fi
fi
