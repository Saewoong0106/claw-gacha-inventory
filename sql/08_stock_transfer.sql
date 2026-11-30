-- 01~05번 설치 후 최초 한 번 실행한다. 기존 재고에 대한 소급 이력은 생성하지 않는다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

CREATE TABLE 재고변동이력 (
    이력ID NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    기계ID NUMBER NOT NULL,
    상품ID NUMBER NOT NULL,
    변경시각 TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL,
    이전수량 NUMBER NOT NULL,
    이후수량 NUMBER NOT NULL,
    증감량 NUMBER GENERATED ALWAYS AS (이후수량 - 이전수량) VIRTUAL,
    변동구분 VARCHAR2(24 CHAR) NOT NULL
        CHECK (변동구분 IN ('품절', '재입고', '수량 변경'))
);

CREATE OR REPLACE TRIGGER trg_stock_history
AFTER UPDATE OF 수량 ON 재고
FOR EACH ROW
WHEN (OLD.수량 <> NEW.수량)
BEGIN
    INSERT INTO 재고변동이력 (기계ID, 상품ID, 이전수량, 이후수량, 변동구분)
    VALUES (:NEW.기계ID, :NEW.상품ID, :OLD.수량, :NEW.수량,
            CASE WHEN :NEW.수량 = 0 THEN '품절'
                 WHEN :OLD.수량 = 0 THEN '재입고'
                 ELSE '수량 변경' END);
END;
/
SHOW ERRORS TRIGGER trg_stock_history

CREATE OR REPLACE PROCEDURE sp_transfer_stock (
    p_from_machine IN NUMBER,
    p_to_machine   IN NUMBER,
    p_product_id   IN NUMBER,
    p_quantity     IN NUMBER,
    o_from_stock   OUT NUMBER,
    o_to_stock     OUT NUMBER
) IS
    v_first  NUMBER := LEAST(p_from_machine, p_to_machine);
    v_second NUMBER := GREATEST(p_from_machine, p_to_machine);
    v_first_store 매장.매장ID%TYPE;
    v_second_store 매장.매장ID%TYPE;
    v_first_stock 재고.수량%TYPE;
    v_second_stock 재고.수량%TYPE;
    v_available 재고.수량%TYPE;
BEGIN
    IF p_from_machine IS NULL OR p_to_machine IS NULL OR p_product_id IS NULL
       OR p_from_machine = p_to_machine OR p_quantity IS NULL
       OR p_quantity <= 0 OR p_quantity <> TRUNC(p_quantity) THEN
        RAISE_APPLICATION_ERROR(-20001, '서로 다른 두 기계, 상품, 양의 정수 수량을 입력하세요.');
    END IF;

    -- 역방향 요청도 같은 순서로 잠근다. 이동 중 소속 매장 변경을 방지한다.
    BEGIN
        SELECT 매장ID INTO v_first_store FROM 기계 WHERE 기계ID = v_first FOR UPDATE;
        SELECT 매장ID INTO v_second_store FROM 기계 WHERE 기계ID = v_second FOR UPDATE;
    EXCEPTION WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(-20002, '등록되지 않은 기계입니다.');
    END;
    IF v_first_store <> v_second_store THEN
        RAISE_APPLICATION_ERROR(-20006, '같은 매장의 기계 사이에서만 이동할 수 있습니다.');
    END IF;

    BEGIN
        SELECT 수량 INTO v_first_stock FROM 재고
         WHERE 기계ID = v_first AND 상품ID = p_product_id FOR UPDATE;
        SELECT 수량 INTO v_second_stock FROM 재고
         WHERE 기계ID = v_second AND 상품ID = p_product_id FOR UPDATE;
    EXCEPTION WHEN NO_DATA_FOUND THEN
        RAISE_APPLICATION_ERROR(-20004, '두 기계 모두에 배치된 상품을 선택하세요.');
    END;
    v_available := CASE WHEN p_from_machine = v_first THEN v_first_stock ELSE v_second_stock END;
    IF v_available < p_quantity THEN
        RAISE_APPLICATION_ERROR(-20005, '재고 부족 (보유 ' || v_available || '개, 요청 ' || p_quantity || '개)');
    END IF;

    -- 한 SQL 문에서 두 행을 변경하므로 이력 기록까지 함께 성공하거나 취소된다.
    UPDATE 재고
       SET 수량 = 수량 + CASE WHEN 기계ID = p_from_machine THEN -p_quantity ELSE p_quantity END
     WHERE 상품ID = p_product_id AND 기계ID IN (v_first, v_second);

    o_from_stock := v_available - p_quantity;
    o_to_stock := (CASE WHEN p_to_machine = v_first THEN v_first_stock ELSE v_second_stock END) + p_quantity;
END;
/
SHOW ERRORS PROCEDURE sp_transfer_stock
