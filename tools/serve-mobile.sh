#!/bin/bash
# 在局域网里起个服务器，手机浏览器直接打开看效果
set -e
cd "$(dirname "$0")/.."
bash tools/pack-mobile.sh > /dev/null
IP=$(ipconfig getifaddr en0 2>/dev/null || ipconfig getifaddr en1 2>/dev/null || echo 127.0.0.1)
PORT=8848
echo ""
echo "  手机和电脑连同一个 Wi-Fi，浏览器打开："
echo "    http://$IP:$PORT/mobile/harness.html"
echo ""
echo "  Ctrl+C 结束"
echo ""
cd build && exec python3 -m http.server $PORT --bind "$IP"
