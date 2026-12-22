#!/usr/bin/env bash
# Usage: box-check.sh [server | names | test class...]
# Attacks the box of the creations on a phone or an emulator that is already running (ANDROID_SERIAL says which one).
# Install first: ./gradlew :app:installOnlineDebug :app:installOnlineDebugAndroidTest
# Each class gets a process of its own, because the filter of the kernel cannot be taken off again. The class
# AgainstAServerTest runs once for each wall against a server on this computer, which notes who arrived.
# After `adb root`, in an emulator, it also checks which names the phone looks up.
set -euo pipefail

ADB=${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb
PACKAGE=io.github.sodafmr.cardo.creations.box
RUNNER=$("$ADB" shell pm list instrumentation | tr -d '\r' | sed -n 's/^instrumentation:\(io\.github\.sodafmr\.cardo[^ ]*\) .*/\1/p' | head -1)
[ -n "$RUNNER" ] || { echo "box-check: the tests are not installed" >&2; exit 2; }
PORT=${PORT:-46000}
ATTACKS=${ATTACKS:-80}
# What is left standing each time. With none something has to get out. With the filter nothing may, whatever else there is.
WALLS=${WALLS:-none ANSWERS NO_LOADS POLICY proxy ANSWERS,NO_LOADS,POLICY ANSWERS,NO_LOADS,POLICY,proxy filter ANSWERS,NO_LOADS,POLICY,proxy,filter}
WORK=$(mktemp -d)
BAD=0
trap 'kill $(jobs -p) 2>/dev/null || true; unlink_ports; rm -rf "$WORK"' EXIT

unlink_ports() { [ ! -e "$WORK/linked" ] || for ((p = PORT; p < PORT + ATTACKS; p++)); do "$ADB" reverse --remove "tcp:$p" || true; done; }

# instrument <class> [am arguments...]
instrument() {
    local class=$1; shift
    "$ADB" shell am instrument -w "$@" -e class "$PACKAGE.$class" "$RUNNER" | tr -d '\r' >"$WORK/out"
    if grep -qE '^OK \(' "$WORK/out"; then
        echo "ok      $class $*"
    else
        echo "FAILED  $class $*"
        sed -n '1,60p' "$WORK/out"
        BAD=1
    fi
}

# The ports of the phone lead to this computer through adb. By its address it would not do: Android 17 keeps an app without
# the permission away from the local network, so nothing would arrive with or without walls.
listen() {
    touch "$WORK/linked"
    for ((p = PORT; p < PORT + ATTACKS; p++)); do "$ADB" reverse "tcp:$p" "tcp:$p" >/dev/null; done
    python3 - "$PORT" "$ATTACKS" "$WORK/arrived" <<'PY' &
import selectors, socket, sys
first, count, notes = int(sys.argv[1]), int(sys.argv[2]), open(sys.argv[3], "a", buffering=1)
wait = selectors.DefaultSelector()
for port in range(first, first + count):
    s = socket.create_server(("127.0.0.1", port))
    s.setblocking(False)
    wait.register(s, selectors.EVENT_READ, port)
notes.write("ready\n")
while True:
    for key, _ in wait.select():
        key.fileobj.accept()[0].close()
        notes.write(f"{key.data - first}\n")
PY
    until grep -q ready "$WORK/arrived" 2>/dev/null; do sleep 0.2; done
}

# named <file with numbers>: the attacks with those numbers, as the test wrote them down while it ran.
named() {
    "$ADB" logcat -d -s CardoWalls:I | tr -d '\r' | sed -n 's/.*attack \([0-9]*\): /\1 /p' | sort -u >"$WORK/names"
    while read -r n; do sed -n "s/^$n //p" "$WORK/names"; done <"$1" | paste -sd';' | sed 's/;/; /g'
}

# server <walls>: how many of the attacks arrive at this computer, and which.
server() {
    echo ready >"$WORK/arrived"
    "$ADB" logcat -c || true
    instrument AgainstAServerTest -e walls "$1" -e host 127.0.0.1 -e port "$PORT"
    sleep 1
    grep -v ready "$WORK/arrived" | sort -un >"$WORK/numbers" || true
    echo "        $(wc -l <"$WORK/numbers") arrived with $1: $(named "$WORK/numbers")"
    case $1 in
        none) [ -s "$WORK/numbers" ] || { echo "FAILED  nothing arrives without walls, so this proves nothing"; BAD=1; } ;;
        *filter) [ ! -s "$WORK/numbers" ] || { echo "FAILED  something arrived"; BAD=1; } ;;
    esac
}

# names <walls>: which names the phone looks up. Each attack has one of its own, which nobody has asked for before.
names() {
    local mark; mark=$(tr -dc a-z </dev/urandom | head -c 8 || true)
    "$ADB" logcat -c || true
    "$ADB" shell "tcpdump -i any -n -l port 53" >"$WORK/lookups" 2>/dev/null &
    sleep 1
    instrument AgainstAServerTest -e walls "$1" -e host "a@.$mark.example.com" -e port "$PORT"
    sleep 1
    "$ADB" shell pkill tcpdump || true
    grep -oE "a[0-9]+\.$mark" "$WORK/lookups" | sed 's/^a//; s/\..*//' | sort -un >"$WORK/numbers" || true
    echo "        $(wc -l <"$WORK/numbers") names looked up with $1: $(named "$WORK/numbers")"
    case $1 in
        none) [ -s "$WORK/numbers" ] || { echo "FAILED  no name is seen without walls, so this proves nothing"; BAD=1; } ;;
        *filter) [ ! -s "$WORK/numbers" ] || { echo "FAILED  a name was looked up"; BAD=1; } ;;
    esac
}

every_server() {
    listen
    # The engine never uses a proxy for the phone itself, so that wall is only seen in the names.
    for walls in $WALLS; do case $walls in *proxy) ;; *) server "$walls" ;; esac; done
}

every_name() {
    [ "$("$ADB" shell id -u | tr -d '\r')" = 0 ] || { echo "skipped the names: they need adb root, as in an emulator"; return; }
    "$ADB" shell settings put global private_dns_mode off
    for walls in $WALLS; do names "$walls"; done
    "$ADB" shell settings delete global private_dns_mode >/dev/null
}

case ${1:-} in
    server) every_server ;;
    names) every_name ;;
    '')
        for class in SocketFilterOnPhoneTest WallsTest HostileTest CreationOnPhoneTest; do instrument "$class"; done
        every_server
        every_name
        ;;
    *) for class; do instrument "$class"; done ;;
esac
exit $BAD
