-- 02의 샘플과 04·05의 객체를 설치한 프로젝트 계정에서 F5로 실행한다.
-- 정상·오류 종료 모두 테스트 변경분을 되돌린다. 시퀀스 번호는 재사용하지 않는다.
SET SERVEROUTPUT ON
DECLARE
    v_id         NUMBER;
    v_rejected_id NUMBER;
    v_out_qty    NUMBER;
    v_qty        NUMBER;
    v_before_qty NUMBER;
    v_before_at  DATE;
    v_updated_at DATE;
    v_started_at DATE;
    v_rows       NUMBER;
    v_day CONSTANT DATE := DATE '2026-11-02';

    PROCEDURE expect(p_ok BOOLEAN, p_message VARCHAR2) IS
    BEGIN
        IF p_ok IS NULL OR NOT p_ok THEN
            RAISE_APPLICATION_ERROR(-20990, p_message);
        END IF;
    END;
BEGIN
    SAVEPOINT verify_issue7;
    SELECT 수량, 마지막갱신일시 INTO v_before_qty, v_before_at
      FROM 재고 WHERE 기계ID = 101 AND 상품ID = 201 FOR UPDATE;
    expect(v_before_qty = 10, '샘플 101/201의 시작 재고는 10이어야 합니다.');
    SELECT COUNT(*) INTO v_rows FROM 재고 WHERE 기계ID = 102 AND 상품ID = 202;
    expect(v_rows = 0, '샘플 102/202는 미배치 상태여야 합니다.');

    -- Oracle DATE는 초 단위이므로 같은 초에 실행해도 이전 값과 구별되도록 한다.
    UPDATE 재고 SET 마지막갱신일시 = DATE '2000-01-01' WHERE 기계ID = 101 AND 상품ID = 201;
    v_started_at := SYSDATE;
    sp_change_stock(101, 201, 5, v_out_qty);
    SELECT 수량, 마지막갱신일시 INTO v_qty, v_updated_at
      FROM 재고 WHERE 기계ID = 101 AND 상품ID = 201;
    expect(v_out_qty = 15 AND v_qty = 15 AND v_updated_at BETWEEN v_started_at AND SYSDATE,
           '보충 후 반환 수량·저장 수량 또는 갱신 일시 오류');
    DBMS_OUTPUT.PUT_LINE('PASS 보충 10 → ' || v_qty || ', 갱신 일시 ' ||
                         TO_CHAR(v_updated_at, 'YYYY-MM-DD HH24:MI:SS'));

    sp_record_play(101, 201, '실패', 1000, v_day, v_id);
    SELECT COUNT(*) INTO v_rows FROM 플레이기록
     WHERE 기록ID = v_id AND 기계ID = 101 AND 상품ID = 201 AND 결과상태 = '실패'
       AND 실제지불금액 = 1000 AND 플레이일시 = v_day;
    SELECT 수량 INTO v_qty FROM 재고 WHERE 기계ID = 101 AND 상품ID = 201;
    expect(v_rows = 1 AND v_qty = 15, '실패 등록 후 기록 또는 재고 오류');
    DBMS_OUTPUT.PUT_LINE('PASS 실패 기록ID ' || v_id || ', 재고 ' || v_qty || ' 유지');

    BEGIN
        sp_record_play(102, 202, '실패', 1000, v_day, v_rejected_id);
        RAISE_APPLICATION_ERROR(-20990, '미배치 상품이 등록됐습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20004 THEN RAISE; END IF;
    END;
    BEGIN
        INSERT INTO 플레이기록 (기록ID, 결과상태, 실제지불금액, 플레이일시, 기계ID, 상품ID)
        VALUES (seq_play_id.NEXTVAL, '실패', 1000, v_day, 102, 202);
        RAISE_APPLICATION_ERROR(-20990, '미배치 조합이 외래키 검사를 통과했습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -2291 THEN RAISE; END IF;
    END;
    SELECT COUNT(*) INTO v_rows FROM 플레이기록 WHERE 기계ID = 102 AND 상품ID = 202;
    expect(v_rows = 0, '미배치 조합의 기록이 남았습니다.');
    DBMS_OUTPUT.PUT_LINE('PASS 미배치 102/202 등록 거부 (ORA-20004, ORA-02291), 기록 0건');

    BEGIN
        INSERT INTO 재고 (기계ID, 상품ID, 수량) VALUES (101, 201, 1);
        RAISE_APPLICATION_ERROR(-20990, '중복 배치가 허용됐습니다.');
    EXCEPTION WHEN DUP_VAL_ON_INDEX THEN NULL;
    END;
    FOR i IN 1..2 LOOP
        BEGIN
            UPDATE 재고 SET 수량 = CASE i WHEN 1 THEN -1 ELSE 0.5 END
             WHERE 기계ID = 101 AND 상품ID = 201;
            RAISE_APPLICATION_ERROR(-20990, '음수 또는 소수 재고가 허용됐습니다.');
        EXCEPTION WHEN OTHERS THEN
            IF SQLCODE <> -2290 THEN RAISE; END IF;
        END;
    END LOOP;
    SELECT 수량 INTO v_qty FROM 재고 WHERE 기계ID = 101 AND 상품ID = 201;
    expect(v_qty = 15, '제약조건 위반 후 재고 변경');
    DBMS_OUTPUT.PUT_LINE('PASS 중복 배치·음수·소수 수량 거부, 재고 ' || v_qty || ' 유지');

    ROLLBACK TO verify_issue7;
    SELECT 수량, 마지막갱신일시 INTO v_qty, v_updated_at
      FROM 재고 WHERE 기계ID = 101 AND 상품ID = 201;
    SELECT COUNT(*) INTO v_rows FROM 플레이기록 WHERE 기계ID = 101 AND 상품ID = 201
      AND 기록ID = v_id;
    expect(v_qty = v_before_qty AND v_updated_at = v_before_at AND v_rows = 0,
           '검증 후 초기 데이터 복구 오류');
    DBMS_OUTPUT.PUT_LINE('PASS 테스트 기록 제거, 재고 10 및 기존 갱신 일시 복구');
EXCEPTION WHEN OTHERS THEN
    ROLLBACK TO verify_issue7;
    RAISE;
END;
/
