# 인형뽑기·가챠 매장의 기계별 재고 및 당첨 확률 관리 시스템

동의대학교 컴퓨터공학과 · 2026학년도 2학기 데이터베이스프로그래밍 6조

품목별 안전재고와 당첨 소진량을 바탕으로 보충 계획을 만들고, 인형뽑기 기계의 목표성공률과 실측 성공률을 비교하여 점검 대상을 찾습니다. 가챠는 상품별 배출 건수와 재고를 관리합니다.

## Oracle 설치 및 검증

프로젝트용 Oracle 계정에 `CREATE SESSION`, `CREATE TABLE`, `CREATE SEQUENCE`, `CREATE PROCEDURE`, `CREATE TRIGGER` 권한과 테이블스페이스 할당량이 필요합니다. SQL Developer에서 스크립트 파일을 열어 **스크립트 실행(F5)** 으로 실행하거나, SQL*Plus/SQLcl에서 파일 경로를 지정해 실행합니다. `@@`는 같은 디렉터리의 SQL을 참조합니다.

| 순서 | 실행할 파일 | 결과 |
| --- | --- | --- |
| 1 | [01_schema.sql](sql/01_schema.sql) | 빈 스키마에 12개 테이블, 제약조건, 시퀀스와 인덱스를 생성합니다. |
| 2 | [04_procedures.sql](sql/04_procedures.sql) | 복합 저장 프로시저 4종을 컴파일합니다. |
| 3 | [05_triggers.sql](sql/05_triggers.sql) | 트리거 3종을 설치하고 프로시저를 포함한 객체 7개의 유효 상태를 검사합니다. |
| 4 | [02_sample_data.sql](sql/02_sample_data.sql) | 샘플 매장·기계·배치·플레이기록을 한 번 입력합니다. |
| 5 | [03_verify.sql](sql/03_verify.sql), [06_verify_procedures.sql](sql/06_verify_procedures.sql) | 샘플 조회와 PL/SQL 정상·실패 경로를 검사합니다. 검증의 DML은 롤백되며 시퀀스에는 번호 간격이 생길 수 있습니다. |

원래 병합된 [#11](https://github.com/Saewoong0106/claw-gacha-inventory/pull/11)·[#12](https://github.com/Saewoong0106/claw-gacha-inventory/pull/12)를 설치한 스키마는 앱을 중지하고 백업한 뒤 [07_upgrade.sql](sql/07_upgrade.sql)을 한 번 실행합니다. 기존 인형뽑기의 초기 목표성공률을 입력하고 적용 후 기계별 목표값을 확인합니다. 기존 기록과 재고를 보존하고, 재고상태이력은 업그레이드 이후 수량 변경부터 기록합니다. 기존 데이터가 있는 스키마에서 검증용 샘플을 사용하려면 별도의 테스트 계정에 초기 설치를 실행합니다.

| JDBC 연결 확인용 기계ID | 상품ID 201 | 상품ID 202 |
| --- | ---: | ---: |
| 101 | 10개 | 0개 |
| 102 | 4개 | 미배치 |

## DB 호출 규격

단건 신규 플레이는 `SEQ_PLAY_ID.NEXTVAL`과 바인딩 INSERT로 등록합니다. 실패도 시도한 배치 상품을 기록합니다. `TRG_PLAY_STOCK`은 성공 등록·정정·삭제의 지급 수량을 반영합니다. `TRG_STOCK_STATE`는 갱신 일시와 초기입고·품절·재입고를 기록하며, 재입고를 직전 미해소 품절과 연결합니다. `TRG_MACHINE_AUTO_STATUS`는 문장 종료 후 기계 총재고를 계산해 점검 전환·운영 복구를 처리합니다.

| 저장 프로시저 | IN 순서 | OUT 순서 |
| --- | --- | --- |
| `SP_GENERATE_RESTOCK_REQ` | 매장ID, 분석일수, 목표운영일수 | 생성 요청 수, 보충 품목 수 |
| `SP_APPLY_STOCK_BATCH` | 요청ID | 반영 품목 수, 기계 현재상태 |
| `SP_CORRECT_PLAY` | 기록ID, 조회버전, 새결과상태, 새상품ID, 사유 | 정정ID, 갱신 버전 |
| `SP_DIAGNOSE_WIN_RATE` | 매장ID, 분석일수, 최소플레이수, 허용편차(%p), 자동점검여부(Y/N) | 진단 기계 수, 이상 기계 수, 점검 전환 수 |

ID·수량·건수·편차는 `NUMBER`이며 상태·사유·Y/N은 `VARCHAR2`입니다. 분석은 실행 시각부터 지정 일수만큼 거슬러 올라간 기간을 사용합니다. 재고 부족은 `ORA-20001`, 버전 충돌은 `ORA-20002`, 확정 요청 재호출은 `ORA-20003`, 잘못된 입력은 `ORA-20004`, 대상 없음은 `ORA-20005`, 미배치는 `ORA-20006`, 고장 기계 등록은 `ORA-20007`입니다. JDBC는 성공 후 커밋하고 오류 시 롤백합니다.

JDBC에서 수동 초안 생성 시 기계 행을 잠그고, 초안의 상세를 편집하기 전에는 요청 행을 잠근 뒤 ‘작성중’을 확인합니다. 확정 프로시저는 같은 요청 행과 대상 기계·재고를 잠급니다. 출고와 입고는 플레이 트리거 또는 일괄 확정에서 처리합니다. 운영 통계에서 실제 성공률은 성공 수 ÷ 플레이 수 × 100이며, 편차는 실제 성공률 − 목표성공률입니다.

## 팀원 작업 안내

| 담당 | 관련 작업 |
| --- | --- |
| 강세웅 · Oracle | [#16 스키마·저장 프로시저·트리거](https://github.com/Saewoong0106/claw-gacha-inventory/issues/16) |
| 박경민 · Spring GUI·Controller | [#2 메뉴](https://github.com/Saewoong0106/claw-gacha-inventory/issues/2), [#5 재고 입력 화면](https://github.com/Saewoong0106/claw-gacha-inventory/issues/5), 공동 [#9 플레이 정정](https://github.com/Saewoong0106/claw-gacha-inventory/issues/9)·[#10 확률 분석](https://github.com/Saewoong0106/claw-gacha-inventory/issues/10) |
| 김동현 · JDBC·동적 SQL·배치 | [#8 Oracle 연결](https://github.com/Saewoong0106/claw-gacha-inventory/issues/8), [#6 재고 연동](https://github.com/Saewoong0106/claw-gacha-inventory/issues/6), [#3 M1~M9 분석](https://github.com/Saewoong0106/claw-gacha-inventory/issues/3), 공동 #9·#10 |
| 공동 | [#7 검증 계획 11개 실행](https://github.com/Saewoong0106/claw-gacha-inventory/issues/7) |

Spring 메뉴와 Oracle 연결의 출발점은 각각 [PR #14](https://github.com/Saewoong0106/claw-gacha-inventory/pull/14)와 [PR #15](https://github.com/Saewoong0106/claw-gacha-inventory/pull/15)입니다. #15가 #14에 의존하므로 통합 시 브랜치 대상과 파일 충돌을 확인합니다. 화면 입력과 JDBC 결과는 #5·#6에서 먼저 맞추고, DB·JDBC·웹 결과를 #7에 모읍니다.
