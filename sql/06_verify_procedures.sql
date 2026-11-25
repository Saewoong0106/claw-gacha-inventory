-- 02의 샘플과 04·05의 객체를 설치한 프로젝트 연결에서 F5로 실행한다.
-- 각 시나리오의 변경분만 되돌린다. 시퀀스 번호는 실행할 때마다 증가한다.
SET SERVEROUTPUT ON
DECLARE
    v_quantity NUMBER;
    v_id NUMBER;
    v_count NUMBER;
    v_wins NUMBER;
    v_pct NUMBER;
    v_revenue NUMBER;
    v_day CONSTANT DATE := DATE '2026-11-02';

    PROCEDURE expect(p_ok BOOLEAN, p_message VARCHAR2) IS
    BEGIN
        IF p_ok IS NULL OR NOT p_ok THEN
            RAISE_APPLICATION_ERROR(-20990, p_message);
        END IF;
    END;

    FUNCTION stock(p_machine NUMBER, p_product NUMBER) RETURN NUMBER IS
        v_value NUMBER;
    BEGIN
        SELECT 수량 INTO v_value FROM 재고
         WHERE 기계ID = p_machine AND 상품ID = p_product;
        RETURN v_value;
    END;

    PROCEDURE stats(p_product NUMBER) IS
    BEGIN
        sp_machine_stats(101, p_product, v_day, v_day, v_count, v_wins, v_pct, v_revenue);
    END;
BEGIN
    SAVEPOINT verify_issue4;
    expect(stock(101, 201) = 10 AND stock(101, 202) = 0 AND stock(102, 201) = 4,
           '02_sample_data.sql의 초기 재고(10, 0, 4)가 필요합니다.');
    stats(NULL);
    expect(v_count = 0 AND v_wins = 0 AND v_pct IS NULL AND v_revenue = 0,
           '검증일의 기계 101에는 기존 기록이 없어야 합니다.');

    sp_change_stock(101, 201, 5, v_quantity);
    expect(v_quantity = 15 AND stock(101, 201) = 15, '보충 결과가 15여야 합니다.');
    ROLLBACK TO verify_issue4;
    BEGIN
        sp_change_stock(101, 201, -11, v_quantity);
        RAISE_APPLICATION_ERROR(-20990, '초과 차감이 허용됐습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20005 THEN RAISE; END IF;
    END;
    expect(stock(101, 201) = 10, '초과 차감 후 수량이 달라졌습니다.');
    DBMS_OUTPUT.PUT_LINE('PASS 보충 10 → 15 / 초과 차감 거부 후 10');

    BEGIN
        sp_record_play(101, 202, '성공', 1000, v_day, v_id);
        RAISE_APPLICATION_ERROR(-20990, '재고 0인 상품의 성공이 허용됐습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20005 THEN RAISE; END IF;
    END;
    stats(NULL);
    expect(v_count = 0 AND stock(101, 202) = 0, '품절 등록 후 기록 또는 수량이 달라졌습니다.');

    sp_record_play(101, 201, '성공', 1000, v_day, v_id);
    expect(stock(101, 201) = 9, '성공 등록 시 차감 오류');
    UPDATE 플레이기록 SET 결과상태 = '실패' WHERE 기록ID = v_id;
    expect(stock(101, 201) = 10, '실패 정정 시 복구 오류');
    UPDATE 플레이기록 SET 결과상태 = '성공' WHERE 기록ID = v_id;
    BEGIN
        UPDATE 플레이기록 SET 상품ID = 202 WHERE 기록ID = v_id;
        RAISE_APPLICATION_ERROR(-20990, '품절 상품으로 정정이 허용됐습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20005 THEN RAISE; END IF;
    END;
    expect(stock(101, 201) = 9 AND stock(101, 202) = 0, '정정 실패 후 재고 복구 오류');
    UPDATE 플레이기록 SET 기계ID = 102 WHERE 기록ID = v_id;
    expect(stock(101, 201) = 10 AND stock(102, 201) = 3, '기계 변경 시 재고 오류');
    DELETE FROM 플레이기록 WHERE 기록ID = v_id;
    expect(stock(102, 201) = 4, '성공 삭제 시 복구 오류');
    DBMS_OUTPUT.PUT_LINE('PASS 품절 등록 거부 / 성공 차감 / 정정·이동·삭제 복구');

    FOR i IN 1..10 LOOP
        -- 종료일의 마지막 초까지 포함한다.
        sp_record_play(101, 201, CASE WHEN i <= 2 THEN '성공' ELSE '실패' END,
                       1000, v_day + 1 - i / 86400, v_id);
    END LOOP;
    sp_record_play(101, 201, '실패', 700, v_day + 1, v_id);
    stats(NULL);
    expect(v_count = 10 AND v_wins = 2 AND v_pct = 20 AND v_revenue = 10000,
           '기계 통계가 10회·2회·20%·10000원이어야 합니다.');
    expect(stock(101, 201) = 8, '성공 두 건 후 재고가 8이어야 합니다.');
    stats(202);
    expect(v_count = 0 AND v_wins = 0 AND v_pct IS NULL AND v_revenue = 0,
           '해당 상품 기록이 없을 때의 통계 오류');
    ROLLBACK TO verify_issue4;
    stats(NULL);
    expect(v_count = 0 AND stock(101, 201) = 10, '테스트 변경 복구 오류');
    DBMS_OUTPUT.PUT_LINE('PASS 10회 중 2회 성공 / 20% / 10000원 / 재고 8 → 테스트 후 10');
EXCEPTION WHEN OTHERS THEN
    ROLLBACK TO verify_issue4;
    RAISE;
END;
/
