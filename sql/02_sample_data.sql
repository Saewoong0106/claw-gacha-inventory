-- 01_schema.sql 실행 후 최초 1회 실행. 아래 행은 이번 검증을 위해 만든 예시다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

INSERT INTO 공급업체 (업체ID, 업체명, 업체연락처, 주소)
VALUES (1, '샘플공급사', '000-0000-0001', '테스트로 1');

INSERT INTO 담당자 (담당자ID, 담당자이름) VALUES (1, '샘플담당자');
INSERT INTO 담당자연락처 (담당자ID, 담당자연락처) VALUES (1, '000-0000-0002');

INSERT INTO 매장 (매장ID, 매장명, 상세주소, 지역명, 오픈시간, 마감시간, 담당자ID)
VALUES (1, '테스트매장', '테스트로 2', '부산', '10:00', '22:00', 1);

INSERT INTO 기계 (기계ID, 이용가격, 현재상태, 기계이름, 기계종류, 매장ID)
VALUES (101, 1000, '운영', '인형뽑기 A', '인형뽑기', 1);
INSERT INTO 기계 (기계ID, 이용가격, 현재상태, 기계이름, 기계종류, 매장ID)
VALUES (102, 2000, '운영', '가챠 B', '가챠', 1);

INSERT INTO 상품 (상품ID, 상품명, 상품종류, 업체ID)
VALUES (201, '곰 인형 키링', '키링', 1);
INSERT INTO 상품 (상품ID, 상품명, 상품종류, 업체ID)
VALUES (202, '토끼 인형 키링', '키링', 1);

INSERT INTO 재고 (기계ID, 상품ID, 수량) VALUES (101, 201, 10);
INSERT INTO 재고 (기계ID, 상품ID, 수량) VALUES (101, 202, 0);
INSERT INTO 재고 (기계ID, 상품ID, 수량) VALUES (102, 201, 4);

-- 실패한 플레이 한 건이므로 상품 지급은 없다. 기계 102에는 플레이기록이 없다.
INSERT INTO 플레이기록 (기록ID, 결과상태, 실제지불금액, 플레이일시, 기계ID, 상품ID)
VALUES (SEQ_PLAY_ID.NEXTVAL, '실패', 1000, DATE '2026-11-01', 101, 201);

COMMIT;
