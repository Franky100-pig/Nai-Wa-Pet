#!/bin/bash
# 把手机模拟器打成一个可以静态托管的小目录（build/mobile）
set -e
cd "$(dirname "$0")/.."
OUT="build/mobile"
rm -rf "$OUT"
mkdir -p "$OUT"
cp -R mobile/. "$OUT"/
cp -R renderer "$OUT"/renderer
# 本地引用是 ../renderer/，打成静态站点后变成同目录
perl -pi -e 's{\.\./renderer/}{renderer/}g' "$OUT/harness.html"
echo "==> 输出 $OUT"
du -sh "$OUT"
