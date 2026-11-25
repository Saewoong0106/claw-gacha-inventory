-- 프로젝트 스키마에서 F5로 설치한다. 트랜잭션 종료는 호출자가 결정한다.
CREATE OR REPLACE PROCEDURE sp_change_stock (
    p_machine_id IN NUMBER,
    p_product_id IN NUMBER,
    p_delta      IN NUMBER,
    o_quantity   OUT NUMBER
) IS
    v_quantity 재고.수량%TYPE;
    v_machine_count PLS_INTEGER;
BEGIN
    IF p_machine_id IS NULL OR p_product_id IS NULL OR p_delta IS NULL
       OR p_delta = 0 OR p_delta <> TRUNC(p_delta) THEN
        RAISE_APPLICATION_ERROR(-20001, '기계ID, 상품ID와 0이 아닌 정수 증감량을 입력하세요.');
    END IF;

    BEGIN
        SELECT 수량 INTO v_quantity FROM 재고
         WHERE 기계ID = p_machine_id AND 상품ID = p_product_id
           FOR UPDATE;
    EXCEPTION
        WHEN NO_DATA_FOUND THEN
            SELECT COUNT(*) INTO v_machine_count FROM 기계 WHERE 기계ID = p_machine_id;
            IF v_machine_count = 0 THEN
                RAISE_APPLICATION_ERROR(-20002, '등록되지 않은 기계입니다.');
            END IF;
            RAISE_APPLICATION_ERROR(-20004, '이 기계에 배치되지 않은 상품입니다.');
    END;

    IF v_quantity + p_delta < 0 THEN
        RAISE_APPLICATION_ERROR(-20005, '재고가 부족합니다.');
    END IF;

    UPDATE 재고 SET 수량 = 수량 + p_delta
     WHERE 기계ID = p_machine_id AND 상품ID = p_product_id
     RETURNING 수량 INTO o_quantity;
END;
/
SHOW ERRORS PROCEDURE sp_change_stock
