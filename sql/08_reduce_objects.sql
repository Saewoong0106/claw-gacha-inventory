-- 프로시저 4개·트리거 3개 버전을 이미 설치한 12개 테이블 스키마에 적용한다.
-- 새 설치는 README 순서를 따르고 8개 테이블 스키마는 07_upgrade.sql부터 실행한다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
@@04_procedures.sql

BEGIN
    EXECUTE IMMEDIATE 'DROP TRIGGER trg_machine_auto_status';
EXCEPTION
    WHEN OTHERS THEN
        IF SQLCODE <> -4080 THEN RAISE; END IF;
END;
/

@@05_triggers.sql

DECLARE
    PROCEDURE drop_procedure(p_name VARCHAR2) IS
    BEGIN
        EXECUTE IMMEDIATE 'DROP PROCEDURE ' || p_name;
    EXCEPTION
        WHEN OTHERS THEN
            IF SQLCODE <> -4043 THEN RAISE; END IF;
    END;
BEGIN
    drop_procedure('sp_generate_restock_req');
    drop_procedure('sp_diagnose_win_rate');
END;
/

@@09_character_lengths.sql
@@10_master_data_ids.sql
