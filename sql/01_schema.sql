-- Oracle / SQL Developer(F5). 빈 프로젝트용 스키마에서 최초 1회 실행한다.
-- 지난 학기 7조 최종보고서 8.1의 DDL을 기준으로 수량의 정수 제약과 기록ID 시퀀스를 추가했다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

CREATE TABLE 공급업체 (
    업체ID       NUMBER PRIMARY KEY,
    업체명       VARCHAR2(50) NOT NULL UNIQUE,
    업체연락처   VARCHAR2(30) NOT NULL,
    주소         VARCHAR2(200) NOT NULL
);

CREATE TABLE 담당자 (
    담당자ID     NUMBER PRIMARY KEY,
    담당자이름   VARCHAR2(20) NOT NULL
);

CREATE TABLE 담당자연락처 (
    담당자ID       NUMBER REFERENCES 담당자(담당자ID) ON DELETE CASCADE,
    담당자연락처   VARCHAR2(20) UNIQUE,
    CONSTRAINT 담당자연락처_PK
        PRIMARY KEY (담당자ID, 담당자연락처)
);

CREATE TABLE 매장 (
    매장ID     NUMBER PRIMARY KEY,
    매장명     VARCHAR2(50) NOT NULL,
    상세주소   VARCHAR2(100) NOT NULL UNIQUE,
    지역명     VARCHAR2(20) NOT NULL,
    오픈시간   VARCHAR2(5) NOT NULL,
    마감시간   VARCHAR2(5) NOT NULL,
    담당자ID   NUMBER NOT NULL REFERENCES 담당자(담당자ID)
);

CREATE TABLE 기계 (
    기계ID       NUMBER PRIMARY KEY,
    이용가격     NUMBER(10) NOT NULL CHECK (이용가격 > 0),
    현재상태     VARCHAR2(20) DEFAULT '운영' NOT NULL
                 CHECK (현재상태 IN ('운영', '점검', '고장')),
    기계이름     VARCHAR2(50) NOT NULL,
    기계종류     VARCHAR2(20) NOT NULL
                 CHECK (기계종류 IN ('인형뽑기', '가챠')),
    매장ID       NUMBER NOT NULL REFERENCES 매장(매장ID),
    CONSTRAINT 매장별기계명_UK
        UNIQUE (매장ID, 기계이름)
);

CREATE TABLE 상품 (
    상품ID     NUMBER PRIMARY KEY,
    상품명     VARCHAR2(50) NOT NULL,
    상품종류   VARCHAR2(50) NOT NULL,
    업체ID     NUMBER NOT NULL REFERENCES 공급업체(업체ID),
    CONSTRAINT 업체별상품명_UK
        UNIQUE (업체ID, 상품명)
);

CREATE TABLE 재고 (
    기계ID           NUMBER REFERENCES 기계(기계ID),
    상품ID           NUMBER REFERENCES 상품(상품ID),
    마지막갱신일시   DATE DEFAULT SYSDATE NOT NULL,
    수량             NUMBER DEFAULT 0 NOT NULL CHECK (수량 >= 0 AND 수량 = TRUNC(수량)),
    CONSTRAINT 재고_PK
        PRIMARY KEY (기계ID, 상품ID)
);

CREATE TABLE 플레이기록 (
    기록ID         NUMBER PRIMARY KEY,
    결과상태       VARCHAR2(20) NOT NULL CHECK (결과상태 IN ('성공', '실패')),
    실제지불금액   NUMBER NOT NULL CHECK (실제지불금액 >= 0),
    플레이일시     DATE DEFAULT SYSDATE NOT NULL,
    기계ID         NUMBER NOT NULL,
    상품ID         NUMBER NOT NULL,
    CONSTRAINT 플레이기록_재고_FK
        FOREIGN KEY (기계ID, 상품ID)
        REFERENCES 재고(기계ID, 상품ID)
);

CREATE SEQUENCE SEQ_PLAY_ID START WITH 1 INCREMENT BY 1 NOCYCLE;
