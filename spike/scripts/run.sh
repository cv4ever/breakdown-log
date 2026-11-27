#!/usr/bin/env bash
# Runs the spike once on the USB phone and samples memory from the PC.
# Usage: scripts/run.sh <cpu|gpu> <constrained true|false> <output name>
# Writes <output dir>/<name>.json (the app's results) and <name>.meminfo.txt.
set -u
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
OUT=${SPIKE_OUT:-D:/tmp/ceramica-spike/runs}
F=/sdcard/Android/data/ao.ceramica.spike/files
avail() { "$ADB" shell cat /proc/meminfo | awk '/MemAvailable/ {print $2}'; }

"$ADB" shell rm -f "$F/results-$1.json"
"$ADB" shell am force-stop ao.ceramica.spike
sleep 3
base=$(avail); min_avail=$base; max_pss=0; max_gfx=0
"$ADB" shell am start -n ao.ceramica.spike/.MainActivity --es backend "$1" --ez constrained "$2" >/dev/null
for _ in $(seq 1 600); do
	m=$("$ADB" shell dumpsys meminfo ao.ceramica.spike 2>/dev/null)
	pss=$(echo "$m" | awk '/TOTAL PSS:/ {print $3; exit}')
	gfx=$(echo "$m" | awk '/Graphics:/ {print $2; exit}')
	a=$(avail)
	[ -n "$pss" ] && [ "$pss" -gt "$max_pss" ] && max_pss=$pss
	[ -n "$gfx" ] && [ "$gfx" -gt "$max_gfx" ] && max_gfx=$gfx
	[ -n "$a" ] && [ "$a" -lt "$min_avail" ] && min_avail=$a
	"$ADB" shell ls "$F/results-$1.json" >/dev/null 2>&1 && break
	sleep 1
done
"$ADB" pull "$F/results-$1.json" "$OUT/$3.json" >/dev/null
echo "peak PSS $((max_pss / 1024)) MB, peak Graphics $((max_gfx / 1024)) MB, MemAvailable drop $(((base - min_avail) / 1024)) MB from $((base / 1024)) MB" | tee "$OUT/$3.meminfo.txt"
