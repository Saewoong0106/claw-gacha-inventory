-- 트랜잭션 종료는 호출자가 결정한다. 실패한 호출의 변경분은 SAVEPOINT까지 되돌린다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

CREATE OR REPLACE PROCEDURE sp_generate_restock_req (
    p_store_id       IN NUMBER,
    p_analysis_days  IN NUMBER,
    p_target_days    IN NUMBER,
    o_request_count  OUT NUMBER,
    o_product_count  OUT NUMBER
) IS
    v_end_date DATE := SYSDATE;
    v_store_count NUMBER;
    v_machine_id 기계.기계ID%TYPE;
    v_draft_count NUMBER;
    v_request_id 재고조정요청.요청ID%TYPE;
    v_quantity NUMBER;
BEGIN
    SAVEPOINT generate_restock_start;
    IF p_store_id IS NULL OR p_analysis_days IS NULL OR p_target_days IS NULL
       OR p_analysis_days <= 0 OR p_target_days <= 0
       OR p_analysis_days <> TRUNC(p_analysis_days) OR p_target_days <> TRUNC(p_target_days) THEN
        RAISE_APPLICATION_ERROR(-20004, '매장과 양의 정수 분석일수·목표운영일수를 입력하세요.');
    END IF;
    SELECT COUNT(*) INTO v_store_count FROM 매장 WHERE 매장ID = p_store_id;
    IF v_store_count = 0 THEN
        RAISE_APPLICATION_ERROR(-20005, '매장을 찾을 수 없습니다.');
    END IF;

    o_request_count := 0;
    o_product_count := 0;
    FOR machine_row IN (SELECT 기계ID FROM 기계 WHERE 매장ID = p_store_id ORDER BY 기계ID) LOOP
        -- 먼저 기계를 잠근 후 최신 초안 상태와 잠금 후의 기계 소속을 확인한다.
        SELECT 기계ID INTO v_machine_id FROM 기계
         WHERE 기계ID = machine_row.기계ID FOR UPDATE;
        SELECT COUNT(*) INTO v_store_count FROM 기계
         WHERE 기계ID = v_machine_id AND 매장ID = p_store_id;
        SELECT COUNT(*) INTO v_draft_count FROM 재고조정요청
         WHERE 기계ID = v_machine_id AND 상태 = '작성중';
        CONTINUE WHEN v_store_count = 0 OR v_draft_count > 0;

        v_request_id := NULL;
        FOR stock_row IN (
            SELECT s.상품ID, s.수량, s.안전재고,
                   NVL(w.성공횟수, 0) / p_analysis_days AS 일평균소진량,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM 재고상태이력 h
                        WHERE h.기계ID = s.기계ID AND h.상품ID = s.상품ID AND h.구분 = '품절'
                          AND NOT EXISTS (
                              SELECT 1 FROM 재고상태이력 r WHERE r.연결품절ID = h.이력ID
                          )
                   ) THEN 1 ELSE 0 END AS 미해소품절
              FROM 재고 s
              LEFT JOIN (
                  SELECT 상품ID, COUNT(*) AS 성공횟수
                    FROM 플레이기록
                   WHERE 기계ID = v_machine_id AND 결과상태 = '성공'
                     AND 플레이일시 >= v_end_date - p_analysis_days AND 플레이일시 <= v_end_date
                   GROUP BY 상품ID
              ) w ON w.상품ID = s.상품ID
             WHERE s.기계ID = v_machine_id
             ORDER BY s.상품ID
        ) LOOP
            CONTINUE WHEN stock_row.미해소품절 = 0 AND stock_row.수량 >= stock_row.안전재고
                          AND stock_row.수량 >= CEIL(stock_row.일평균소진량 * p_target_days);
            v_quantity := GREATEST(stock_row.안전재고, CEIL(stock_row.일평균소진량 * p_target_days))
                          - stock_row.수량;
            CONTINUE WHEN v_quantity <= 0;
            IF v_request_id IS NULL THEN
                v_request_id := seq_stock_request_id.NEXTVAL;
                INSERT INTO 재고조정요청 (요청ID, 기계ID, 요청유형)
                VALUES (v_request_id, v_machine_id, '자동보충');
                o_request_count := o_request_count + 1;
            END IF;
            INSERT INTO 재고조정상세 (요청ID, 상품ID, 증감량, 사유)
            VALUES (v_request_id, stock_row.상품ID, v_quantity, '안전재고 및 소진량 기준 자동보충');
            o_product_count := o_product_count + 1;
        END LOOP;
    END LOOP;
EXCEPTION
    WHEN OTHERS THEN
        ROLLBACK TO generate_restock_start;
        RAISE;
END;
/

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

CREATE OR REPLACE PROCEDURE sp_diagnose_win_rate (
    p_store_id        IN NUMBER,
    p_analysis_days   IN NUMBER,
    p_min_play_count  IN NUMBER,
    p_allowed_gap     IN NUMBER,
    p_auto_inspect    IN VARCHAR2,
    o_diagnosed_count OUT NUMBER,
    o_anomaly_count   OUT NUMBER,
    o_inspection_count OUT NUMBER
) IS
    v_end_date DATE := SYSDATE;
    v_store_count NUMBER;
    v_status 기계.현재상태%TYPE;
BEGIN
    SAVEPOINT diagnose_win_start;
    IF p_store_id IS NULL OR p_analysis_days IS NULL OR p_min_play_count IS NULL
       OR p_analysis_days <= 0 OR p_min_play_count <= 0
       OR p_analysis_days <> TRUNC(p_analysis_days) OR p_min_play_count <> TRUNC(p_min_play_count)
       OR p_allowed_gap IS NULL OR p_allowed_gap NOT BETWEEN 0 AND 100
       OR p_auto_inspect IS NULL OR p_auto_inspect NOT IN ('Y', 'N') THEN
        RAISE_APPLICATION_ERROR(-20004, '매장, 양의 정수 분석일수·최소플레이수, 편차 0~100 및 Y/N을 입력하세요.');
    END IF;
    SELECT COUNT(*) INTO v_store_count FROM 매장 WHERE 매장ID = p_store_id;
    IF v_store_count = 0 THEN
        RAISE_APPLICATION_ERROR(-20005, '매장을 찾을 수 없습니다.');
    END IF;

    o_diagnosed_count := 0;
    o_anomaly_count := 0;
    o_inspection_count := 0;
    FOR machine_row IN (
        SELECT m.기계ID, m.목표성공률, COUNT(*) AS 플레이수,
               COUNT(CASE WHEN p.결과상태 = '성공' THEN 1 END) AS 성공수
          FROM 기계 m JOIN 플레이기록 p ON p.기계ID = m.기계ID
         WHERE m.매장ID = p_store_id AND m.기계종류 = '인형뽑기'
           AND p.플레이일시 >= v_end_date - p_analysis_days AND p.플레이일시 <= v_end_date
         GROUP BY m.기계ID, m.목표성공률
        HAVING COUNT(*) >= p_min_play_count
         ORDER BY m.기계ID
    ) LOOP
        o_diagnosed_count := o_diagnosed_count + 1;
        CONTINUE WHEN ABS(100 * machine_row.성공수 / machine_row.플레이수 - machine_row.목표성공률)
                      <= p_allowed_gap;

        o_anomaly_count := o_anomaly_count + 1;
        IF p_auto_inspect = 'Y' THEN
            SELECT 현재상태 INTO v_status FROM 기계 WHERE 기계ID = machine_row.기계ID FOR UPDATE;
            IF v_status = '운영' THEN
                UPDATE 기계 SET 현재상태 = '점검'
                 WHERE 기계ID = machine_row.기계ID AND 매장ID = p_store_id
                   AND 기계종류 = '인형뽑기' AND 목표성공률 = machine_row.목표성공률;
                o_inspection_count := o_inspection_count + SQL%ROWCOUNT;
            END IF;
        END IF;
    END LOOP;
EXCEPTION
    WHEN OTHERS THEN
        ROLLBACK TO diagnose_win_start;
        RAISE;
END;
/
