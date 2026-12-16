#!/bin/bash
# 프론트엔드 빌드: frontend/ (원본) → dist/ (배포용)
# 하는 일: (1) 필수 파일 확인 (2) 문법 점검 (3) CSP 위반 사전 점검 (4) 캐시 갱신용 버전 표시 부여
# 빌드 도구(npm 등)가 없는 무빌드 구조라서, 이 스크립트가 "빌드"의 전부임
set -euo pipefail   # 하나라도 실패하면 즉시 중단 (문제 있는 상태로 dist가 만들어지는 것을 방지)

ROOT=$(cd "$(dirname "$0")/.." && pwd)   # 스크립트가 어디서 실행되든 저장소 최상위를 기준으로 함
SRC=$ROOT/frontend
OUT=$ROOT/dist

# 1) 필수 파일 확인: 하나라도 없으면 배포하면 화면이 깨지므로 여기서 중단
for f in index.html app.js app.css manifest.webmanifest vendor/vue.js vendor/marked.js vendor/purify.js; do
  [ -s "$SRC/$f" ] || { echo "[오류] frontend/$f 파일이 없거나 비어 있습니다."; exit 1; }
done
echo "[1/4] 필수 파일 확인 완료"

# 2) 문법 점검: node가 있을 때만. 오타 하나로 화면 전체가 멈추는 것을 배포 전에 잡음
if command -v node >/dev/null 2>&1; then
  node --check "$SRC/app.js"
  echo "[2/4] app.js 문법 점검 통과"
else
  echo "[2/4] node 가 없어 문법 점검을 건너뜀 (배포 후 화면에서 확인 필요)"
fi

# 3) CSP 사전 점검: Nginx 정책에 style-src, script-src 예외가 없어서
#    인라인 style/script 는 브라우저가 막음 → 배포 후에야 발견하지 않도록 미리 검사
BAD=0
# on[a-z]+=" 는 반드시 공백 뒤에서 시작하는 속성만 검사 (content=" 의 'ontent=' 를 onclick 류로 오인하지 않도록)
if grep -nE 'style="|<style|[[:space:]]on[a-z]+="|<script[^>]*>[^<]' "$SRC/index.html"; then BAD=1; fi
if grep -nE '(^|[ ,{(])style[ ]*:' "$SRC/app.js"; then BAD=1; fi
if [ "$BAD" = 1 ]; then
  echo "[오류] 위 줄은 CSP 에 막히는 인라인 style/script 입니다. app.css 의 클래스로 바꾸세요."
  exit 1
fi
echo "[3/4] CSP 사전 점검 통과"

# 4) dist 생성: 매번 깨끗이 지우고 새로 만듦 (이전 빌드 찌꺼기 방지)
rm -rf "$OUT"; mkdir -p "$OUT"
cp -r "$SRC"/. "$OUT"/
# app.js, app.css 내용으로 짧은 지문(해시)을 만들어 주소 뒤에 붙임
# → 내용이 바뀌면 주소가 바뀌어 휴대폰이 옛 파일을 쓰지 않음 (캐시 문제 방지)
HASH=$(cat "$SRC/app.js" "$SRC/app.css" | sha256sum | cut -c1-10)
sed -i "s#\"/app.js\"#\"/app.js?v=$HASH\"#; s#\"/app.css\"#\"/app.css?v=$HASH\"#" "$OUT/index.html"
# 치환이 실제로 되었는지 확인 (app.js, app.css 두 곳). 줄 수가 아닌 출현 횟수로 세어 한 줄에 몰려 있어도 정확함
[ "$(grep -o "v=$HASH" "$OUT/index.html" | wc -l)" -ge 2 ] || { echo "[오류] index.html 에 버전 표시가 들어가지 않았습니다."; exit 1; }
echo "$HASH" > "$ROOT/.dist-hash"   # 배포 스크립트가 읽을 값. dist 밖에 두어 서버로 복사되지 않게 함 (.gitignore 에도 제외)
echo "[4/4] 빌드 완료: dist/ (버전 $HASH)"
