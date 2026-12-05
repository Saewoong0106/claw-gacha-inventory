# 인형뽑기·가챠 매장의 기계별 재고 및 당첨 확률 관리 시스템

동의대학교 컴퓨터공학과 · 2026학년도 2학기 데이터베이스프로그래밍 6조

품목별 안전재고와 당첨 소진량을 바탕으로 보충 계획을 만들고, 인형뽑기 기계의 목표성공률과 실측 성공률을 비교하여 점검 대상을 찾습니다. 가챠는 상품별 배출 건수와 재고를 관리합니다.

## 계획서 기준 기능

| 웹 메뉴 | 운영자 입력과 처리 결과 |
| --- | --- |
| 운영 현황 | 매장과 기간을 선택해 운영·점검·고장 기계 수, 품절 품목, 최근 플레이 실적을 확인합니다. |
| 기본 정보 관리 | 공급업체·담당자·연락처·매장·기계·상품 및 기계별 목표성공률을 관리합니다. |
| 상품·재고 관리 | 매장·기계·상품명·최대 수량 조건으로 재고를 검색합니다. 안전재고와 최근 소진량을 바탕으로 보충 초안을 만들고, 다품목 조정 요청을 한 번에 확정합니다. 품목 하나라도 조건을 충족하지 않으면 요청 전체를 롤백합니다. |
| 플레이·정정 관리 | 기계·상품·성공 여부와 결제 금액을 등록합니다. 지급 결과를 정정할 때 조회한 버전이 최신인지 확인하고, 변경 전후와 사유를 기록합니다. 재고를 차감·복구하고 품절·재입고 이력을 연결합니다. |
| 운영·확률 분석 | 기간·매장·기계 등 조건을 선택해 플레이·매출·재고 관련 지표를 조회합니다. 최소 표본을 충족한 인형뽑기의 실제 성공률과 목표성공률을 비교해 허용 편차를 벗어난 기계를 찾습니다. |

### Spring과 Oracle 연동

웹 입력 폼 → Spring Controller → Service → Repository(JDBC) → Oracle

Controller는 입력을 검증하고, Service는 트랜잭션을 관리합니다. Repository는 바인딩한 값으로 JDBC SQL을 실행하거나 `CallableStatement`로 저장 프로시저의 IN/OUT 값을 전달합니다. 검색 조건과 집계 조건은 WHERE·HAVING에 반영하고, 정렬 항목은 허용 목록으로 제한합니다. 수정할 때는 변경된 항목만 UPDATE SET에 포함합니다. 일괄 저장에는 `JdbcTemplate.batchUpdate`를 사용합니다. 처리 결과와 오류는 화면에 전달합니다.

### 구현 및 피드백 반영 상태

- Oracle 스키마는 12개 테이블로 구성합니다. 추가 테이블은 재고조정요청, 재고조정상세, 정정이력, 재고상태이력입니다.
- 저장 프로시저는 다품목 재고 확정과 플레이 정정에 사용합니다. 트리거는 플레이 변경에 따른 재고 처리와 재고 이력·기계 상태 처리에 사용합니다.
- 자동 보충은 JDBC 집계와 초안 일괄 저장으로 구현합니다. 확률 진단은 JDBC 조회와 운영자 확인에 따른 점검 상태 변경으로 구현합니다. 화면과 JDBC의 통합 결과는 [#7 통합 검증](https://github.com/Saewoong0106/claw-gacha-inventory/issues/7)에 모읍니다.

## Spring 웹 실행

JDK 17과 Maven 3.6.3 이상을 사용합니다. IntelliJ IDEA에서는 저장소 루트의 `pom.xml`을 Maven 프로젝트로 열고 JDK 17을 선택합니다.

저장소 루트에서 아래 명령을 실행한 뒤 [http://localhost:8080/](http://localhost:8080/)에 접속합니다. Oracle 설정 없이 예시 화면을 열 수 있습니다.

```sh
mvn spring-boot:run
```

| 메뉴 | 경로 |
| --- | --- |
| 운영 현황 | `/overview` |
| 기본 정보 관리 | `/master-data` |
| 상품·재고 관리 | `/inventory` |
| 플레이·정정 관리 | `/plays` |
| 운영·확률 분석 | `/analytics` |

`mvn test`로 홈과 각 메뉴의 응답 및 홈의 메뉴 링크를 확인합니다.

## Oracle 설치 및 검증

프로젝트용 Oracle 계정에 `CREATE SESSION`, `CREATE TABLE`, `CREATE SEQUENCE`, `CREATE PROCEDURE`, `CREATE TRIGGER` 권한과 테이블스페이스 할당량이 필요합니다. SQL Developer에서 스크립트 파일을 열어 **스크립트 실행(F5)** 으로 실행하거나, SQL*Plus/SQLcl에서 파일 경로를 지정해 실행합니다. `@@`는 같은 디렉터리의 SQL을 참조합니다.

| 순서 | 실행할 파일 | 결과 |
| --- | --- | --- |
| 1 | [01_schema.sql](sql/01_schema.sql) | 빈 스키마에 12개 테이블, 제약조건, 시퀀스와 인덱스를 생성합니다. |
| 2 | [04_procedures.sql](sql/04_procedures.sql) | 복합 저장 프로시저 2개를 컴파일합니다. |
| 3 | [05_triggers.sql](sql/05_triggers.sql) | 트리거 2개를 설치하고 프로시저를 포함한 객체 4개의 유효 상태를 검사합니다. |
| 4 | [02_sample_data.sql](sql/02_sample_data.sql) | 샘플 매장·기계·배치·플레이기록을 한 번 입력합니다. |
| 5 | [03_verify.sql](sql/03_verify.sql), [06_verify_procedures.sql](sql/06_verify_procedures.sql) | 샘플 조회와 PL/SQL 정상·실패 경로를 검사합니다. 검증의 DML은 롤백되며 시퀀스에는 번호 간격이 생길 수 있습니다. |

원래 병합된 [#11](https://github.com/Saewoong0106/claw-gacha-inventory/pull/11)·[#12](https://github.com/Saewoong0106/claw-gacha-inventory/pull/12)를 설치한 스키마는 앱을 중지하고 백업한 뒤 [07_upgrade.sql](sql/07_upgrade.sql)을 한 번 실행합니다. 기존 인형뽑기의 초기 목표성공률을 입력하고 적용 후 기계별 목표값을 확인합니다. 기존 기록과 재고를 보존하고, 재고상태이력은 업그레이드 이후 수량 변경부터 기록합니다. 기존 데이터가 있는 스키마에서 검증용 샘플을 사용하려면 별도의 테스트 계정에 초기 설치를 실행합니다.

12개 테이블과 프로시저 4개·트리거 3개를 이미 설치한 스키마는 앱을 중지하고 백업한 뒤 [08_reduce_objects.sql](sql/08_reduce_objects.sql)을 실행합니다. 기존 테이블과 데이터를 유지하면서 프로시저와 트리거를 각각 2개로 정리합니다.

기본 정보의 화면 입력 한도는 문자 수로 적용합니다. 예를 들어 담당자 이름은 `VARCHAR2(20 CHAR)`로 한글 20자를 저장할 수 있습니다. 12개 테이블과 프로시저 2개·트리거 2개를 먼저 설치한 계정에는 [09_character_lengths.sql](sql/09_character_lengths.sql)을 실행해 기존 컬럼을 같은 기준으로 맞춥니다. `07_upgrade.sql`과 `08_reduce_objects.sql`에는 이 전환이 포함돼 있습니다.

통합 기준선의 12개 테이블을 이미 설치했다면 [10_master_data_ids.sql](sql/10_master_data_ids.sql)을 실행합니다. 기존 기본 정보 ID보다 높은 값에서 시퀀스를 시작합니다. 새 설치와 업그레이드 스크립트에는 이 단계가 포함돼 있습니다.

| JDBC 연결 확인용 기계ID | 상품ID 201 | 상품ID 202 |
| --- | ---: | ---: |
| 101 | 10개 | 0개 |
| 102 | 4개 | 미배치 |

## Spring에서 Oracle 기본 정보·상품 재고 관리

위 설치 순서에 따라 스키마와 샘플을 준비한 뒤 프로젝트 계정의 접속 정보를 환경 변수로 설정합니다. 아래 URL은 Oracle XE 예시입니다. SQL Developer에서 사용한 호스트·포트·서비스 이름에 맞춥니다.

| 환경 변수 | 값 |
| --- | --- |
| `CLAW_GACHA_DB_URL` | `jdbc:oracle:thin:@//localhost:1521/XEPDB1` |
| `CLAW_GACHA_DB_USERNAME` | 프로젝트 계정 이름(예: `CLAW_GACHA`) |
| `CLAW_GACHA_DB_PASSWORD` | 프로젝트 계정의 비밀번호 |

IntelliJ 실행 구성의 환경 변수나 터미널 세션에 값을 설정한 뒤, 저장소 루트에서 Oracle 프로필로 시작합니다.

```sh
mvn spring-boot:run -Dspring-boot.run.profiles=oracle
```

[샘플 재고 조회](http://localhost:8080/inventory/sample?machineId=101&productId=201)는 `{"machineId":101,"productId":201,"quantity":10}`을 반환합니다. `sql/03_verify.sql`의 첫 쿼리와 비교합니다. 재고가 0인 101·202는 HTTP 200에 수량 0이 반환되고, 미배치 조합 102·202는 HTTP 404가 반환됩니다. 기본 프로필로 실행하면 예시 화면을 열 수 있습니다.

Oracle 프로필의 `/master-data`에서는 기본 정보를 등록·수정하고 상품의 재고 배치 여부를 확인할 수 있습니다. `/inventory`에서는 재고를 검색하고 수동 조정 초안을 저장하거나 자동 보충 초안을 생성할 수 있습니다. 재고 수량은 저장된 초안을 일괄 확정할 때 반영됩니다. 재고가 부족하면 요청 전체가 롤백되며 화면에 제출한 조정값이 남습니다.

`/plays`에서 매장·운영 기계·배치 상품을 선택해 플레이를 등록하고 기간·기계·결과별로 검색할 수 있습니다. 목록에서 정정할 기록을 열면 조회 버전과 정정 이력이 표시됩니다. 정정 후에는 새 버전과 관련 상품의 재고가 표시되며, 버전이 충돌하면 최신 기록을 다시 여는 링크를 제공합니다.

샘플 데이터를 설치한 별도 테스트 스키마에서 같은 환경 변수를 설정하고 `mvn -Dtest='Oracle*IntegrationTest' test`를 실행하면 웹 요청을 통해 실제 Oracle 조회·저장·롤백을 검증합니다.

## DB 호출 규격

단건 신규 플레이는 `SEQ_PLAY_ID.NEXTVAL`과 바인딩 INSERT로 등록합니다. 실패도 시도한 배치 상품을 기록합니다. `TRG_PLAY_STOCK`은 성공 등록·정정·삭제의 지급 수량을 반영합니다. `TRG_STOCK_STATE`는 각 재고 행의 갱신 일시와 초기입고·품절·재입고를 기록하며, 재입고를 직전 미해소 품절과 연결합니다. 같은 복합 트리거의 문장 종료 단계에서 기계 총재고를 계산해 점검 전환과 운영 복구를 처리합니다.

| 저장 프로시저 | IN 순서 | OUT 순서 |
| --- | --- | --- |
| `SP_APPLY_STOCK_BATCH` | 요청ID | 반영 품목 수, 기계 현재상태 |
| `SP_CORRECT_PLAY` | 기록ID, 조회버전, 새결과상태, 새상품ID, 사유 | 정정ID, 갱신 버전 |

ID·수량·건수·버전은 `NUMBER`이며 결과·상태·사유는 `VARCHAR2`입니다. 재고 부족은 `ORA-20001`, 버전 충돌은 `ORA-20002`, 확정 요청 재호출은 `ORA-20003`, 잘못된 입력은 `ORA-20004`, 대상 없음은 `ORA-20005`, 미배치는 `ORA-20006`, 고장 기계 등록은 `ORA-20007`입니다. JDBC는 성공 후 커밋하고 오류 시 롤백합니다.

JDBC에서 수동 초안 생성 시 기계 행을 잠그고, 초안의 상세를 편집하기 전에는 요청 행을 잠근 뒤 ‘작성중’을 확인합니다. 확정 프로시저는 같은 요청 행과 대상 기계·재고를 잠급니다. 출고와 입고는 플레이 트리거 또는 일괄 확정에서 처리합니다. 운영 통계에서 실제 성공률은 성공 수 ÷ 플레이 수 × 100이며, 편차는 실제 성공률 − 목표성공률입니다.

## 팀원 작업 안내

| 담당 | 관련 작업 |
| --- | --- |
| 강세웅 · Oracle | [#16 스키마·저장 프로시저·트리거](https://github.com/Saewoong0106/claw-gacha-inventory/issues/16) |
| 박경민 · Spring GUI·Controller | [#2 메뉴](https://github.com/Saewoong0106/claw-gacha-inventory/issues/2), [#5 재고 입력 화면](https://github.com/Saewoong0106/claw-gacha-inventory/issues/5), 공동 [#9 플레이 정정](https://github.com/Saewoong0106/claw-gacha-inventory/issues/9)·[#10 확률 분석](https://github.com/Saewoong0106/claw-gacha-inventory/issues/10) |
| 김동현 · JDBC·동적 SQL·배치 | [#8 Oracle 연결](https://github.com/Saewoong0106/claw-gacha-inventory/issues/8), [#6 재고 연동](https://github.com/Saewoong0106/claw-gacha-inventory/issues/6), [#3 M1~M9 분석](https://github.com/Saewoong0106/claw-gacha-inventory/issues/3), 공동 #9·#10 |
| 공동 | [#7 검증 계획 11개 실행](https://github.com/Saewoong0106/claw-gacha-inventory/issues/7) |

Spring 메뉴와 Oracle 연결은 각각 [PR #14](https://github.com/Saewoong0106/claw-gacha-inventory/pull/14)와 [PR #15](https://github.com/Saewoong0106/claw-gacha-inventory/pull/15)로 `main`에 병합됐습니다. 최신 메뉴명은 [PR #19](https://github.com/Saewoong0106/claw-gacha-inventory/pull/19)에 반영됐습니다. 화면 입력과 JDBC 결과는 #5·#6에서 먼저 맞추고, DB·JDBC·웹 결과를 #7에 모읍니다.
