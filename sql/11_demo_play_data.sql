-- 별도 테스트 스키마에서 01_schema.sql, 04_procedures.sql, 05_triggers.sql 실행 후 사용한다.
-- 기본 샘플 유무와 관계없이 검증용 플레이 1,000건을 한 번만 추가한다.
WHENEVER SQLERROR EXIT FAILURE ROLLBACK
SET SERVEROUTPUT ON

DECLARE
    TYPE id_list IS TABLE OF NUMBER INDEX BY PLS_INTEGER;
    v_managers id_list;
    v_stores id_list;
    v_products id_list;
    v_supplier_id 공급업체.업체ID%TYPE;
    v_machine_id 기계.기계ID%TYPE;
    v_manager_index PLS_INTEGER;
    v_first_product PLS_INTEGER;
    v_product_index PLS_INTEGER;
    v_price 기계.이용가격%TYPE;
    v_type 기계.기계종류%TYPE;
    v_target 기계.목표성공률%TYPE;
    v_name 매장.매장명%TYPE;
    v_region 매장.지역명%TYPE;
    v_payout_threshold PLS_INTEGER;
    v_remaining PLS_INTEGER;
    v_result 플레이기록.결과상태%TYPE;
    v_first_day CONSTANT DATE := DATE '2026-10-01';
    v_label CONSTANT VARCHAR2(20 CHAR) := '검증1000 ';
BEGIN
    -- 고유한 공급업체 이름을 사용해 같은 검증 데이터가 두 번 들어가는 것을 방지한다.
    INSERT INTO 공급업체 (업체ID, 업체명, 업체연락처, 주소)
    VALUES (seq_supplier_id.NEXTVAL, v_label || '공급사', '000-0000-1000', '테스트 주소 1000')
    RETURNING 업체ID INTO v_supplier_id;

    FOR manager_no IN 1..3 LOOP
        INSERT INTO 담당자 (담당자ID, 담당자이름)
        VALUES (seq_manager_id.NEXTVAL, v_label || '점장 ' || manager_no)
        RETURNING 담당자ID INTO v_managers(manager_no);
        INSERT INTO 담당자연락처 (담당자ID, 담당자연락처)
        VALUES (v_managers(manager_no), '000-0000-100' || manager_no);
    END LOOP;

    FOR store_no IN 1..4 LOOP
        v_name := CASE store_no WHEN 1 THEN '부산 서면점' WHEN 2 THEN '부산 동의점'
                               WHEN 3 THEN '서울 강남점' ELSE '대구 동성로점' END;
        v_region := CASE store_no WHEN 3 THEN '서울' WHEN 4 THEN '대구' ELSE '부산' END;
        v_manager_index := GREATEST(1, store_no - 1);
        INSERT INTO 매장 (매장ID, 매장명, 상세주소, 지역명, 오픈시간, 마감시간, 담당자ID)
        VALUES (seq_store_id.NEXTVAL, v_label || v_name, '검증1000 테스트로 ' || store_no,
                v_region, '10:00', '22:00', v_managers(v_manager_index))
        RETURNING 매장ID INTO v_stores(store_no);
    END LOOP;

    FOR product_no IN 1..6 LOOP
        INSERT INTO 상품 (상품ID, 상품명, 상품종류, 업체ID)
        VALUES (seq_product_id.NEXTVAL, v_label || '상품 ' || product_no,
                CASE WHEN product_no <= 3 THEN '키링' ELSE '피규어' END, v_supplier_id)
        RETURNING 상품ID INTO v_products(product_no);
    END LOOP;

    FOR machine_no IN 1..12 LOOP
        v_price := 1000 + machine_no * 100;
        v_type := CASE WHEN MOD(machine_no, 3) = 0 THEN '가챠' ELSE '인형뽑기' END;
        v_target := CASE WHEN v_type = '인형뽑기' THEN 20 END;
        INSERT INTO 기계 (기계ID, 이용가격, 현재상태, 기계이름, 기계종류, 목표성공률, 매장ID)
        VALUES (seq_machine_id.NEXTVAL, v_price, '운영', v_label || '기계 ' || machine_no,
                v_type, v_target, v_stores(TRUNC((machine_no - 1) / 3) + 1))
        RETURNING 기계ID INTO v_machine_id;

        -- 20회마다 두 상품에 성공 횟수가 동일하게 배분된다.
        v_payout_threshold := CASE machine_no WHEN 1 THEN 4 WHEN 2 THEN 8 WHEN 3 THEN 10
                                WHEN 4 THEN 2 WHEN 5 THEN 4 WHEN 6 THEN 12 WHEN 7 THEN 6
                                WHEN 8 THEN 2 WHEN 9 THEN 14 WHEN 10 THEN 4 ELSE 0 END;
        -- 서울과 대구 매장은 부산과 다른 상품 조합을 진열한다.
        v_first_product := CASE machine_no WHEN 7 THEN 3 WHEN 11 THEN 1 WHEN 12 THEN 3
                              ELSE MOD((machine_no - 1) * 2, 6) + 1 END;
        FOR slot_no IN 1..2 LOOP
            v_product_index := v_first_product + slot_no - 1;
            v_remaining := CASE WHEN machine_no = 1 AND slot_no = 1 THEN 0
                                WHEN machine_no = 2 AND slot_no = 1 THEN 3
                                WHEN slot_no = 1 THEN 10 ELSE 25 END;
            INSERT INTO 재고 (기계ID, 상품ID, 수량, 안전재고)
            VALUES (v_machine_id, v_products(v_product_index), v_payout_threshold * 5 / 2 + v_remaining, 8);
        END LOOP;

        IF machine_no <= 10 THEN
            FOR play_no IN 1..100 LOOP
                v_product_index := v_first_product + MOD(play_no - 1, 2);
                v_result := CASE WHEN MOD((play_no - 1) * 7 + machine_no, 20) < v_payout_threshold
                                 THEN '성공' ELSE '실패' END;
                INSERT INTO 플레이기록 (기록ID, 결과상태, 실제지불금액, 플레이일시, 기계ID, 상품ID)
                VALUES (seq_play_id.NEXTVAL, v_result, v_price,
                        v_first_day + TRUNC((play_no - 1) / 5)
                            + (600 + MOD(play_no - 1, 5) * 120 + machine_no) / 1440,
                        v_machine_id, v_products(v_product_index));
            END LOOP;
        END IF;
        IF machine_no IN (1, 3, 12) THEN
            UPDATE 기계 SET 현재상태 = CASE machine_no WHEN 12 THEN '고장' ELSE '점검' END
             WHERE 기계ID = v_machine_id;
        END IF;
    END LOOP;
    DBMS_OUTPUT.PUT_LINE('검증 데이터 추가 완료: 점장 3명, 매장 4개, 기계 12대, 상품 6종, 재고 배치 24개, 플레이 1,000건');
END;
/
COMMIT;
