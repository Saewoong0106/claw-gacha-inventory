-- 02번 초기값으로 독립된 테스트 세션에서 실행한다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON
DECLARE
    v_from NUMBER;
    v_to NUMBER;
    v_play NUMBER;
    v_baseline NUMBER;
    v_first_new_id NUMBER;
    v_count NUMBER;

    FUNCTION history_count RETURN NUMBER IS
        n NUMBER;
    BEGIN
        SELECT COUNT(*) INTO n FROM 재고변동이력 WHERE 상품ID = 201 AND 기계ID IN (101, 102);
        RETURN n;
    END;

    PROCEDURE check_state(a NUMBER, b NUMBER, added NUMBER) IS
        x NUMBER;
        y NUMBER;
    BEGIN
        SELECT 수량 INTO x FROM 재고 WHERE 기계ID = 101 AND 상품ID = 201;
        SELECT 수량 INTO y FROM 재고 WHERE 기계ID = 102 AND 상품ID = 201;
        IF x <> a OR y <> b OR history_count() <> v_baseline + added THEN
            RAISE_APPLICATION_ERROR(-20991, '양쪽 수량 또는 생성된 이력 건수가 예상과 다릅니다.');
        END IF;
    END;

    PROCEDURE expect_error(src NUMBER, dst NUMBER, prod NUMBER, qty NUMBER, expected NUMBER) IS
    BEGIN
        sp_transfer_stock(src, dst, prod, qty, v_from, v_to);
        RAISE_APPLICATION_ERROR(-20992, '거부해야 할 이동이 성공했습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> expected THEN RAISE; END IF;
    END;
BEGIN
    SAVEPOINT verify_transfer;
    v_baseline := history_count();
    SELECT NVL(MAX(이력ID), 0) INTO v_first_new_id FROM 재고변동이력;
    check_state(10, 4, 0);
    sp_transfer_stock(101, 102, 201, 3, v_from, v_to);
    IF v_from IS NULL OR v_to IS NULL OR v_from <> 7 OR v_to <> 7 THEN
        RAISE_APPLICATION_ERROR(-20993, '이동 후 OUT 수량 오류');
    END IF;
    check_state(7, 7, 2);
    SELECT COUNT(*) INTO v_count FROM 재고변동이력
     WHERE 이력ID > v_first_new_id AND 상품ID = 201 AND 변동구분 = '수량 변경'
       AND ((기계ID = 101 AND 이전수량 = 10 AND 이후수량 = 7 AND 증감량 = -3)
         OR (기계ID = 102 AND 이전수량 = 4 AND 이후수량 = 7 AND 증감량 = 3));
    IF v_count <> 2 THEN RAISE_APPLICATION_ERROR(-20994, '이동 전후 이력 오류'); END IF;
    DBMS_OUTPUT.PUT_LINE('PASS 3개 이동, 양쪽 OUT 수량과 이력 2건');

    expect_error(101, 102, 201, 8, -20005);
    expect_error(101, 101, 201, 1, -20001);
    expect_error(101, 102, 201, 0, -20001);
    expect_error(101, 102, 201, 0.5, -20001);
    expect_error(101, 102, 202, 1, -20004);
    INSERT INTO 매장 (매장ID, 매장명, 상세주소, 지역명, 오픈시간, 마감시간, 담당자ID)
        VALUES (-16, '검증매장', '검증용 주소 -16', '부산', '10:00', '22:00', 1);
    UPDATE 기계 SET 매장ID = -16 WHERE 기계ID = 102;
    expect_error(101, 102, 201, 1, -20006);
    UPDATE 기계 SET 매장ID = 1 WHERE 기계ID = 102;
    check_state(7, 7, 2);
    DBMS_OUTPUT.PUT_LINE('PASS 재고 부족, 같은 기계, 잘못된 수량, 미배치, 다른 매장 거부');

    sp_transfer_stock(101, 102, 201, 7, v_from, v_to);
    check_state(0, 14, 4);
    sp_transfer_stock(102, 101, 201, 1, v_from, v_to);
    UPDATE 재고 SET 수량 = 수량 WHERE 기계ID = 101 AND 상품ID = 201;
    check_state(1, 13, 6);
    sp_record_play(101, 201, '성공', 1000, SYSDATE, v_play);
    check_state(0, 13, 7);
    UPDATE 플레이기록 SET 결과상태 = '실패' WHERE 기록ID = v_play;
    check_state(1, 13, 8);
    SELECT COUNT(*) INTO v_count FROM 재고변동이력
     WHERE 이력ID > v_first_new_id AND 기계ID = 101 AND 상품ID = 201
       AND ((변동구분 = '품절' AND 이전수량 IN (7, 1) AND 이후수량 = 0)
         OR (변동구분 = '재입고' AND 이전수량 = 0 AND 이후수량 = 1));
    IF v_count <> 4 THEN RAISE_APPLICATION_ERROR(-20995, '품절·재입고 분류 오류'); END IF;
    DBMS_OUTPUT.PUT_LINE('PASS 전량·역방향 이동과 플레이 지급·정정의 품절/재입고 이력');
    ROLLBACK TO verify_transfer;
    check_state(10, 4, 0);
    DBMS_OUTPUT.PUT_LINE('PASS 전체 롤백 후 재고와 이력 복구');
EXCEPTION WHEN OTHERS THEN
    ROLLBACK TO verify_transfer;
    RAISE;
END;
/
