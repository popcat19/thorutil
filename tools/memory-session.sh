#!/system/bin/sh
# Purpose: Temporarily request kernel OOM priority for active Thor workloads.
# shellcheck shell=sh
set -eu
export PATH=/system/bin
[ "$(id -u)" = 0 ] && [ "$(getprop ro.product.model)" = 'AYN Thor' ] || {
	echo 'Run on the Thor via su -c /system/bin/sh < tools/memory-session.sh' >&2
	exit 1
}
case ${1:-watch} in
watch | status) mode=${1:-watch} ;;
*)
	echo 'Expected watch or status' >&2; exit 2
	;;
esac

# Use a root-owned directory and one writer so concurrent sessions cannot undo each other.
umask 077
state=/data/local/thorutil-memory
mkdir -p "$state"
[ ! -L "$state" ] && [ "$(stat -c '%u:%a' "$state")" = 0:700 ] || exit 1
if [ "$mode" = watch ]; then
	# Android mksh closes descriptor 9 on exec. Pass the same file description on stdin.
	exec 9<>"$state/lock"
	flock -n 0 <&9 || {
		echo 'Cannot acquire the memory session lock' >&2; exit 1
	}
fi
score=-100
packages=$(pm list packages -U --user 0)
targets=''
for pkg in com.termux com.droiddeck.launcher com.HoYoverse.hkrpgoversea com.gryphline.endfield.gp; do
	owner=$(printf '%s\n' "$packages" | awk -v key="package:$pkg" '$1==key {sub(/^uid:/,"",$2);print $2}')
	case $owner in '' | *[!0-9]*) continue ;; esac
	[ "$owner" -ge 10000 ] && [ "$owner" -lt 100000 ] || continue
	targets="$targets $pkg=$owner"
done

# Pin the proc directory and check start time before restoring a recycled PID.
process() (
	cd "/proc/$1" 2>/dev/null || exit 0
	[ "$(awk '/^Uid:/ {print $2}' status)" = "$2" ] || exit 0
	started=$(awk '{sub(/^.*\) /,""); print $20}' stat)
	case $started in '' | *[!0-9]*) exit 0 ;; esac
	IFS= read -r current <oom_score_adj || exit 0
	case $3 in
	status) printf '%s pid=%s score=%s\n' "$4" "$1" "$current" ;;
	watch)
		[ "$current" -gt "$score" ] && [ "$current" -lt 900 ] || exit 0
		printf '%s %s %s %s\n' "$1" "$2" "$started" "$current" >"$state/$1.saved"
		# Android printf splits this procfs write. mksh echo writes the integer at once.
		echo "$score" >oom_score_adj || exit 1
		printf '%s pid=%s score=%s → %s\n' "$4" "$1" "$current" "$score"
		;;
	restore)
		if [ "$started" = "$4" ] && [ "$current" = "$score" ]; then
			echo "$5" >oom_score_adj || exit 1
			printf 'Restored pid=%s score=%s\n' "$1" "$5"
		fi
		;;
	esac
)
restore() {
	for entry in "$state"/*.saved; do
		[ -f "$entry" ] || continue
		read -r pid owner started previous <"$entry" || continue
		process "$pid" "$owner" restore "$started" "$previous" && rm -f "$entry"
	done
}
if [ "$mode" = watch ]; then
	restore
	trap restore EXIT
	trap 'exit 0' HUP INT TERM
	echo 'Thor memory session active. Ctrl+C to restore.'
fi
while :; do
	for target in $targets; do
		pkg=${target%=*}
		for pid in $(pidof "$pkg" || true); do
			process "$pid" "${target#*=}" "$mode" "$pkg" || echo "Cannot update $pkg pid=$pid" >&2
		done
	done
	[ "$mode" = watch ] || break
	sleep 5
done
