#!/bin/bash
# md 파일을 게시판에 올림.  사용: ./post.sh 파일.md "제목" [수정할 글 번호]
[ -f "$1" ] && [ -n "$2" ] || { echo '사용: ./post.sh 파일.md "제목" [글번호]'; exit 1; }
U=https://ywbestpark.duckdns.org/api
J=$(mktemp); D=$(mktemp); trap 'rm -f $J $D' EXIT
xsrf(){ awk '$6=="XSRF-TOKEN"{print $7}' $J; }
send(){ curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' "$@"; }
read -rsp '웹 admin 비밀번호: ' P; echo
curl -s -c $J -b $J $U/auth/csrf
code=$(printf '%s' "$P" | jq -Rs '{userId:"admin",password:.}' | send -o /dev/null -w '%{http_code}' -d @- $U/auth/login)
unset P
[ "$code" = 204 ] || { echo "로그인 실패: $code"; exit 1; }
jq -n --arg t "$2" --rawfile c "$1" '{title:$t, content:$c}' > $D
if [ -n "$3" ]; then send -X PUT -w ' %{http_code}\n' -d @$D $U/posts/$3
else send -w ' %{http_code}\n' -d @$D $U/posts; fi
send -o /dev/null -X POST $U/auth/logout
