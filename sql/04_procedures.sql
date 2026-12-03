-- 트랜잭션 종료는 호출자가 결정한다. 실패한 호출의 변경분은 SAVEPOINT까지 되돌린다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

CREATE OR REPLACE PROCEDURE sp_apply_stock_batch (
    p_request_id     IN NUMBER,
    o_applied_count  OUT NUMBER,
    o_machine_status OUT VARCHAR2
) IS
    v_machine_id 기계.기계ID%TYPE;
    v_request_status 재고조정요청.상태%TYPE;
    v_before 재고.수량%TYPE;
    v_after 재고.수량%TYPE;
BEGIN
    SAVEPOINT apply_stock_start;
    SELECT 기계ID, 상태 INTO v_machine_id, v_request_status
      FROM 재고조정요청 WHERE 요청ID = p_request_id FOR UPDATE;
    IF v_request_status <> '작성중' THEN
        RAISE_APPLICATION_ERROR(-20003, '이미 확정한 요청입니다.');
    END IF;
    SELECT 현재상태 INTO o_machine_status FROM 기계 WHERE 기계ID = v_machine_id FOR UPDATE;

    o_applied_count := 0;
    FOR line IN (
        SELECT 상품ID, 증감량 FROM 재고조정상세
         WHERE 요청ID = p_request_id ORDER BY 상품ID
    ) LOOP
        BEGIN
            SELECT 수량 INTO v_before FROM 재고
             WHERE 기계ID = v_machine_id AND 상품ID = line.상품ID FOR UPDATE;
        EXCEPTION
            WHEN NO_DATA_FOUND THEN
                RAISE_APPLICATION_ERROR(-20006, '이 기계에 배치되지 않은 상품입니다.');
        END;
        v_after := v_before + line.증감량;
        IF v_after < 0 THEN
            RAISE_APPLICATION_ERROR(-20001, '재고 부족. 상품ID ' || line.상품ID || ', 현재 수량 ' || v_before);
        END IF;
        o_applied_count := o_applied_count + 1;
    END LOOP;
    IF o_applied_count = 0 THEN
        RAISE_APPLICATION_ERROR(-20004, '조정 품목을 한 개 이상 입력하세요.');
    END IF;

    MERGE INTO 재고조정상세 d
    USING (SELECT 상품ID, 수량 FROM 재고 WHERE 기계ID = v_machine_id) s
       ON (d.요청ID = p_request_id AND d.상품ID = s.상품ID)
    WHEN MATCHED THEN UPDATE SET d.변경전수량 = s.수량, d.변경후수량 = s.수량 + d.증감량;

    -- 모든 품목을 검증한 다음 한 문장으로 반영해 중간 합계에 의한 상태 전환을 피한다.
    UPDATE 재고 s
       SET 수량 = (
           SELECT d.변경후수량 FROM 재고조정상세 d
            WHERE d.요청ID = p_request_id AND d.상품ID = s.상품ID
       )
     WHERE s.기계ID = v_machine_id
       AND EXISTS (
           SELECT 1 FROM 재고조정상세 d WHERE d.요청ID = p_request_id AND d.상품ID = s.상품ID
       );

    UPDATE 재고조정요청 SET 상태 = '확정', 확정일시 = SYSDATE WHERE 요청ID = p_request_id;
    SELECT 현재상태 INTO o_machine_status FROM 기계 WHERE 기계ID = v_machine_id;
EXCEPTION
    WHEN NO_DATA_FOUND THEN
        ROLLBACK TO apply_stock_start;
        RAISE_APPLICATION_ERROR(-20005, '조정 요청을 찾을 수 없습니다.');
    WHEN OTHERS THEN
        ROLLBACK TO apply_stock_start;
        RAISE;
END;
/

CREATE OR REPLACE PROCEDURE sp_correct_play (
    p_play_id         IN NUMBER,
    p_expected_version IN NUMBER,
    p_new_result      IN VARCHAR2,
    p_new_product_id  IN NUMBER,
    p_reason          IN VARCHAR2,
    o_correction_id   OUT NUMBER,
    o_new_version     OUT NUMBER
) IS
    v_play 플레이기록%ROWTYPE;
    v_placement_count NUMBER;
BEGIN
    SAVEPOINT correct_play_start;
    IF p_play_id IS NULL OR p_expected_version IS NULL OR p_expected_version < 1
       OR p_expected_version <> TRUNC(p_expected_version)
       OR p_new_result IS NULL OR p_new_result NOT IN ('성공', '실패')
       OR p_new_product_id IS NULL OR TRIM(p_reason) IS NULL OR LENGTH(TRIM(p_reason)) > 200 THEN
        RAISE_APPLICATION_ERROR(-20004, '기록·조회 버전·결과·상품과 200자 이내의 사유를 입력하세요.');
    END IF;
    SELECT * INTO v_play FROM 플레이기록 WHERE 기록ID = p_play_id FOR UPDATE;
    IF v_play.정정버전 <> p_expected_version THEN
        RAISE_APPLICATION_ERROR(-20002, '이미 정정된 기록입니다. 현재 버전 ' || v_play.정정버전 || '을 다시 조회하세요.');
    END IF;
    IF v_play.결과상태 = p_new_result AND v_play.상품ID = p_new_product_id THEN
        RAISE_APPLICATION_ERROR(-20004, '변경할 결과 또는 상품을 입력하세요.');
    END IF;
    SELECT COUNT(*) INTO v_placement_count FROM 재고
     WHERE 기계ID = v_play.기계ID AND 상품ID = p_new_product_id;
    IF v_placement_count = 0 THEN
        RAISE_APPLICATION_ERROR(-20006, '이 기계에 배치되지 않은 상품입니다.');
    END IF;

    o_new_version := v_play.정정버전 + 1;
    UPDATE 플레이기록 SET 결과상태 = p_new_result, 상품ID = p_new_product_id, 정정버전 = o_new_version
     WHERE 기록ID = p_play_id;

    o_correction_id := seq_play_correction_id.NEXTVAL;
    INSERT INTO 정정이력 (
        정정ID, 기록ID, 버전, 변경전결과상태, 변경후결과상태, 변경전상품ID, 변경후상품ID, 사유
    ) VALUES (
        o_correction_id, p_play_id, o_new_version, v_play.결과상태, p_new_result,
        v_play.상품ID, p_new_product_id, TRIM(p_reason)
    );
EXCEPTION
    WHEN NO_DATA_FOUND THEN
        ROLLBACK TO correct_play_start;
        RAISE_APPLICATION_ERROR(-20005, '플레이 기록을 찾을 수 없습니다.');
    WHEN OTHERS THEN
        ROLLBACK TO correct_play_start;
        RAISE;
END;
/
