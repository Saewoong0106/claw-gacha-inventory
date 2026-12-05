-- 기존 기본 정보 ID와 초기 샘플 ID를 피하도록 시퀀스를 설치한다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

DECLARE
    PROCEDURE ensure_sequence(p_name VARCHAR2, p_table VARCHAR2, p_column VARCHAR2) IS
        v_exists NUMBER;
        v_start NUMBER;
    BEGIN
        SELECT COUNT(*) INTO v_exists FROM user_sequences WHERE sequence_name = UPPER(p_name);
        IF v_exists = 0 THEN
            EXECUTE IMMEDIATE 'SELECT GREATEST(1000, NVL(FLOOR(MAX(' || p_column || ')), 0) + 1) FROM ' || p_table
                INTO v_start;
            EXECUTE IMMEDIATE 'CREATE SEQUENCE ' || p_name || ' START WITH ' ||
                TO_CHAR(v_start, 'TM9', 'NLS_NUMERIC_CHARACTERS = ''.,''') || ' NOCYCLE';
        END IF;
    END;
BEGIN
    ensure_sequence('seq_supplier_id', '공급업체', '업체ID');
    ensure_sequence('seq_manager_id', '담당자', '담당자ID');
    ensure_sequence('seq_store_id', '매장', '매장ID');
    ensure_sequence('seq_machine_id', '기계', '기계ID');
    ensure_sequence('seq_product_id', '상품', '상품ID');
END;
/
