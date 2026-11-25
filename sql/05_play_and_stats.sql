-- 04_change_stock.sql 설치 후 프로젝트 스키마에서 실행한다.
CREATE OR REPLACE TRIGGER trg_stock_updated
BEFORE INSERT OR UPDATE OF 수량 ON 재고
FOR EACH ROW
BEGIN
    IF INSERTING OR :NEW.수량 <> :OLD.수량 THEN
        :NEW.마지막갱신일시 := SYSDATE;
    END IF;
END;
/
SHOW ERRORS TRIGGER trg_stock_updated

CREATE OR REPLACE TRIGGER trg_play_stock
AFTER INSERT OR DELETE OR UPDATE OF 결과상태, 기계ID, 상품ID ON 플레이기록
FOR EACH ROW
DECLARE
    v_restore BOOLEAN := (DELETING OR UPDATING) AND :OLD.결과상태 = '성공';
    v_deduct  BOOLEAN := (INSERTING OR UPDATING) AND :NEW.결과상태 = '성공';
    v_quantity NUMBER;
BEGIN
    IF v_restore AND v_deduct THEN
        IF :OLD.기계ID = :NEW.기계ID AND :OLD.상품ID = :NEW.상품ID THEN
            RETURN;
        END IF;
        -- 서로 반대 방향의 정정도 같은 순서로 두 재고 행을 잠근다.
        IF :NEW.기계ID < :OLD.기계ID
           OR (:NEW.기계ID = :OLD.기계ID AND :NEW.상품ID < :OLD.상품ID) THEN
            sp_change_stock(:NEW.기계ID, :NEW.상품ID, -1, v_quantity);
            sp_change_stock(:OLD.기계ID, :OLD.상품ID, 1, v_quantity);
            RETURN;
        END IF;
    END IF;
    IF v_restore THEN
        sp_change_stock(:OLD.기계ID, :OLD.상품ID, 1, v_quantity);
    END IF;
    IF v_deduct THEN
        sp_change_stock(:NEW.기계ID, :NEW.상품ID, -1, v_quantity);
    END IF;
END;
/
SHOW ERRORS TRIGGER trg_play_stock

CREATE OR REPLACE PROCEDURE sp_record_play (
    p_machine_id  IN NUMBER,
    p_product_id  IN NUMBER,
    p_result      IN VARCHAR2,
    p_paid_amount IN NUMBER,
    p_played_at   IN DATE,
    o_play_id     OUT NUMBER
) IS
    v_status 기계.현재상태%TYPE;
    v_placement PLS_INTEGER;
BEGIN
    IF p_machine_id IS NULL OR p_product_id IS NULL OR p_played_at IS NULL
       OR p_result IS NULL OR p_result NOT IN ('성공', '실패')
       OR p_paid_amount IS NULL OR p_paid_amount < 0 THEN
        RAISE_APPLICATION_ERROR(-20001, '기계, 상품, 결과, 0원 이상의 결제 금액, 일시를 입력하세요.');
    END IF;

    BEGIN
        SELECT 현재상태 INTO v_status FROM 기계 WHERE 기계ID = p_machine_id FOR UPDATE;
    EXCEPTION
        WHEN NO_DATA_FOUND THEN
            RAISE_APPLICATION_ERROR(-20002, '등록되지 않은 기계입니다.');
    END;
    IF v_status <> '운영' THEN
        RAISE_APPLICATION_ERROR(-20003, '운영 중인 기계만 플레이할 수 있습니다.');
    END IF;

    BEGIN
        SELECT 1 INTO v_placement FROM 재고
         WHERE 기계ID = p_machine_id AND 상품ID = p_product_id FOR UPDATE;
    EXCEPTION
        WHEN NO_DATA_FOUND THEN
            RAISE_APPLICATION_ERROR(-20004, '이 기계에 배치되지 않은 상품입니다.');
    END;

    INSERT INTO 플레이기록 (기록ID, 결과상태, 실제지불금액, 플레이일시, 기계ID, 상품ID)
    VALUES (seq_play_id.NEXTVAL, p_result, p_paid_amount, p_played_at, p_machine_id, p_product_id)
    RETURNING 기록ID INTO o_play_id;
END;
/
SHOW ERRORS PROCEDURE sp_record_play

CREATE OR REPLACE PROCEDURE sp_machine_stats (
    p_machine_id    IN NUMBER,
    p_product_id    IN NUMBER,
    p_start_date    IN DATE,
    p_end_date      IN DATE,
    o_play_count    OUT NUMBER,
    o_success_count OUT NUMBER,
    o_success_pct   OUT NUMBER,
    o_revenue       OUT NUMBER
) IS
BEGIN
    IF p_machine_id IS NULL OR p_start_date IS NULL OR p_end_date IS NULL
       OR TRUNC(p_start_date) > TRUNC(p_end_date) THEN
        RAISE_APPLICATION_ERROR(-20001, '기계와 올바른 시작일·종료일을 입력하세요.');
    END IF;

    SELECT COUNT(p.기록ID), COUNT(CASE WHEN p.결과상태 = '성공' THEN 1 END),
           NVL(SUM(p.실제지불금액), 0)
      INTO o_play_count, o_success_count, o_revenue
      FROM 기계 k LEFT JOIN 플레이기록 p
        ON p.기계ID = k.기계ID
       AND (p_product_id IS NULL OR p.상품ID = p_product_id)
       AND p.플레이일시 >= TRUNC(p_start_date)
       AND p.플레이일시 < TRUNC(p_end_date) + 1
     WHERE k.기계ID = p_machine_id
     GROUP BY k.기계ID;
    o_success_pct := 100 * o_success_count / NULLIF(o_play_count, 0);
EXCEPTION
    WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(-20002, '등록되지 않은 기계입니다.');
END;
/
SHOW ERRORS PROCEDURE sp_machine_stats
