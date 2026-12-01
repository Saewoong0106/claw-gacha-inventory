WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON

CREATE OR REPLACE TRIGGER trg_stock_state
FOR INSERT OR UPDATE OF 수량 ON 재고
COMPOUND TRIGGER
    BEFORE EACH ROW IS
    BEGIN
        IF INSERTING OR :NEW.수량 <> :OLD.수량 THEN
            :NEW.마지막갱신일시 := SYSDATE;
        END IF;
    END BEFORE EACH ROW;

    AFTER EACH ROW IS
        v_before 재고.수량%TYPE;
        v_kind 재고상태이력.구분%TYPE;
        v_stockout_id 재고상태이력.이력ID%TYPE;
    BEGIN
        v_before := NVL(:OLD.수량, 0);
        IF v_before > 0 AND :NEW.수량 = 0 THEN
            v_kind := '품절';
        ELSIF v_before = 0 AND :NEW.수량 > 0 THEN
            SELECT MAX(h.이력ID) KEEP (DENSE_RANK LAST ORDER BY h.시각, h.이력ID)
              INTO v_stockout_id
              FROM 재고상태이력 h
             WHERE h.기계ID = :NEW.기계ID AND h.상품ID = :NEW.상품ID AND h.구분 = '품절'
               AND NOT EXISTS (SELECT 1 FROM 재고상태이력 r WHERE r.연결품절ID = h.이력ID);
            IF v_stockout_id IS NULL THEN
                v_kind := '초기입고';
            ELSE
                v_kind := '재입고';
            END IF;
        END IF;

        IF v_kind IS NOT NULL THEN
            INSERT INTO 재고상태이력 (
                이력ID, 기계ID, 상품ID, 구분, 변경전수량, 변경후수량, 연결품절ID
            ) VALUES (
                seq_stock_history_id.NEXTVAL, :NEW.기계ID, :NEW.상품ID, v_kind,
                v_before, :NEW.수량, v_stockout_id
            );
        END IF;
    END AFTER EACH ROW;
END trg_stock_state;
/

CREATE OR REPLACE TRIGGER trg_machine_auto_status
FOR INSERT OR UPDATE OF 수량 ON 재고
COMPOUND TRIGGER
    TYPE machine_change IS RECORD (machine_id NUMBER, quantity_delta NUMBER);
    TYPE machine_changes IS TABLE OF machine_change INDEX BY VARCHAR2(64);
    g_changes machine_changes;

    AFTER EACH ROW IS
        v_key VARCHAR2(64);
        v_change machine_change;
    BEGIN
        v_key := TO_CHAR(:NEW.기계ID, 'TM9', 'NLS_NUMERIC_CHARACTERS = ''.,''');
        IF g_changes.EXISTS(v_key) THEN
            v_change := g_changes(v_key);
        ELSE
            v_change.machine_id := :NEW.기계ID;
            v_change.quantity_delta := 0;
        END IF;
        v_change.quantity_delta := v_change.quantity_delta + :NEW.수량 - NVL(:OLD.수량, 0);
        g_changes(v_key) := v_change;
    END AFTER EACH ROW;

    AFTER STATEMENT IS
        v_key VARCHAR2(64) := g_changes.FIRST;
        v_machine_id NUMBER;
        v_after NUMBER;
        v_before NUMBER;
    BEGIN
        WHILE v_key IS NOT NULL LOOP
            v_machine_id := g_changes(v_key).machine_id;
            SELECT NVL(SUM(수량), 0) INTO v_after FROM 재고 WHERE 기계ID = v_machine_id;
            v_before := v_after - g_changes(v_key).quantity_delta;

            IF v_after = 0 THEN
                UPDATE 기계 SET 현재상태 = '점검'
                 WHERE 기계ID = v_machine_id AND 현재상태 = '운영';
            ELSIF v_before = 0 THEN
                UPDATE 기계 SET 현재상태 = '운영'
                 WHERE 기계ID = v_machine_id AND 현재상태 = '점검';
            END IF;
            v_key := g_changes.NEXT(v_key);
        END LOOP;
    END AFTER STATEMENT;
END trg_machine_auto_status;
/

CREATE OR REPLACE TRIGGER trg_play_stock
AFTER INSERT OR UPDATE OR DELETE ON 플레이기록
FOR EACH ROW
DECLARE
    v_old_machine NUMBER := :OLD.기계ID;
    v_old_product NUMBER := :OLD.상품ID;
    v_new_machine NUMBER := :NEW.기계ID;
    v_new_product NUMBER := :NEW.상품ID;
    v_status 기계.현재상태%TYPE;
    v_placement_count NUMBER;
    v_quantity 재고.수량%TYPE;
BEGIN
    IF INSERTING THEN
        SELECT 현재상태 INTO v_status FROM 기계 WHERE 기계ID = v_new_machine FOR UPDATE;
        IF v_status = '고장' THEN
            RAISE_APPLICATION_ERROR(-20007, '고장 기계에는 플레이를 등록할 수 없습니다.');
        END IF;
        SELECT COUNT(*) INTO v_placement_count FROM 재고
         WHERE 기계ID = v_new_machine AND 상품ID = v_new_product;
        IF v_placement_count = 0 THEN
            RAISE_APPLICATION_ERROR(-20006, '이 기계에 배치되지 않은 상품입니다.');
        END IF;
    END IF;

    IF :OLD.결과상태 IS NULL OR :OLD.결과상태 <> '성공' THEN
        v_old_machine := NULL;
        v_old_product := NULL;
    END IF;
    IF :NEW.결과상태 IS NULL OR :NEW.결과상태 <> '성공' THEN
        v_new_machine := NULL;
        v_new_product := NULL;
    END IF;
    IF (v_old_machine IS NULL AND v_new_machine IS NULL)
       OR (v_old_machine = v_new_machine AND v_old_product = v_new_product) THEN
        RETURN;
    END IF;

    -- 기계 → 재고 순서로 잠근다. 지급 상품 교체로 두 행을 갱신할 때도 같은 순서를 사용한다.
    FOR machine_row IN (
        SELECT 기계ID FROM 기계 WHERE 기계ID IN (v_old_machine, v_new_machine) ORDER BY 기계ID
    ) LOOP
        SELECT 현재상태 INTO v_status FROM 기계
         WHERE 기계ID = machine_row.기계ID FOR UPDATE;
    END LOOP;
    IF v_new_machine IS NOT NULL THEN
        SELECT 수량 INTO v_quantity FROM 재고
         WHERE 기계ID = v_new_machine AND 상품ID = v_new_product;
        IF v_quantity = 0 THEN
            RAISE_APPLICATION_ERROR(-20001, '지급할 재고가 부족합니다. 상품ID ' || v_new_product);
        END IF;
    END IF;

    UPDATE 재고
       SET 수량 = 수량 + CASE WHEN 기계ID = v_old_machine AND 상품ID = v_old_product THEN 1 ELSE -1 END
     WHERE (기계ID = v_old_machine AND 상품ID = v_old_product)
        OR (기계ID = v_new_machine AND 상품ID = v_new_product);
EXCEPTION
    WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(-20006, '이 기계에 배치되지 않은 상품입니다.');
END;
/

-- SHOW ERRORS는 출력만 하므로 컴파일 오류가 있으면 설치를 실제로 실패시킨다.
DECLARE
    v_valid_count NUMBER;
BEGIN
    FOR err IN (
        SELECT name, line, position, text
          FROM user_errors
         WHERE name IN ('SP_GENERATE_RESTOCK_REQ', 'SP_APPLY_STOCK_BATCH', 'SP_CORRECT_PLAY',
                        'SP_DIAGNOSE_WIN_RATE', 'TRG_PLAY_STOCK', 'TRG_STOCK_STATE', 'TRG_MACHINE_AUTO_STATUS')
         ORDER BY name, sequence
    ) LOOP
        DBMS_OUTPUT.PUT_LINE(err.name || ':' || err.line || ':' || err.position || ' ' || err.text);
    END LOOP;
    SELECT COUNT(*) INTO v_valid_count FROM user_objects
     WHERE object_name IN ('SP_GENERATE_RESTOCK_REQ', 'SP_APPLY_STOCK_BATCH', 'SP_CORRECT_PLAY',
                           'SP_DIAGNOSE_WIN_RATE', 'TRG_PLAY_STOCK', 'TRG_STOCK_STATE',
                           'TRG_MACHINE_AUTO_STATUS')
       AND object_type IN ('PROCEDURE', 'TRIGGER') AND status = 'VALID';
    IF v_valid_count <> 7 THEN
        RAISE_APPLICATION_ERROR(-20990, '설치할 프로시저 또는 트리거가 유효하지 않습니다. USER_ERRORS를 확인하세요.');
    END IF;
END;
/
