#!/usr/bin/env bash
# Purpose: Build a locally signed ARM64 display using pinned Trierarch release libraries
set -Eeuo pipefail
umask 077
cd "$(dirname "$0")"
export ANDROID_HOME=${ANDROID_HOME:-$HOME/android-sdk}
jar=$ANDROID_HOME/platforms/android-35/android.jar
keys=$HOME/.local/share/thor-wayland
mkdir -p "$keys" build
work=$(mktemp -d "$PWD/build/host.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
apk=${1:-$work/trierarch.apk}
if [[ $# == 0 ]]; then
	curl --proto '=https' --proto-redir '=https' -fsSL --max-time 60 -o "$apk" \
		https://github.com/Beauty114514/trierarch-app/releases/download/v0.6.1/Trierarch-0.6.1.apk
fi
[[ $(sha256sum "$apk" | cut -d' ' -f1) == d9a244b7f74c3eece8e03b54762fe6616337f10daf344c3fef8adf045e6cd6a1 ]] || exit 1
lib=lib/arm64-v8a
mkdir -p "$work/$lib" "$work/classes"
for name in ffi wayland-server trierarch-wayland-host adrenotools main_hook hook_impl file_redirect_hook gsl_alloc_hook; do
	unzip -p "$apk" "$lib/lib$name.so" >"$work/$lib/lib$name.so"
done
unzip -p "$apk" assets/turnip/mainline-v32/libvulkan_freedreno.so >"$work/$lib/libvulkan_freedreno.so"
../gradlew -p .. --max-workers=2 :app:compileWaylandTrackpad
pad=../app/build/wayland_trackpad
javac -Xlint:all,-options -Werror -source 11 -target 11 -classpath "$jar:$pad/trackpad.jar:$pad/stdlib.jar" -d "$work/classes" ThorDisplay.java PadEditor.java WaylandKeys.java
javac -Xlint:all,-options -Werror -source 11 -target 11 -classpath "$jar:$work/classes" -d "$work/test" test/WaylandKeysTest.java
java -classpath "$work/test:$work/classes" app.trierarch.wayland.WaylandKeysTest
d8 --min-api 33 --lib "$jar" --output "$work" "$work"/classes/app/trierarch/wayland/*.class "$pad/trackpad.jar" "$pad/stdlib.jar"
aapt package -f -M AndroidManifest.xml -I "$jar" -F "$work/base.apk"
(cd "$work" && zip -q base.apk classes.dex "$lib"/*.so)
zipalign -f 4 "$work/base.apk" "$work/aligned.apk"
if [[ ! -f $keys/host.p12 ]]; then
	python3 -c 'import secrets; print(secrets.token_hex(32))' >"$keys/pass"
	keytool -genkeypair -noprompt -keystore "$keys/host.p12" -storetype PKCS12 -alias thor \
		-storepass:file "$keys/pass" -keyalg RSA -keysize 3072 -validity 7300 -dname 'CN=Thor Wayland local'
fi
apksigner sign --ks "$keys/host.p12" --ks-pass "file:$keys/pass" --out build/thor-wayland.apk "$work/aligned.apk"
apksigner verify --print-certs build/thor-wayland.apk
