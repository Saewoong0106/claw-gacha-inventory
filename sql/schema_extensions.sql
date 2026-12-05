-- 초기 설치와 8개 테이블에서의 업그레이드가 공유하는 확장 정의.
ALTER TABLE 기계 ADD CONSTRAINT machine_target_rate_ck CHECK (
    (기계종류 = '인형뽑기' AND 목표성공률 IS NOT NULL AND 목표성공률 BETWEEN 0 AND 100)
    OR (기계종류 = '가챠' AND 목표성공률 IS NULL)
);
ALTER TABLE 재고 ADD CONSTRAINT stock_safety_ck
    CHECK (안전재고 >= 0 AND 안전재고 = TRUNC(안전재고));
ALTER TABLE 플레이기록 ADD CONSTRAINT play_revision_ck
    CHECK (정정버전 >= 1 AND 정정버전 = TRUNC(정정버전));

CREATE TABLE 재고조정요청 (
    요청ID     NUMBER PRIMARY KEY,
    기계ID     NUMBER NOT NULL REFERENCES 기계(기계ID),
    요청유형   VARCHAR2(10 CHAR) NOT NULL CHECK (요청유형 IN ('수동조정', '자동보충')),
    상태       VARCHAR2(10 CHAR) DEFAULT '작성중' NOT NULL,
    생성일시   DATE DEFAULT SYSDATE NOT NULL,
    확정일시   DATE,
    CONSTRAINT stock_request_status_ck CHECK (
        (상태 = '작성중' AND 확정일시 IS NULL)
        OR (상태 = '확정' AND 확정일시 IS NOT NULL)
    )
);

-- 동시에 실행된 자동보충 사이에서 중복 초안이 생기지 않게 한다.
CREATE UNIQUE INDEX stock_request_auto_draft_uq ON 재고조정요청 (
    CASE WHEN 상태 = '작성중' AND 요청유형 = '자동보충' THEN 기계ID END
);

CREATE TABLE 재고조정상세 (
    요청ID       NUMBER REFERENCES 재고조정요청(요청ID),
    상품ID       NUMBER REFERENCES 상품(상품ID),
    증감량       NUMBER NOT NULL CHECK (증감량 <> 0 AND 증감량 = TRUNC(증감량)),
    사유         VARCHAR2(200 CHAR) NOT NULL CHECK (TRIM(사유) IS NOT NULL),
    변경전수량   NUMBER,
    변경후수량   NUMBER,
    CONSTRAINT stock_request_line_pk PRIMARY KEY (요청ID, 상품ID),
    CONSTRAINT stock_request_qty_ck CHECK (
        (변경전수량 IS NULL AND 변경후수량 IS NULL)
        OR (변경전수량 IS NOT NULL AND 변경후수량 IS NOT NULL
            AND 변경전수량 >= 0 AND 변경전수량 = TRUNC(변경전수량)
            AND 변경후수량 >= 0 AND 변경후수량 = 변경전수량 + 증감량)
    )
);

CREATE TABLE 정정이력 (
    정정ID         NUMBER PRIMARY KEY,
    기록ID         NUMBER NOT NULL REFERENCES 플레이기록(기록ID),
    버전           NUMBER NOT NULL CHECK (버전 >= 2 AND 버전 = TRUNC(버전)),
    변경전결과상태 VARCHAR2(20) NOT NULL CHECK (변경전결과상태 IN ('성공', '실패')),
    변경후결과상태 VARCHAR2(20) NOT NULL CHECK (변경후결과상태 IN ('성공', '실패')),
    변경전상품ID   NUMBER NOT NULL REFERENCES 상품(상품ID),
    변경후상품ID   NUMBER NOT NULL REFERENCES 상품(상품ID),
    사유           VARCHAR2(200 CHAR) NOT NULL CHECK (TRIM(사유) IS NOT NULL),
    시각           DATE DEFAULT SYSDATE NOT NULL,
    CONSTRAINT play_correction_version_uq UNIQUE (기록ID, 버전),
    CONSTRAINT play_correction_change_ck CHECK (
        변경전결과상태 <> 변경후결과상태 OR 변경전상품ID <> 변경후상품ID
    )
);

CREATE TABLE 재고상태이력 (
    이력ID       NUMBER PRIMARY KEY,
    기계ID       NUMBER NOT NULL,
    상품ID       NUMBER NOT NULL,
    구분         VARCHAR2(10 CHAR) NOT NULL,
    변경전수량   NUMBER NOT NULL,
    변경후수량   NUMBER NOT NULL,
    시각         DATE DEFAULT SYSDATE NOT NULL,
    연결품절ID   NUMBER UNIQUE,
    CONSTRAINT stock_history_stock_fk FOREIGN KEY (기계ID, 상품ID)
        REFERENCES 재고(기계ID, 상품ID),
    CONSTRAINT stock_history_key_uq UNIQUE (이력ID, 기계ID, 상품ID),
    CONSTRAINT stock_history_link_fk FOREIGN KEY (연결품절ID, 기계ID, 상품ID)
        REFERENCES 재고상태이력(이력ID, 기계ID, 상품ID),
    CONSTRAINT stock_history_transition_ck CHECK (
        (구분 = '초기입고' AND 변경전수량 = 0 AND 변경후수량 > 0 AND 연결품절ID IS NULL)
        OR (구분 = '품절' AND 변경전수량 > 0 AND 변경후수량 = 0 AND 연결품절ID IS NULL)
        OR (구분 = '재입고' AND 변경전수량 = 0 AND 변경후수량 > 0
            AND 연결품절ID IS NOT NULL AND 연결품절ID <> 이력ID)
    )
);

CREATE SEQUENCE seq_stock_request_id;
CREATE SEQUENCE seq_play_correction_id;
CREATE SEQUENCE seq_stock_history_id;

CREATE INDEX play_machine_period_ix ON 플레이기록 (기계ID, 플레이일시);
CREATE INDEX play_stock_fk_ix ON 플레이기록 (기계ID, 상품ID);
CREATE INDEX stock_request_machine_ix ON 재고조정요청 (기계ID, 상태);
CREATE INDEX stock_history_lookup_ix ON 재고상태이력 (기계ID, 상품ID, 구분, 시각);
