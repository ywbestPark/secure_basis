#!/bin/bash
# 프론트엔드 배포: 빌드 → 백업 → 교체 → 확인 → 기록
# 사용법: cd /home/opc/git/secure_basis && bash scripts/deploy-frontend.sh
set -euo pipefail   # 중간에 실패하면 멈춤 (반쯤 배포된 상태를 남기지 않기 위함)

ROOT=$(cd "$(dirname "$0")/.." && pwd)
DST=/var/www/app                          # Nginx 가 서비스하는 폴더
BAK=/home/opc/backup/app-$(date +%Y%m%d-%H%M%S)
HOST=ywbestpark.duckdns.org

# 1) 빌드: 점검에 실패하면 여기서 중단되어 서버는 건드리지 않음
bash "$ROOT/scripts/build-frontend.sh"
HASH=$(cat "$ROOT/.dist-hash")

# 2) 추적 안 된 변경 경고: GitHub 에 없는 화면이 서버에 올라가면 나중에 복구할 수 없음
#    (막지는 않고 알려만 줌 — 커밋은 배포 직후에 하면 됨)
if [ -n "$(git -C "$ROOT" status --porcelain frontend scripts)" ]; then
  echo "[주의] 커밋되지 않은 frontend 변경이 있습니다. 배포 후 바로 커밋·푸시하세요."
fi

# 3) 백업: 웹 폴더 안에 두면 주소로 내려받을 수 있으므로 홈 폴더에 보관
mkdir -p "$BAK"
cp -rp "$DST"/. "$BAK"/
echo "[백업] $BAK"

# 4) 교체: 기존 파일 위에 cp 로 덮어써서 SELinux 보안 정보를 유지 (mv 는 Nginx 403 위험)
#    --delete 는 쓰지 않음: 저장소에 없는 파일을 실수로 지우지 않기 위해
sudo cp -r "$ROOT/dist"/. "$DST"/
sudo restorecon -R "$DST" 2>/dev/null || true
# 저장소에는 없는데 서버에만 있는 파일이 있으면 알려줌 (필요하면 frontend/ 에 추가)
diff -rq "$ROOT/dist" "$DST" | grep "^Only in $DST" || true

# 5) 확인: 실제로 서비스되는 index.html 에 새 버전이 들어 있고, 각 파일이 200 으로 나오는지
SERVED=$(curl -s --resolve $HOST:443:127.0.0.1 "https://$HOST/")
echo "$SERVED" | grep -q "v=$HASH" || { echo "[실패] 서버의 index.html 에 새 버전($HASH)이 없습니다."; exit 1; }
for p in "/i18n.js?v=$HASH" "/app.js?v=$HASH" "/app.css?v=$HASH" /vendor/vue.js /manifest.webmanifest; do
  CODE=$(curl -s -o /dev/null -w '%{http_code}' --resolve $HOST:443:127.0.0.1 "https://$HOST$p")
  echo "  $p → $CODE"
  [ "$CODE" = 200 ] || { echo "[실패] $p 응답이 200 이 아닙니다."; exit 1; }
done

# 6) 기록: 언제, 어느 커밋 기준으로, 어떤 버전을 배포했는지 (문제가 생겼을 때 추적용)
echo "$(date '+%F %T') commit=$(git -C "$ROOT" rev-parse --short HEAD) version=$HASH backup=$BAK" >> /home/opc/deploy.log
echo "[완료] 배포 버전 $HASH"
echo "되돌리려면: sudo cp -r $BAK/. $DST/ && sudo restorecon -R $DST"
