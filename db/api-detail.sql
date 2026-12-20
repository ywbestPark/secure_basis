-- api-detail.sql (step21): API 설명 테이블, 새 관리 API 3개 등록, 기존 API 설명 채우기
-- 실행: source ~/.secure-app.env && db  →  @db/api-detail.sql   (백엔드 빌드·재시작 전에 먼저 실행)
-- 다시 실행해도 안전: 테이블·API·설명이 이미 있으면 건너뜀(이미 쓴 설명은 덮어쓰지 않음)
SET DEFINE OFF
WHENEVER SQLERROR CONTINUE

-- 1) 설명 테이블. SEC_API 를 바꾸지 않고 별도 테이블로 둠(보안 표 구조 유지, API 삭제 시 함께 삭제)
DECLARE
  n NUMBER;
BEGIN
  SELECT COUNT(*) INTO n FROM user_tables WHERE table_name = 'SEC_API_DESC';
  IF n = 0 THEN
    EXECUTE IMMEDIATE 'CREATE TABLE SEC_API_DESC (
      API_ID      NUMBER NOT NULL,
      DESCRIPTION VARCHAR2(300 CHAR) NOT NULL,
      UPDATED_AT  TIMESTAMP(6) NOT NULL,
      CONSTRAINT PK_SEC_API_DESC PRIMARY KEY (API_ID),
      CONSTRAINT FK_SEC_API_DESC_API FOREIGN KEY (API_ID) REFERENCES SEC_API (API_ID) ON DELETE CASCADE)';
  END IF;
END;
/

-- 2) 새 관리 API 3개 등록(ADMIN 전용, 접근 유형 NONE). 번호는 관리 화면과 같은 방식으로 MAX+1
DECLARE
  PROCEDURE reg(p_method VARCHAR2, p_pattern VARCHAR2) IS
    n NUMBER;
  BEGIN
    SELECT COUNT(*) INTO n FROM SEC_API WHERE HTTP_METHOD = p_method AND URL_PATTERN = p_pattern;
    IF n = 0 THEN
      INSERT INTO SEC_API (API_ID, HTTP_METHOD, URL_PATTERN, ACCESS_TYPE)
      VALUES ((SELECT NVL(MAX(API_ID), 0) + 1 FROM SEC_API WHERE API_ID < 900), p_method, p_pattern, 'NONE');
    END IF;
    INSERT INTO SEC_ROLE_API (ROLE_ID, API_ID)
    SELECT 'ADMIN', a.API_ID FROM SEC_API a
     WHERE a.HTTP_METHOD = p_method AND a.URL_PATTERN = p_pattern
       AND NOT EXISTS (SELECT 1 FROM SEC_ROLE_API r WHERE r.ROLE_ID = 'ADMIN' AND r.API_ID = a.API_ID);
  END;
BEGIN
  reg('GET', '/api/admin/apis/{id}/detail');
  reg('GET', '/api/admin/apis/{id}/sql');
  reg('PUT', '/api/admin/apis/{id}/description');
END;
/

-- 3) 기존 API 설명 채우기(방식+주소가 맞는 것만, 이미 설명이 있으면 건너뜀). 화면에서 언제든 고칠 수 있음
DECLARE
  PROCEDURE seed(p_method VARCHAR2, p_pattern VARCHAR2, p_text VARCHAR2) IS
  BEGIN
    INSERT INTO SEC_API_DESC (API_ID, DESCRIPTION, UPDATED_AT)
    SELECT a.API_ID, p_text, SYS_EXTRACT_UTC(SYSTIMESTAMP) FROM SEC_API a
     WHERE a.HTTP_METHOD = p_method AND a.URL_PATTERN = p_pattern
       AND NOT EXISTS (SELECT 1 FROM SEC_API_DESC d WHERE d.API_ID = a.API_ID);
  END;
BEGIN
  seed('GET', '/api/me', '로그인한 본인의 정보를 조회합니다.');
  seed('GET', '/api/posts', '게시글 목록을 조회합니다. 데이터 범위가 적용되어 회원은 본인 글만, 관리자는 전체 글이 보입니다.');
  seed('GET', '/api/posts/{id}', '게시글 한 건을 조회합니다. 범위 밖의 글(남의 글)은 없는 글처럼 404로 응답합니다.');
  seed('POST', '/api/posts', '새 게시글을 저장합니다. 작성자와 부서 값은 서버가 로그인 정보로 채우고, 저장 전에 비밀값과 개인정보를 마스킹합니다.');
  seed('PUT', '/api/posts/{id}', '게시글을 수정합니다. 데이터 범위 안의 글만 수정할 수 있습니다.');
  seed('DELETE', '/api/posts/{id}', '게시글을 삭제합니다. 데이터 범위 안의 글만 삭제할 수 있습니다.');
  seed('GET', '/api/shared/posts', '관리자가 공개로 지정한 글의 목록을 조회합니다. 로그인한 회원 누구나 볼 수 있습니다.');
  seed('GET', '/api/shared/posts/{id}', '공개 글 한 건을 조회합니다. 공개가 아닌 글은 보이지 않습니다.');
  seed('GET', '/api/admin/posts/{id}/public', '글의 공개 여부를 조회합니다(관리자 전용).');
  seed('PUT', '/api/admin/posts/{id}/public', '글을 공개 또는 비공개로 바꿉니다(관리자 전용).');
  seed('GET', '/api/admin/members', '회원 목록과 가입 승인 대기 건을 조회합니다(관리자 전용).');
  seed('PUT', '/api/admin/members/{id}', '회원의 승인, 역할 변경, 정지를 처리합니다(관리자 전용).');
  seed('DELETE', '/api/admin/members/{id}', '승인 대기 중인 가입 요청을 거절하고 삭제합니다(관리자 전용).');
  seed('POST', '/api/admin/members/{id}/password', '회원의 임시 비밀번호를 발급합니다. 응답에 한 번만 표시됩니다(관리자 전용).');
  seed('GET', '/api/admin/apis', 'API 목록과 점검 상태를 조회합니다(관리자 전용).');
  seed('POST', '/api/admin/apis/{id}/check', '선택한 API의 쿼리가 권한 조건(WHERE)을 지키는지 점검하고 결과를 저장합니다(관리자 전용).');
  seed('GET', '/api/admin/apis/options', 'API 등록·수정 화면에서 고를 쿼리, 코드, 역할 목록을 조회합니다(관리자 전용).');
  seed('GET', '/api/admin/apis/{id}', 'API 수정 화면에 채울 현재 설정(방식, 주소, 쿼리, 역할)을 조회합니다(관리자 전용).');
  seed('POST', '/api/admin/apis', '새 API를 등록하고 바로 점검합니다(관리자 전용).');
  seed('PUT', '/api/admin/apis/{id}', 'API 설정을 수정하고 바로 다시 점검합니다. 실패하면 그 API는 차단됩니다(관리자 전용).');
  seed('GET', '/api/admin/apis/{id}/detail', 'API 한 건의 설명, 특성, 허용 역할, 필수 필드, 등록 쿼리를 조회합니다(관리자 전용).');
  seed('GET', '/api/admin/apis/{id}/sql', '등록된 쿼리 한 건의 SQL을 펼쳐서 보여 줍니다. 해당 API에 등록된 쿼리만 조회됩니다(관리자 전용).');
  seed('PUT', '/api/admin/apis/{id}/description', 'API의 설명(목적)을 저장합니다(관리자 전용).');
  seed('GET', '/api/admin/security/events', '이상 탐지 기록을 조회합니다(관리자 전용).');
  seed('GET', '/api/admin/security/rules', '이상 탐지 규칙과 기준값을 조회합니다(관리자 전용).');
  seed('PUT', '/api/admin/security/rules/{id}', '이상 탐지 규칙의 기준값을 저장합니다(관리자 전용).');
END;
/
COMMIT;

-- 4) 확인: 설명이 아직 없는 API(주소가 달라 건너뛴 것)와 설명 개수
PROMPT == 설명이 없는 API (화면의 [상세]에서 직접 쓰면 됨) ==
SELECT a.API_ID, a.HTTP_METHOD, a.URL_PATTERN FROM SEC_API a
 WHERE a.API_ID < 900 AND NOT EXISTS (SELECT 1 FROM SEC_API_DESC d WHERE d.API_ID = a.API_ID) ORDER BY a.API_ID;
PROMPT == 등록된 설명 수 / 새 관리 API 3개 ==
SELECT COUNT(*) AS DESC_COUNT FROM SEC_API_DESC;
SELECT a.API_ID, a.HTTP_METHOD, a.URL_PATTERN, a.ACCESS_TYPE FROM SEC_API a
 WHERE a.URL_PATTERN IN ('/api/admin/apis/{id}/detail', '/api/admin/apis/{id}/sql', '/api/admin/apis/{id}/description') ORDER BY a.API_ID;
