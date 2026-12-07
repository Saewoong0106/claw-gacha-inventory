-- 11_demo_play_data.sql을 실행한 직후, 별도 테스트 스키마에서 실행한다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON

DECLARE
    v_stores PLS_INTEGER := 0;
    v_machine_1 NUMBER;
    v_machine_2 NUMBER;
    v_product_1 NUMBER;
    v_product_2 NUMBER;
    v_product_3 NUMBER;
    v_request NUMBER;
    v_play NUMBER;
    v_correction NUMBER;
    v_version NUMBER;
    v_count NUMBER;
    v_machine_status 기계.현재상태%TYPE;
    v_request_status 재고조정요청.상태%TYPE;

    PROCEDURE assert_true(p_condition BOOLEAN, p_message VARCHAR2) IS
    BEGIN
        IF p_condition IS NULL OR NOT p_condition THEN
            RAISE_APPLICATION_ERROR(-20995, p_message);
        END IF;
    END;

    FUNCTION stock(p_machine NUMBER, p_product NUMBER) RETURN NUMBER IS
        v_quantity 재고.수량%TYPE;
    BEGIN
        SELECT 수량 INTO v_quantity FROM 재고 WHERE 기계ID = p_machine AND 상품ID = p_product;
        RETURN v_quantity;
    END;
BEGIN
    SAVEPOINT verify_demo_start;

    -- 기대값은 입력 데이터 생성 방식과 별개로 매장별로 명시한다.
    FOR result IN (
        WITH expected (store_name, plays, wins, revenue) AS (
            SELECT '검증1000 부산 서면점', 300, 110, 360000 FROM dual UNION ALL
            SELECT '검증1000 부산 동의점', 300, 90, 450000 FROM dual UNION ALL
            SELECT '검증1000 서울 강남점', 300, 110, 540000 FROM dual UNION ALL
            SELECT '검증1000 대구 동성로점', 100, 20, 200000 FROM dual
        )
        SELECT e.store_name, e.plays, e.wins, e.revenue, COUNT(p.기록ID) AS actual_plays,
               COUNT(CASE WHEN p.결과상태 = '성공' THEN 1 END) AS actual_wins,
               NVL(SUM(p.실제지불금액), 0) AS actual_revenue
          FROM expected e JOIN 매장 s ON s.매장명 = e.store_name
          LEFT JOIN 기계 m ON m.매장ID = s.매장ID
          LEFT JOIN 플레이기록 p ON p.기계ID = m.기계ID
           AND p.플레이일시 >= DATE '2026-10-01' AND p.플레이일시 < DATE '2026-10-21'
         GROUP BY e.store_name, e.plays, e.wins, e.revenue
         ORDER BY e.store_name
    ) LOOP
        assert_true(result.actual_plays = result.plays AND result.actual_wins = result.wins
                    AND result.actual_revenue = result.revenue, result.store_name || ' 집계 불일치');
        v_stores := v_stores + 1;
        DBMS_OUTPUT.PUT_LINE('PASS ' || result.store_name || ' | 플레이 ' || result.actual_plays
            || '회 | 성공 ' || result.actual_wins || '회 | 매출 ' || result.actual_revenue || '원');
    END LOOP;
    assert_true(v_stores = 4, '검증 매장 4곳이 필요합니다. 11_demo_play_data.sql을 먼저 실행하세요.');

    SELECT MAX(CASE WHEN m.기계이름 = '검증1000 기계 1' THEN m.기계ID END),
           MAX(CASE WHEN m.기계이름 = '검증1000 기계 2' THEN m.기계ID END)
      INTO v_machine_1, v_machine_2
      FROM 기계 m JOIN 매장 s ON s.매장ID = m.매장ID WHERE s.매장명 = '검증1000 부산 서면점';
    SELECT MAX(CASE WHEN p.상품명 = '검증1000 상품 1' THEN p.상품ID END),
           MAX(CASE WHEN p.상품명 = '검증1000 상품 2' THEN p.상품ID END),
           MAX(CASE WHEN p.상품명 = '검증1000 상품 3' THEN p.상품ID END)
      INTO v_product_1, v_product_2, v_product_3
      FROM 상품 p JOIN 공급업체 s ON s.업체ID = p.업체ID WHERE s.업체명 = '검증1000 공급사';
    assert_true(stock(v_machine_1, v_product_1) = 0 AND stock(v_machine_1, v_product_2) = 25
                AND stock(v_machine_2, v_product_3) = 3, '플레이 적재 직후의 재고와 다릅니다.');

    INSERT INTO 재고조정요청 (요청ID, 기계ID, 요청유형)
    VALUES (seq_stock_request_id.NEXTVAL, v_machine_1, '수동조정') RETURNING 요청ID INTO v_request;
    INSERT INTO 재고조정상세 (요청ID, 상품ID, 증감량, 사유) VALUES (v_request, v_product_1, 8, '대량 검증');
    INSERT INTO 재고조정상세 (요청ID, 상품ID, 증감량, 사유) VALUES (v_request, v_product_2, -26, '대량 검증');
    BEGIN
        sp_apply_stock_batch(v_request, v_count, v_machine_status);
        RAISE_APPLICATION_ERROR(-20995, '재고 부족 요청이 확정됐습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20001 THEN RAISE; END IF;
    END;
    SELECT 상태 INTO v_request_status FROM 재고조정요청 WHERE 요청ID = v_request;
    assert_true(v_request_status = '작성중' AND stock(v_machine_1, v_product_1) = 0
                AND stock(v_machine_1, v_product_2) = 25, '재고 부족 요청의 전체 롤백 실패');
    DBMS_OUTPUT.PUT_LINE('PASS 일괄 확정 실패 | ORA-20001 | 두 품목 0개·25개 유지');

    UPDATE 재고조정상세 SET 증감량 = 2 WHERE 요청ID = v_request AND 상품ID = v_product_2;
    sp_apply_stock_batch(v_request, v_count, v_machine_status);
    SELECT 상태 INTO v_request_status FROM 재고조정요청 WHERE 요청ID = v_request;
    assert_true(v_count = 2 AND v_request_status = '확정' AND stock(v_machine_1, v_product_1) = 8
                AND stock(v_machine_1, v_product_2) = 27, '두 품목의 일괄 확정 결과 불일치');
    SELECT COUNT(*) INTO v_count
      FROM 재고상태이력 restock JOIN 재고상태이력 stockout ON stockout.이력ID = restock.연결품절ID
     WHERE restock.기계ID = v_machine_1 AND restock.상품ID = v_product_1
       AND restock.구분 = '재입고' AND restock.변경후수량 = 8 AND stockout.구분 = '품절';
    assert_true(v_count = 1, '재입고가 앞선 품절 이력과 연결되지 않았습니다.');
    DBMS_OUTPUT.PUT_LINE('PASS 일괄 확정 성공 | 재고 0→8개·25→27개 | 품절·재입고 이력 연결');

    INSERT INTO 플레이기록 (기록ID, 결과상태, 실제지불금액, 플레이일시, 기계ID, 상품ID)
    VALUES (seq_play_id.NEXTVAL, '성공', 1200, DATE '2026-10-21', v_machine_2, v_product_3)
    RETURNING 기록ID INTO v_play;
    assert_true(stock(v_machine_2, v_product_3) = 2, '성공 플레이의 재고 차감 실패');
    sp_correct_play(v_play, 1, '실패', v_product_3, '대량 검증 지급 취소', v_correction, v_version);
    SELECT COUNT(*) INTO v_count FROM 정정이력 WHERE 정정ID = v_correction AND 기록ID = v_play;
    assert_true(v_count = 1 AND v_version = 2 AND stock(v_machine_2, v_product_3) = 3,
                '정정 후 재고·버전·이력 불일치');
    DBMS_OUTPUT.PUT_LINE('PASS 성공 플레이와 지급 정정 | 재고 3→2→3개 | 버전 1→2 및 정정 이력');

    ROLLBACK TO verify_demo_start;
    DBMS_OUTPUT.PUT_LINE('PASS 검증 중 생성한 요청·플레이·이력 롤백');
END;
/
