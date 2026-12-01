# 인형뽑기·가챠 매장의 기계별 재고 및 당첨 확률 관리 시스템

동의대학교 컴퓨터공학과 · 2026학년도 2학기 데이터베이스프로그래밍 6조

매장 운영자가 웹에서 플레이 결과를 입력하면 어떤 기계에서 어떤 상품이 몇 개 나갔는지 추적할 수 있도록 하는 프로젝트입니다. 인형뽑기는 플레이기록으로 실제 성공률을 계산하고, 가챠는 상품별 배출 건수와 남은 재고를 확인합니다.

## 팀원 작업 안내

### #2 Spring 웹 실행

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

### #1 Oracle 샘플 DB 실행

SQL Developer에서 빈 프로젝트용 Oracle 스키마에 접속한 뒤 아래 파일을 각각 **스크립트 실행(F5)** 으로 실행합니다.

1. [01_schema.sql](sql/01_schema.sql) — 지난 학기 보고서 8.1의 테이블 8개와 제약조건을 생성합니다. 이번 설계의 정수 재고 조건과 플레이 기록ID 발급용 `SEQ_PLAY_ID`를 포함합니다.
2. [02_sample_data.sql](sql/02_sample_data.sql) — 매장 한 곳에 기계 두 대와 상품 두 종류를 배치하고 실패 기록 한 건을 입력합니다. 1·2번은 초기 구성 시 한 번씩 실행합니다.
3. [03_verify.sql](sql/03_verify.sql) — 재고와 플레이기록을 조회합니다. 박경민의 JDBC 연결 확인에는 **기계ID 101, 상품ID 201**을 사용합니다. 첫 쿼리에서 수량 **10**인 한 행이 나오면 됩니다.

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

### 이슈별 작업 순서

회의에서 본인 이름이 있는 행을 확인하고 **첫 이슈**부터 시작하세요. 공동 이슈에는 담당자별 작업과 두 사람이 같은 데이터로 확인할 완료 기준이 있습니다.

| 담당 | 첫 이슈 · 바로 시작 | 다음 개인 작업 | 함께 연결할 기능 |
| --- | --- | --- | --- |
| 강세웅 · Oracle | [#1 스키마와 샘플 재고](https://github.com/Saewoong0106/claw-gacha-inventory/issues/1) | [#4 프로시저·트리거](https://github.com/Saewoong0106/claw-gacha-inventory/issues/4) | [#7 통합 검증·최종 취합](https://github.com/Saewoong0106/claw-gacha-inventory/issues/7) |
| 김동현 · 웹 | [#2 Spring 첫 화면과 공통 메뉴](https://github.com/Saewoong0106/claw-gacha-inventory/issues/2) | [#5 기본 정보·재고 관리 화면](https://github.com/Saewoong0106/claw-gacha-inventory/issues/5) | [#9 플레이기록](https://github.com/Saewoong0106/claw-gacha-inventory/issues/9), [#10 운영 현황·분석](https://github.com/Saewoong0106/claw-gacha-inventory/issues/10), [#7 웹 검증 결과](https://github.com/Saewoong0106/claw-gacha-inventory/issues/7) |
| 박경민 · DB 연동 | [#3 검색 9종의 조건과 결과 열](https://github.com/Saewoong0106/claw-gacha-inventory/issues/3) | [#8 Oracle 연결](https://github.com/Saewoong0106/claw-gacha-inventory/issues/8) → [#6 기본 정보·재고 JDBC](https://github.com/Saewoong0106/claw-gacha-inventory/issues/6) | [#9 플레이기록](https://github.com/Saewoong0106/claw-gacha-inventory/issues/9), [#10 운영 현황·분석](https://github.com/Saewoong0106/claw-gacha-inventory/issues/10), [#7 연동 검증 결과](https://github.com/Saewoong0106/claw-gacha-inventory/issues/7) |

**작업을 넘기는 시점**

- #1에서 강세웅이 샘플 ID와 예상 재고를, #2에서 김동현이 실행 가능한 Spring 브랜치를 공유하면 박경민이 #8에서 같은 재고를 조회합니다.
- #3의 조회 명세로 김동현은 검색 화면을 설계할 수 있습니다. #4의 프로시저 입력·반환값은 박경민이 호출부를 구현하는 데 사용합니다.
- #9·#10은 김동현이 웹 입력과 결과 표시를, 박경민이 실제 DB 호출과 반환값을 맡습니다. 두 사람이 같은 샘플의 화면·DB 결과를 대조하면 완료입니다.
- #7은 세 사람 모두 담당합니다. 각자 검증 결과를 남기고 강세웅이 제출본을 취합합니다.

**브랜치와 PR** · 최신 `main`에서 작업 브랜치를 만듭니다(예: `feat/2-spring-menu`). PR에 관련 이슈와 실행 결과를 남깁니다. 공동 이슈에서 한 사람의 작업만 끝난 PR은 `Refs #9`처럼 연결하고, 함께 완료 기준을 확인한 마지막 PR에서 `Closes #9`를 사용하세요.

## 구현할 기능

| 운영자 작업 | 처리 계획 |
| --- | --- |
| 매장과 기계 관리 | 공급업체, 담당자와 연락처, 매장, 기계, 상품 정보를 등록·조회·수정합니다. 기계 상태는 운영·점검·고장으로 구분합니다. |
| 상품 배치와 재고 보충 | 기계에 상품을 배치하고 수량을 보충하거나 조정합니다. 상품명·지역·매장·기계로 배치 위치와 수량을 검색합니다. |
| 플레이 결과 입력과 정정 | 운영 중인 기계의 상품, 성공·실패, 실제 지불금액, 플레이 일시를 기록합니다. 오입력을 수정하거나 삭제하면 재고에도 반영합니다. |
| 운영 통계 조회 | 기간과 기계를 선택해 플레이 횟수, 성공 횟수, 실제 성공률, 매출을 조회합니다. 지역별 매출 1위 매장, 인기 기계, 재고 부족 후보 상품도 검색합니다. |

## 데이터베이스 설계

Oracle 테이블은 공급업체, 담당자, 담당자연락처, 매장, 기계, 상품, 재고, 플레이기록의 8개입니다. 재고의 기본키는 **(기계ID, 상품ID)** 입니다. 각 플레이기록은 이 조합을 참조하므로 같은 상품을 여러 기계에 배치해도 어느 기계의 재고가 변했는지 구분할 수 있습니다.

| 데이터베이스 객체 | 역할 |
| --- | --- |
| `SP_RECORD_PLAY` | 기계 상태와 상품 배치를 확인한 뒤 플레이를 등록하고 기록ID를 반환합니다. |
| `SP_CHANGE_STOCK` | 기계별 상품 재고를 보충·조정하고 변경 후 수량을 반환합니다. |
| `SP_MACHINE_STATS` | 기간별로 기계 또는 기계·상품 조합의 이용 실적과 매출을 집계합니다. |
| `TRG_PLAY_STOCK` | 성공 기록 한 건당 재고 한 개를 차감합니다. 기록을 정정하거나 삭제하면 이전 차감분까지 반영합니다. |
| `TRG_STOCK_UPDATED` | 재고 등록 또는 수량 변경 시 마지막 갱신 일시를 기록합니다. |

예를 들어 재고가 10개인 상품에 성공 1건을 입력하면 9개가 되고, 그 기록을 실패로 정정하면 10개로 돌아옵니다. 재고가 0개일 때 성공을 입력하면 플레이 등록과 재고 변경을 함께 취소합니다.

실제 성공률은 **성공 횟수 ÷ 전체 플레이 횟수 × 100**으로 계산합니다. 조회 기간에 기록이 없으면 성공률은 ‘기록 없음’으로 표시합니다. 매출은 각 플레이 당시 실제 지불금액의 합계입니다.

## 개발 환경과 역할 분담

Java와 Spring Framework로 웹 프로그램을 구성하고 HTML·CSS·JavaScript로 화면을 구현할 예정입니다. Oracle DB 연동에는 JDBC와 JdbcTemplate을, 저장 프로시저 호출에는 CallableStatement를 사용합니다.

| 담당 | 계획서상 역할 |
| --- | --- |
| 강세웅 · 팀장 | Oracle DB 구성, 저장 프로시저·트리거 구현 및 검증, 일정 관리 |
| 김동현 | Spring 웹 화면 구성과 사용자 요청 처리 |
| 박경민 | JDBC 연동, 검색 및 통계 기능 구현 |

설계 검토, 통합 테스트, 최종 보고서 작성은 팀이 함께 진행합니다.
