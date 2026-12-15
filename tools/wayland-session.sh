#!/usr/bin/env bash
# Purpose: Start an authenticated Termux:X11 display for the Thor Wayland session
set -Eeuo pipefail
umask 077
case ${1:-} in
'' | --check) ;;
*)
	echo 'Usage: thor-wayland [--check]' >&2; exit 2
	;;
esac
[[ $# -le 1 ]] || exit 2
for cmd in termux-x11 xauth mcookie nix-chroot; do
	command -v "$cmd" >/dev/null || {
		echo "Missing $cmd" >&2; exit 1
	}
done
exec 9>"$TMPDIR/thor-wayland.lock"
flock -n 9 || {
	echo 'Thor Wayland already running' >&2; exit 1
}
active() { grep -q ' /.*/\.X11-unix/X19$' /proc/net/unix; }
if active; then
	echo 'Display :19 is busy' >&2
	exit 1
fi
work=$(mktemp -d "$TMPDIR/thor-wayland.XXXXXXXX")
cleanup() {
	if [[ -n ${server:-} ]]; then
		kill "$server" 2>/dev/null || :
	fi
	rm -rf -- "$work"
}
trap cleanup EXIT
trap 'exit 130' INT TERM HUP
touch "$work/auth"
printf 'add :19 . %s\n' "$(mcookie)" | xauth -q -f "$work/auth"
termux-x11 :19 -auth "$work/auth" -nolisten tcp -extension MIT-SHM 9>&- &
server=$!
for ((i = 0; i < 60; ++i)); do
	kill -0 "$server"
	if [[ -S $TMPDIR/.X11-unix/X19 ]] && active; then break; fi
	sleep .1
done
active || {
	echo 'Termux:X11 failed to open :19' >&2; exit 1
}
if [[ ${1:-} == --check ]]; then
	timeout -k 2 15 nix-chroot --x11 thor-weston "$server" --check <"$work/auth" 9>&- &
else
	timeout -k 1 5 am start -n com.termux.x11/.MainActivity 9>&-
	nix-chroot --x11 thor-weston "$server" <"$work/auth" 9>&- &
fi
wait "$!"
