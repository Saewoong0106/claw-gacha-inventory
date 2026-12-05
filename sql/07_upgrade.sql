-- #11·#12가 설치된 8개 테이블 스키마 전용. 애플리케이션을 중지한 뒤 실행한다.
-- 기존 인형뽑기에 설정할 초기 목표성공률을 명시해야 한다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
ACCEPT upgrade_target_rate NUMBER PROMPT '기존 인형뽑기의 초기 목표성공률 (0~100): '

DECLARE
    v_rate NUMBER := &upgrade_target_rate;
BEGIN
    IF v_rate IS NULL OR v_rate NOT BETWEEN 0 AND 100 OR v_rate <> ROUND(v_rate, 2) THEN
        RAISE_APPLICATION_ERROR(-20004, '목표성공률은 0~100의 소수 둘째 자리 이내 수입니다.');
    END IF;
END;
/

ALTER TABLE 기계 ADD (목표성공률 NUMBER(5,2));
ALTER TABLE 재고 ADD (안전재고 NUMBER DEFAULT 5 NOT NULL);
ALTER TABLE 플레이기록 ADD (정정버전 NUMBER DEFAULT 1 NOT NULL);
UPDATE 기계 SET 목표성공률 = &upgrade_target_rate WHERE 기계종류 = '인형뽑기';
UNDEFINE upgrade_target_rate

@@schema_extensions.sql

DROP TRIGGER trg_stock_updated;
@@04_procedures.sql
@@05_triggers.sql

DROP PROCEDURE sp_record_play;
DROP PROCEDURE sp_change_stock;
DROP PROCEDURE sp_machine_stats;

@@09_character_lengths.sql
@@10_master_data_ids.sql
