# 1단계: 로그인, JWT, API 인가
1. db/schema.sql의 해시를 바꾼 뒤 Oracle에서 실행 (SQL*Plus 등에서 & 치환은 SET DEFINE OFF)
2. JDK 25, Maven 설치 후 환경변수 DB_URL, DB_USER, DB_PASSWORD, JWT_SECRET 설정
3. mvn clean package && java -jar target/secure-app-0.1.0.jar
4. HTTPS 도메인으로 확인 (Nginx의 /api 프록시 사용)

    U=https://내도메인/api
    curl -c j -b j $U/auth/csrf
    T=$(awk '/XSRF-TOKEN/{print $7}' j)
    curl -c j -b j -H "X-XSRF-TOKEN: $T" -H 'Content-Type: application/json' \
      -d '{"userId":"admin","password":"내비밀번호"}' $U/auth/login -i   # 204
    curl -c j -b j $U/me        # 200
    curl -i $U/me               # 401
    curl -b j -i $U/nothing     # 403 (미등록 API)
    rm j                        # 토큰이 담긴 파일 삭제
