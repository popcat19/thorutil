#!/usr/bin/env bash
# Purpose: Pair the Thor Android display with one nested Adreno Hyprland session
set -Eeuo pipefail
umask 077
if (($# > 1)) || [[ -n ${1:-} && $1 != --check ]]; then
	echo 'Usage: thor-hyprland [--check]' >&2
	exit 2
fi
exec 9>"$TMPDIR/thor-hyprland.lock"
flock -n 9 || {
	echo 'Thor Hyprland already running' >&2; exit 1
}
package=dev.popcat19.thorwayland
check=false
if [[ ${1:-} == --check ]]; then check=true; fi
root() { timeout -k 1 7 su -c "$1" 9>&-; }
cleanup() {
	root "am force-stop $package" || :
}
trap cleanup EXIT
trap 'exit 130' INT TERM HUP
root "am start -W -S -n $package/app.trierarch.wayland.ThorDisplay --ez check $check"
pid=$(root "pidof $package")
[[ $pid =~ ^[0-9]+$ ]]
root 'while :; do
  if [ -S /data/user/0/dev.popcat19.thorwayland/files/runtime/wayland-trierarch ] &&
     [ -S /data/user/0/dev.popcat19.thorwayland/files/runtime/dmabuf-feedback.sock ]; then exit 0; fi
  sleep .1
done'
if $check; then
	timeout -k 3 25 nix-chroot --wayland thor-hypr-session "$$" --check 9>&- &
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
fi
