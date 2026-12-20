-- audit-view.sql (step22): 접속 기록 조회 API 등록(ADMIN 전용, 접근 유형 NONE) + 설명
-- 실행: source ~/.secure-app.env && db  →  @db/audit-view.sql   (백엔드 빌드·재시작 전에 먼저 실행)
-- 다시 실행해도 안전: 이미 있으면 건너뜀(이미 쓴 설명은 덮어쓰지 않음)
SET DEFINE OFF
WHENEVER SQLERROR CONTINUE

DECLARE
  n NUMBER;
BEGIN
  SELECT COUNT(*) INTO n FROM SEC_API WHERE HTTP_METHOD = 'GET' AND URL_PATTERN = '/api/admin/audit';
  IF n = 0 THEN
    INSERT INTO SEC_API (API_ID, HTTP_METHOD, URL_PATTERN, ACCESS_TYPE)
    VALUES ((SELECT NVL(MAX(API_ID), 0) + 1 FROM SEC_API WHERE API_ID < 900), 'GET', '/api/admin/audit', 'NONE');
  END IF;
  INSERT INTO SEC_ROLE_API (ROLE_ID, API_ID)
  SELECT 'ADMIN', a.API_ID FROM SEC_API a
   WHERE a.HTTP_METHOD = 'GET' AND a.URL_PATTERN = '/api/admin/audit'
     AND NOT EXISTS (SELECT 1 FROM SEC_ROLE_API r WHERE r.ROLE_ID = 'ADMIN' AND r.API_ID = a.API_ID);
  INSERT INTO SEC_API_DESC (API_ID, DESCRIPTION, UPDATED_AT)
  SELECT a.API_ID, '접속 기록(모든 API 호출 이력)을 기간, 오류 여부, 아이디, 주소로 걸러 최신순으로 조회합니다. 조회 자체도 접속 기록에 남습니다(관리자 전용).',
         SYS_EXTRACT_UTC(SYSTIMESTAMP)
    FROM SEC_API a
   WHERE a.HTTP_METHOD = 'GET' AND a.URL_PATTERN = '/api/admin/audit'
     AND NOT EXISTS (SELECT 1 FROM SEC_API_DESC d WHERE d.API_ID = a.API_ID);
END;
/
COMMIT;

PROMPT == 등록 확인 (ADMIN 역할이 보여야 함) ==
SELECT a.API_ID, a.HTTP_METHOD, a.URL_PATTERN, a.ACCESS_TYPE, r.ROLE_ID
  FROM SEC_API a LEFT JOIN SEC_ROLE_API r ON r.API_ID = a.API_ID
 WHERE a.URL_PATTERN = '/api/admin/audit';
