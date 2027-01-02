-- 의사결정 도구. 다시 실행해도 안전
SET DEFINE OFF
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
DECLARE
  n NUMBER;
  -- API 하나 등록. p_stmt 가 있으면 SCOPED(점검 통과 전까지 차단), 없으면 NONE
  PROCEDURE add_api(p_method VARCHAR2, p_url VARCHAR2, p_stmt VARCHAR2, p_mode VARCHAR2, p_desc VARCHAR2) IS
    v_id NUMBER; c NUMBER;
  BEGIN
    SELECT COUNT(*) INTO c FROM SEC_API WHERE HTTP_METHOD = p_method AND URL_PATTERN = p_url;
    IF c > 0 THEN RETURN; END IF;
    -- 900 이상은 예약 번호로 보고 제외
    SELECT NVL(MAX(API_ID), 0) + 1 INTO v_id FROM SEC_API WHERE API_ID < 900;
    INSERT INTO SEC_API (API_ID, HTTP_METHOD, URL_PATTERN, ACCESS_TYPE, STATUS)
    VALUES (v_id, p_method, p_url, CASE WHEN p_stmt IS NULL THEN 'NONE' ELSE 'SCOPED' END, 'UNCHECKED');
    IF p_stmt IS NOT NULL THEN
      INSERT INTO SEC_API_FIELD (API_ID, FIELD_NAME, SOURCE, COLUMN_NAME) VALUES (v_id, 'ownerId', 'USER_ID', 'OWNER_ID');
      INSERT INTO SEC_API_QUERY (API_ID, STMT_ID, MODE_TYPE) VALUES (v_id, p_stmt, p_mode);
    END IF;
    INSERT INTO SEC_ROLE_API (ROLE_ID, API_ID) SELECT ROLE_ID, v_id FROM SEC_ROLE WHERE ROLE_ID IN ('ADMIN', 'MEMBER');
    INSERT INTO SEC_API_DESC (API_ID, DESCRIPTION, UPDATED_AT) VALUES (v_id, p_desc, SYS_EXTRACT_UTC(SYSTIMESTAMP));
  END;
BEGIN
  SELECT COUNT(*) INTO n FROM USER_TABLES WHERE TABLE_NAME = 'DECISION_NOTE';
  IF n = 0 THEN
    EXECUTE IMMEDIATE q'[CREATE TABLE DECISION_NOTE (
      DECISION_ID NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
      OWNER_ID    VARCHAR2(50) NOT NULL,
      TITLE       VARCHAR2(200 CHAR) NOT NULL,
      BODY        CLOB NOT NULL CHECK (BODY IS JSON),
      PUBLIC_YN   CHAR(1) DEFAULT 'N' NOT NULL CHECK (PUBLIC_YN IN ('Y','N')),
      DEL_YN      CHAR(1) DEFAULT 'N' NOT NULL,
      CREATED_AT  TIMESTAMP DEFAULT SYS_EXTRACT_UTC(SYSTIMESTAMP) NOT NULL,
      UPDATED_AT  TIMESTAMP)]';
    EXECUTE IMMEDIATE 'CREATE INDEX IX_DECISION_OWNER ON DECISION_NOTE (OWNER_ID, DECISION_ID)';
  END IF;
  add_api('GET',    '/api/decisions',             'decision.list',   'READ',  '의사결정 목록');
  add_api('GET',    '/api/decisions/{id}',        'decision.one',    'READ',  '의사결정 상세');
  add_api('POST',   '/api/decisions',             'decision.insert', 'WRITE', '의사결정 저장');
  add_api('PUT',    '/api/decisions/{id}',        'decision.update', 'WRITE', '의사결정 수정');
  add_api('DELETE', '/api/decisions/{id}',        'decision.delete', 'WRITE', '의사결정 삭제');
  add_api('GET',    '/api/shared/decisions',      NULL, NULL, '공개 의사결정 목록');
  add_api('GET',    '/api/shared/decisions/{id}', NULL, NULL, '공개 의사결정 상세');
  COMMIT;
END;
/
