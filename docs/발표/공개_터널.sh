#!/bin/bash
# 이 Mac의 복사본 DB 서버(8091)를 Cloudflare 임시 터널로 잠깐 공개합니다.
# 쓰는 법: bash docs/발표/공개_터널.sh   → 화면에 https://….trycloudflare.com 주소가 나옴
# 끄기: Ctrl+C 한 번 (터널과 잠자기 막기가 함께 꺼짐). 주소는 켤 때마다 바뀝니다.
# 주의: 관리자 계정이 시험용이라 주소를 아는 사람은 들어올 수 있음 → 발표 직전에 켜고 끝나면 바로 끔.
set -u
PORT="${1:-8091}"

code=$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:$PORT/shop/index.html")
if [ "$code" != "200" ]; then
  echo "localhost:$PORT 쇼핑몰이 응답하지 않습니다(응답 $code). 서버와 DB 컨테이너를 먼저 켜세요."
  exit 1
fi

caffeinate -dimsu &
CAF=$!
trap 'kill $CAF 2>/dev/null; echo; echo "터널을 껐습니다."' EXIT

echo "터널을 켭니다. 아래에 나오는 https://….trycloudflare.com 주소 뒤에 붙여서 여세요:"
echo "  쇼핑몰  /shop/index.html"
echo "  관리자  /admin/login.html"
cloudflared tunnel --no-autoupdate --url "http://localhost:$PORT" 2>&1 | grep --line-buffered -oE 'https://[a-z0-9-]+\.trycloudflare\.com|ERR.*'
