-- 02번 샘플을 입력한 스키마에서 실행한다. 모든 검증 데이터는 성공·실패와 함께 롤백한다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON

DECLARE
    v_request NUMBER;
    v_transfer_request NUMBER;
    v_play NUMBER;
    v_correction NUMBER;
    v_version NUMBER;
    v_count NUMBER;
    v_status VARCHAR2(20);
    v_now DATE := SYSDATE;
    v_manager_name 담당자.담당자이름%TYPE;

    PROCEDURE assert_true(p_condition BOOLEAN, p_message VARCHAR2) IS
    BEGIN
        IF p_condition IS NULL OR NOT p_condition THEN
            RAISE_APPLICATION_ERROR(-20991, p_message);
        END IF;
    END;

    FUNCTION stock(p_machine NUMBER, p_product NUMBER) RETURN NUMBER IS
        v_stock NUMBER;
    BEGIN
        SELECT 수량 INTO v_stock FROM 재고 WHERE 기계ID = p_machine AND 상품ID = p_product;
        RETURN v_stock;
    END;

    FUNCTION machine_status(p_machine NUMBER) RETURN VARCHAR2 IS
        v_machine_status 기계.현재상태%TYPE;
    BEGIN
        SELECT 현재상태 INTO v_machine_status FROM 기계 WHERE 기계ID = p_machine;
        RETURN v_machine_status;
    END;

    PROCEDURE add_play(p_machine NUMBER, p_product NUMBER, p_result VARCHAR2, o_play OUT NUMBER) IS
    BEGIN
        INSERT INTO 플레이기록 (기록ID, 결과상태, 실제지불금액, 플레이일시, 기계ID, 상품ID)
        VALUES (seq_play_id.NEXTVAL, p_result, 1000, v_now, p_machine, p_product)
        RETURNING 기록ID INTO o_play;
    END;
BEGIN
    SAVEPOINT verify_plan_start;
    SELECT COUNT(*) INTO v_count FROM user_tables WHERE table_name IN (
        '공급업체', '담당자', '담당자연락처', '매장', '기계', '상품', '재고', '플레이기록',
        '재고조정요청', '재고조정상세', '정정이력', '재고상태이력'
    );
    assert_true(v_count = 12 AND stock(101, 201) = 10 AND stock(101, 202) = 0
                AND stock(102, 201) = 4, '12개 테이블 또는 기본 샘플 수량 불일치');
    DBMS_OUTPUT.PUT_LINE('PASS 스키마 12개·샘플 수량');

    SELECT COUNT(*) INTO v_count FROM user_tab_columns
     WHERE char_used = 'C' AND (table_name, column_name, char_length) IN (
        ('공급업체', '업체명', 50), ('공급업체', '업체연락처', 30), ('공급업체', '주소', 200),
        ('담당자', '담당자이름', 20), ('담당자연락처', '담당자연락처', 20),
        ('매장', '매장명', 50), ('매장', '상세주소', 100), ('매장', '지역명', 20),
        ('기계', '기계이름', 50), ('상품', '상품명', 50), ('상품', '상품종류', 50)
    );
    assert_true(v_count = 11, '기본 정보 컬럼의 문자 길이 기준 불일치');
    SAVEPOINT verify_master_data_name;
    UPDATE 담당자 SET 담당자이름 = '가가가가가가가가가가가가가가가가가가가가' WHERE 담당자ID = 1;
    SELECT 담당자이름 INTO v_manager_name FROM 담당자 WHERE 담당자ID = 1;
    assert_true(LENGTH(v_manager_name) = 20, '담당자 이름 한글 20자 저장 실패');
    ROLLBACK TO verify_master_data_name;
    DBMS_OUTPUT.PUT_LINE('PASS 기본 정보 문자 길이·한글 20자 저장');

    SELECT COUNT(*) INTO v_count FROM user_objects
     WHERE (object_type = 'PROCEDURE' AND object_name IN ('SP_GENERATE_RESTOCK_REQ', 'SP_DIAGNOSE_WIN_RATE'))
        OR (object_type = 'TRIGGER' AND object_name = 'TRG_MACHINE_AUTO_STATUS');
    assert_true(v_count = 0, '사용을 종료한 저장 프로시저 또는 트리거가 남아 있습니다.');
    DBMS_OUTPUT.PUT_LINE('PASS 이전 프로시저·트리거 정리');

    -- JDBC가 저장하는 초안과 같은 데이터로 확정 프로시저를 검증한다.
    add_play(101, 201, '성공', v_play);
    v_request := seq_stock_request_id.NEXTVAL;
    INSERT INTO 재고조정요청 (요청ID, 기계ID, 요청유형) VALUES (v_request, 101, '수동조정');
    INSERT INTO 재고조정상세 (요청ID, 상품ID, 증감량, 사유)
    VALUES (v_request, 201, 6, '일괄 확정 검증');
    INSERT INTO 재고조정상세 (요청ID, 상품ID, 증감량, 사유)
    VALUES (v_request, 202, 5, '일괄 확정 검증');

    -- 첫 품목이 유효해도 다음 품목이 부족하면 전체를 거부한다.
    UPDATE 재고조정상세 SET 증감량 = -1 WHERE 요청ID = v_request AND 상품ID = 202;
    BEGIN
        sp_apply_stock_batch(v_request, v_count, v_status);
        RAISE_APPLICATION_ERROR(-20991, '재고 부족 확정이 성공했습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20001 THEN RAISE; END IF;
    END;
    SELECT COUNT(*) INTO v_count FROM 재고조정상세 WHERE 요청ID = v_request
       AND 변경전수량 IS NULL AND 변경후수량 IS NULL;
    SELECT 상태 INTO v_status FROM 재고조정요청 WHERE 요청ID = v_request;
    assert_true(stock(101, 201) = 9 AND stock(101, 202) = 0 AND v_count = 2
                AND v_status = '작성중', '부족 확정 후 재고·스냅샷·요청 상태 변경');
    DBMS_OUTPUT.PUT_LINE('PASS 다품목 확정 실패 전체 롤백');

    UPDATE 재고조정상세 SET 증감량 = 5 WHERE 요청ID = v_request AND 상품ID = 202;
    sp_apply_stock_batch(v_request, v_count, v_status);
    assert_true(v_count = 2 AND v_status = '운영' AND stock(101, 201) = 15
                AND stock(101, 202) = 5, '확정 후 재고 불일치');
    SELECT COUNT(*) INTO v_count FROM 재고조정상세 WHERE 요청ID = v_request
       AND ((상품ID = 201 AND 변경전수량 = 9 AND 변경후수량 = 15)
         OR (상품ID = 202 AND 변경전수량 = 0 AND 변경후수량 = 5));
    assert_true(v_count = 2, '확정 후 스냅샷 불일치');
    SELECT COUNT(*) INTO v_count FROM 재고조정요청
     WHERE 요청ID = v_request AND 상태 = '확정' AND 확정일시 IS NOT NULL;
    assert_true(v_count = 1, '요청 확정 상태 불일치');
    BEGIN
        sp_apply_stock_batch(v_request, v_count, v_status);
        RAISE_APPLICATION_ERROR(-20991, '확정 요청 재호출이 성공했습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20003 THEN RAISE; END IF;
    END;
    DBMS_OUTPUT.PUT_LINE('PASS 일괄 확정·전후 수량·재확정 차단');

    sp_correct_play(v_play, 1, '실패', 201, '지급 취소', v_correction, v_version);
    assert_true(v_version = 2 AND stock(101, 201) = 16, '지급 취소 복구 실패');
    BEGIN
        sp_correct_play(v_play, 1, '성공', 201, '오래된 화면', v_correction, v_version);
        RAISE_APPLICATION_ERROR(-20991, '구버전 정정이 성공했습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20002 THEN RAISE; END IF;
    END;
    sp_correct_play(v_play, 2, '성공', 201, '누락 당첨', v_correction, v_version);
    assert_true(v_version = 3 AND stock(101, 201) = 15, '누락 당첨 차감 실패');
    sp_correct_play(v_play, 3, '성공', 202, '지급 품목 변경', v_correction, v_version);
    assert_true(v_version = 4 AND stock(101, 201) = 16 AND stock(101, 202) = 4, '지급 상품 변경 실패');
    SELECT COUNT(*) INTO v_count FROM 정정이력 WHERE 기록ID = v_play;
    assert_true(v_count = 3, '정정 이력 개수 불일치');

    UPDATE 재고 SET 수량 = 0 WHERE 기계ID = 101 AND 상품ID = 201;
    BEGIN
        sp_correct_play(v_play, 4, '성공', 201, '품절 상품 변경', v_correction, v_version);
        RAISE_APPLICATION_ERROR(-20991, '품절 상품 정정이 성공했습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20001 THEN RAISE; END IF;
    END;
    SELECT COUNT(*) INTO v_count FROM 플레이기록
     WHERE 기록ID = v_play AND 상품ID = 202 AND 결과상태 = '성공' AND 정정버전 = 4;
    assert_true(v_count = 1 AND stock(101, 201) = 0 AND stock(101, 202) = 4, '실패한 정정이 반영됨');
    SELECT COUNT(*) INTO v_count FROM 정정이력 WHERE 기록ID = v_play;
    assert_true(v_count = 3, '실패한 정정에 이력이 남음');
    DBMS_OUTPUT.PUT_LINE('PASS 세 가지 지급 정정·구버전 차단·재고 부족 롤백');

    SELECT COUNT(*) INTO v_count FROM 재고상태이력 WHERE 기계ID = 101 AND 상품ID = 202
       AND 구분 = '초기입고' AND 연결품절ID IS NULL;
    assert_true(v_count = 1, '처음 0에서 입고한 이력이 초기입고가 아님');
    UPDATE 재고 SET 수량 = 0 WHERE 기계ID = 101;
    assert_true(machine_status(101) = '점검', '전 품목 품절 후 점검 전환 실패');
    UPDATE 재고 SET 수량 = 1 WHERE 기계ID = 101 AND 상품ID = 202;
    assert_true(machine_status(101) = '운영', '재입고 후 운영 복귀 실패');
    SELECT COUNT(*) INTO v_count
      FROM 재고상태이력 r JOIN 재고상태이력 h ON h.이력ID = r.연결품절ID
     WHERE r.기계ID = 101 AND r.상품ID = 202 AND r.구분 = '재입고'
       AND h.기계ID = r.기계ID AND h.상품ID = r.상품ID AND h.구분 = '품절';
    assert_true(v_count = 1, '품절·재입고 이력 연결 불일치');

    UPDATE 기계 SET 현재상태 = '고장' WHERE 기계ID = 102;
    UPDATE 재고 SET 수량 = 0 WHERE 기계ID = 102;
    UPDATE 재고 SET 수량 = 4 WHERE 기계ID = 102;
    assert_true(machine_status(102) = '고장', '고장 상태가 재고 트리거에 의해 변경됨');
    BEGIN
        add_play(102, 201, '실패', v_play);
        RAISE_APPLICATION_ERROR(-20991, '고장 기계에 플레이가 등록됐습니다.');
    EXCEPTION WHEN OTHERS THEN
        IF SQLCODE <> -20007 THEN RAISE; END IF;
    END;
    DBMS_OUTPUT.PUT_LINE('PASS 초기입고·품절 연결·전체 품절 상태 전이·고장 유지');

    SAVEPOINT verify_net_stock;
    UPDATE 기계 SET 현재상태 = '점검' WHERE 기계ID = 101;
    v_transfer_request := seq_stock_request_id.NEXTVAL;
    INSERT INTO 재고조정요청 (요청ID, 기계ID, 요청유형) VALUES (v_transfer_request, 101, '수동조정');
    INSERT INTO 재고조정상세 (요청ID, 상품ID, 증감량, 사유)
    VALUES (v_transfer_request, 201, 1, '품목별 재고 조정');
    INSERT INTO 재고조정상세 (요청ID, 상품ID, 증감량, 사유)
    VALUES (v_transfer_request, 202, -1, '품목별 재고 조정');
    sp_apply_stock_batch(v_transfer_request, v_count, v_status);
    assert_true(stock(101, 201) = 1 AND stock(101, 202) = 0 AND v_status = '점검',
                '총재고가 양수로 유지되는 배치에서 점검이 해제됨');
    ROLLBACK TO verify_net_stock;
    DBMS_OUTPUT.PUT_LINE('PASS 다품목 확정의 문장 종료 기준 상태 판정');

    UPDATE 기계 SET 현재상태 = '운영' WHERE 기계ID = 102;
    add_play(102, 201, '성공', v_play);
    assert_true(stock(102, 201) = 3, '성공 기록 등록 후 차감 실패');
    DELETE FROM 플레이기록 WHERE 기록ID = v_play;
    assert_true(stock(102, 201) = 4, '성공 기록 삭제 후 복구 실패');
    DBMS_OUTPUT.PUT_LINE('PASS 성공 플레이 등록·삭제 재고 반영');

    ROLLBACK TO verify_plan_start;
    SELECT COUNT(*) INTO v_count FROM 재고조정요청 WHERE 요청ID IN (v_request, v_transfer_request);
    assert_true(v_count = 0 AND stock(101, 201) = 10 AND stock(101, 202) = 0 AND stock(102, 201) = 4,
                '호출자 롤백 후 샘플이 복원되지 않았습니다.');
    DBMS_OUTPUT.PUT_LINE('PASS 검증 변경분 롤백');
EXCEPTION WHEN OTHERS THEN
    ROLLBACK TO verify_plan_start;
    RAISE;
END;
/
