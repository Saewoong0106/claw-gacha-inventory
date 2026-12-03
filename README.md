# 인형뽑기·가챠 매장의 기계별 재고 및 당첨 확률 관리 시스템

동의대학교 컴퓨터공학과 · 2026학년도 2학기 데이터베이스프로그래밍 6조

품목별 안전재고와 당첨 소진량을 바탕으로 보충 계획을 만들고, 인형뽑기 기계의 목표성공률과 실측 성공률을 비교하여 점검 대상을 찾습니다. 가챠는 상품별 배출 건수와 재고를 관리합니다.

## 계획서 기준 기능

| 웹 메뉴 | 운영자 입력과 처리 결과 |
| --- | --- |
| 운영 현황 | 매장과 기간을 선택해 운영·점검·고장 기계 수, 품절 품목, 최근 플레이 실적을 확인합니다. |
| 기본 정보 관리 | 공급업체·담당자·연락처·매장·기계·상품 및 기계별 목표성공률을 관리합니다. |
| 상품·재고 관리 | 매장·기계·상품명·최대 수량 조건으로 재고를 검색합니다. 안전재고와 최근 소진량을 바탕으로 보충 초안을 만들고, 다품목 조정 요청을 한 번에 확정합니다. 품목 하나라도 조건을 충족하지 않으면 요청 전체를 롤백합니다. |
| 플레이·정정 | 기계·상품·성공 여부와 결제 금액을 등록합니다. 지급 결과를 정정할 때 조회한 버전이 최신인지 확인하고, 변경 전후와 사유를 기록합니다. 재고를 차감·복구하고 품절·재입고 이력을 연결합니다. |
| 운영·확률 분석 | 기간·매장·기계 등 조건을 선택해 플레이·매출·재고 관련 지표를 조회합니다. 최소 표본을 충족한 인형뽑기의 실제 성공률과 목표성공률을 비교해 허용 편차를 벗어난 기계를 찾습니다. |

### Spring과 Oracle 연동

웹 입력 폼 → Spring Controller → Service → Repository(JDBC) → Oracle

Controller는 입력을 검증하고, Service는 트랜잭션을 관리합니다. Repository는 바인딩한 값으로 JDBC SQL을 실행하거나 `CallableStatement`로 저장 프로시저의 IN/OUT 값을 전달합니다. 검색 조건과 집계 조건은 WHERE·HAVING에 반영하고, 정렬 항목은 허용 목록으로 제한합니다. 수정할 때는 변경된 항목만 UPDATE SET에 포함합니다. 일괄 저장에는 `JdbcTemplate.batchUpdate`를 사용합니다. 처리 결과와 오류는 화면에 전달합니다.

### 구현 및 피드백 반영 상태

- [PR #18](https://github.com/Saewoong0106/claw-gacha-inventory/pull/18)에서는 12개 테이블과 저장 프로시저 4개·트리거 3개를 구현했고, SQL Developer에서 Oracle 검증 9건을 통과했습니다. 추가된 테이블은 재고조정요청, 재고조정상세, 정정이력, 재고상태이력입니다.
- **최신 교수님 피드백에 따른 수정 계획**은 저장 프로시저와 트리거를 각각 2개로 정리하는 것입니다. 다품목 재고 확정(`SP_APPLY_STOCK_BATCH`)과 플레이 정정(`SP_CORRECT_PLAY`)은 저장 프로시저에 남깁니다. 자동 보충은 JDBC 집계·초안 일괄 저장으로, 확률 진단은 JDBC 조회와 운영자 확인 후 점검 상태 변경으로 옮길 예정입니다.
- 트리거는 플레이 변경에 따른 재고 조정(`TRG_PLAY_STOCK`)과 복합 재고 상태 처리(`TRG_STOCK_STATE`)로 정리할 예정입니다. 재고가 바뀌면 행 단위로 품절·재입고 이력을 남기고, 문장 종료 후 총재고로 기계 상태를 판단합니다. 변경 후 웹·JDBC·Oracle 연동은 [#7 통합 검증](https://github.com/Saewoong0106/claw-gacha-inventory/issues/7)에서 확인합니다.

## 팀원 작업 안내

| 담당 | 관련 작업 |
| --- | --- |
| 강세웅 · Oracle | [#16 스키마·저장 프로시저·트리거](https://github.com/Saewoong0106/claw-gacha-inventory/issues/16) |
| 박경민 · Spring GUI·Controller | [#2 메뉴](https://github.com/Saewoong0106/claw-gacha-inventory/issues/2), [#5 재고 입력 화면](https://github.com/Saewoong0106/claw-gacha-inventory/issues/5), 공동 [#9 플레이 정정](https://github.com/Saewoong0106/claw-gacha-inventory/issues/9)·[#10 확률 분석](https://github.com/Saewoong0106/claw-gacha-inventory/issues/10) |
| 김동현 · JDBC·동적 SQL·배치 | [#8 Oracle 연결](https://github.com/Saewoong0106/claw-gacha-inventory/issues/8), [#6 재고 연동](https://github.com/Saewoong0106/claw-gacha-inventory/issues/6), [#3 M1~M9 분석](https://github.com/Saewoong0106/claw-gacha-inventory/issues/3), 공동 #9·#10 |
| 공동 | [#7 검증 계획 11개 실행](https://github.com/Saewoong0106/claw-gacha-inventory/issues/7) |

Spring 메뉴와 Oracle 연결의 출발점은 각각 [PR #14](https://github.com/Saewoong0106/claw-gacha-inventory/pull/14)와 [PR #15](https://github.com/Saewoong0106/claw-gacha-inventory/pull/15)입니다. #15가 #14에 의존하므로 통합 시 브랜치 대상과 파일 충돌을 확인합니다. 화면 입력과 JDBC 결과는 #5·#6에서 먼저 맞추고, DB·JDBC·웹 결과를 #7에 모읍니다.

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

## 현재 `main`의 Oracle 설치 및 검증

아래는 `main`에 병합된 기존 8개 테이블 버전의 실행 순서입니다. 계획서의 12개 테이블 버전은 [PR #18의 README](https://github.com/Saewoong0106/claw-gacha-inventory/blob/feat/16-oracle-plan-db/README.md)를 확인합니다.

### #1 스키마와 샘플 데이터

SQL Developer에서 빈 프로젝트용 Oracle 스키마에 접속한 뒤 아래 파일을 각각 **스크립트 실행(F5)** 으로 실행합니다.

1. [01_schema.sql](sql/01_schema.sql) — 지난 학기 보고서 8.1의 테이블 8개와 제약조건을 생성합니다. 이번 설계의 정수 재고 조건과 플레이 기록ID 발급용 `SEQ_PLAY_ID`를 포함합니다.
2. [02_sample_data.sql](sql/02_sample_data.sql) — 매장 한 곳에 기계 두 대와 상품 두 종류를 배치하고 실패 기록 한 건을 입력합니다. 1·2번은 초기 구성 시 한 번씩 실행합니다.
3. [03_verify.sql](sql/03_verify.sql) — 재고와 플레이기록을 조회합니다. JDBC 연결 확인에는 **기계ID 101, 상품ID 201**을 사용합니다. 첫 쿼리에서 수량 **10**인 한 행이 나오면 됩니다.

| 기계ID | 상품ID 201 | 상품ID 202 |
| --- | ---: | ---: |
| 101 | 10개 | 0개 |
| 102 | 4개 | 미배치(조회 결과 0행) |

### #8 Spring에서 Oracle 샘플 재고 조회

01·02 SQL을 실행한 뒤 프로젝트 계정의 접속 정보를 환경 변수로 설정합니다. 아래 URL은 Oracle XE 예시입니다. SQL Developer에서 사용한 호스트·포트·서비스 이름에 맞춥니다.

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

### #4 프로시저·트리거 설치와 검증

#1을 실행한 프로젝트 스키마에서 작업합니다. 계정에 `CREATE PROCEDURE`와 `CREATE TRIGGER` 권한이 필요합니다. 최초 설정 때 접속·테이블·시퀀스 권한만 부여했다면 관리자가 XEPDB1에서 `GRANT CREATE PROCEDURE, CREATE TRIGGER TO CLAW_GACHA;`를 한 번 실행합니다.

SQL Developer에서 **프로젝트 계정의 새 워크시트**로 접속하고 아래 파일을 순서대로 각각 F5로 실행합니다.

| 파일 | 실행 후 확인할 내용 |
| --- | --- |
| [04_change_stock.sql](sql/04_change_stock.sql) | 재고를 조정하고 변경 후 수량을 반환하는 `SP_CHANGE_STOCK`이 컴파일됩니다. |
| [05_play_and_stats.sql](sql/05_play_and_stats.sql) | 플레이 등록·통계 프로시저 2개와 재고 차감·복구·갱신 일시 트리거 2개가 컴파일됩니다. |
| [06_verify_procedures.sql](sql/06_verify_procedures.sql) | 출력에 `PASS` 세 줄이 표시됩니다. 차감 실패, 정정·삭제, 성공률과 매출을 검증하고 테스트 변경분을 되돌립니다. |

검증에는 #1의 기계 101·102, 상품 201·202와 기계 101의 플레이기록이 없는 2026-11-02를 사용합니다. 성공 2회와 실패 8회를 등록하면 기계 101·상품 201은 10개에서 8개가 되고, 성공률은 20%, 매출은 10,000원입니다. 검증 후 수량은 다시 10개가 됩니다. 기록ID 시퀀스에는 사용한 번호만큼 간격이 생길 수 있습니다. JDBC 매개변수와 오류 코드는 [이슈 #4](https://github.com/Saewoong0106/claw-gacha-inventory/issues/4)에 있습니다.
