#!/bin/bash
# API 목록과 상태 점검.  사용: ./api-check.sh list | all | <API번호>
U=https://ywbestpark.duckdns.org/api
J=$(mktemp); trap 'rm -f $J' EXIT
xsrf(){ awk '$6=="XSRF-TOKEN"{print $7}' $J; }
send(){ curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' "$@"; }
read -rsp '웹 admin 비밀번호: ' P; echo
curl -s -c $J -b $J $U/auth/csrf
code=$(printf '%s' "$P" | jq -Rs '{userId:"admin",password:.}' | send -o /dev/null -w '%{http_code}' -d @- $U/auth/login)
unset P
[ "$code" = 204 ] || { echo "로그인 실패: $code"; exit 1; }
case "${1:-list}" in
  list) ;;
  all) for id in $(send $U/admin/apis | jq -r '.[] | select(.accessType=="SCOPED") | .id'); do
         echo "API $id: $(send -X POST $U/admin/apis/$id/check | jq -c .)"; done ;;
  *) send -X POST $U/admin/apis/$1/check | jq . ;;
esac
send $U/admin/apis | jq -r '.[] | "\(.id)\t\(.method)\t\(.pattern)\t\(.accessType)\t\(.status)\t\(.message // "")"'
send -o /dev/null -X POST $U/auth/logout
