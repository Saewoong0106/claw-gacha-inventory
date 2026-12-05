package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.sql.Types;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.clawgacha.inventory.AnalyticsService.DiagnosisReport;
import com.clawgacha.inventory.AnalyticsService.DiagnosisRow;
import com.clawgacha.inventory.AnalyticsService.InspectionOutcome;
import com.clawgacha.inventory.AnalyticsService.ModuleReport;
import com.clawgacha.inventory.AnalyticsService.ModuleRow;
import com.clawgacha.inventory.AnalyticsService.OverviewReport;
import com.clawgacha.inventory.AnalyticsService.RecentPlayRow;
import com.clawgacha.inventory.AnalyticsService.StockAlertRow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("oracle")
@EnabledIfEnvironmentVariable(named = "CLAW_GACHA_DB_URL", matches = ".+")
@Transactional
class OracleAnalyticsIntegrationTest {
    private static final String DAY = "2026-11-20";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void seedPeriodWithMultiplePlacementsContactsAndSameRegionStores() {
        jdbc.update("INSERT INTO 담당자연락처 VALUES (1, '051-111-2222')");
        store(2, "부산 동의점", "부산");
        store(3, "서울 강남점", "서울");
        store(4, "서울 저가점", "서울");
        store(5, "대구 빈 매장", "대구");
        machine(103, 2, "부산 인형뽑기 C", "인형뽑기", 1500, 60);
        machine(104, 2, "부산 가챠 D", "가챠", 500, null);
        machine(105, 3, "서울 인형뽑기 E", "인형뽑기", 3000, 40);
        machine(106, 3, "서울 가챠 F", "가챠", 4000, null);
        machine(107, 4, "서울 인형뽑기 G", "인형뽑기", 1000, 75);
        jdbc.update("INSERT INTO 상품 (상품ID, 상품명, 상품종류, 업체ID) VALUES (203, '미니 피규어', '피규어', 1)");
        stock(103, 202, 3);
        stock(104, 203, 6);
        stock(105, 201, 9);
        stock(105, 202, 3);
        stock(106, 203, 10);
        stock(107, 202, 1);
        play(101, 201, "성공", 1000);
        play(101, 201, "성공", 1000);
        play(101, 202, "실패", 1000);
        play(102, 201, "성공", 2000);
        play(102, 201, "실패", 2000);
        play(103, 202, "실패", 1500);
        play(103, 202, "실패", 1500);
        play(104, 203, "실패", 500);
        play(105, 202, "성공", 3000);
        play(105, 201, "실패", 3000);
        play(106, 203, "실패", 4000);
        play(107, 202, "실패", 1000);
        playAt(101, 201, "실패", 99999, "2026-11-21 00:00:00");
        jdbc.update("UPDATE 기계 SET 현재상태 = '점검' WHERE 기계ID = 103");
    }

    @Test
    void overviewCountsSalesOnceAndIncludesLastSecondWithoutIncludingNextDay() throws Exception {
        var report = overview(get("/overview").param("storeId", "1").param("startDate", DAY).param("endDate", DAY));
        assertThat(report.operatingMachines()).isEqualTo(2);
        assertThat(report.playCount()).isEqualTo(5);
        assertThat(report.successCount()).isEqualTo(3);
        assertThat(report.winRateText()).isEqualTo("60%");
        assertThat(report.revenueText()).isEqualTo("7000원");
        assertThat(report.recentPlays()).hasSize(5).extracting(RecentPlayRow::playedAt)
            .containsOnly(DAY + " 23:59:59");
        assertThat(report.stockAlerts()).extracting(StockAlertRow::alertType).containsExactly("품절", "안전재고 미달");

        var empty = overview(get("/overview").param("storeId", "2").param("machineType", "인형뽑기")
            .param("startDate", "2026-11-19").param("endDate", "2026-11-19"));
        assertThat(empty.playCount()).isZero();
        assertThat(empty.revenueText()).isEqualTo("0원");
        assertThat(empty.winRateText()).isEqualTo("기록 없음");
        assertThat(empty.inspectionMachines()).isEqualTo(1);
        assertThat(empty.machineAlerts()).hasSize(1);
        assertThat(empty.recentPlays()).isEmpty();

        assertThat(cells(get("/analytics").param("run", "module").param("module", "M5")
            .param("storeId", "1").param("topN", "2").param("startDate", "2026-11-19").param("endDate", "2026-11-19")))
            .containsExactly(
                List.of("1", "테스트매장", "인형뽑기 A", "인형뽑기", "0", "기록 없음", "0"),
                List.of("1", "테스트매장", "가챠 B", "가챠", "0", "기록 없음", "0"));
    }

    @Test
    void reportsM1ThroughM4WithRegionalBenchmarkAndContactTies() throws Exception {
        assertThat(cells(module("M1").param("region", "부산").param("sort", "stockAsc")))
            .containsExactly(List.of("부산", "테스트매장", "가챠 B", "가챠", "2", "4000", "3"));
        assertThat(cells(module("M2").param("region", "부산").param("machineType", "인형뽑기")))
            .containsExactlyInAnyOrder(
                List.of("부산", "테스트매장", "1", "0", "0", "8", "1"),
                List.of("부산", "부산 동의점", "0", "1", "0", "3", "1"));
        assertThat(cells(module("M2").param("region", "대구")))
            .containsExactly(List.of("대구", "대구 빈 매장", "0", "0", "0", "0", "0"));
        assertThat(cells(module("M3").param("baseRegion", "부산")))
            .containsExactly(List.of("서울", "서울 강남점", "2", "3500", "2250"));
        String contacts = "000-0000-0002, 051-111-2222";
        assertThat(cells(module("M4").param("machineType", "인형뽑기")))
            .containsExactlyInAnyOrder(
                List.of("부산", "테스트매장", "샘플담당자", contacts, "3", "3000"),
                List.of("부산", "부산 동의점", "샘플담당자", contacts, "2", "3000"),
                List.of("서울", "서울 강남점", "샘플담당자", contacts, "2", "6000"));
    }

    @Test
    void reportsM5ThroughM8WithTopNRevenueSharesAndProductPreaggregation() throws Exception {
        assertThat(cells(module("M5").param("topN", "1").param("sort", "playsDesc")))
            .containsExactly(List.of("3", "테스트매장", "인형뽑기 A", "인형뽑기", "3", "66.67%", "3000"));
        assertThat(cells(module("M5").param("storeId", "1").param("topN", "1")))
            .containsExactly(List.of("1", "테스트매장", "인형뽑기 A", "인형뽑기", "3", "66.67%", "3000"));
        assertThat(cells(module("M6").param("region", "부산")))
            .containsExactly(List.of("부산", "부산 동의점", "1", "1", "500", "3750"));
        assertThat(cells(module("M7").param("region", "부산").param("sort", "totalDesc")))
            .containsExactly(
                List.of("부산", "테스트매장", "3000", "4000", "7000", "42.86%", "57.14%", "1000"),
                List.of("부산", "부산 동의점", "3000", "500", "3500", "85.71%", "14.29%", "2500"));

        jdbc.update("UPDATE 기계 SET 현재상태 = '운영' WHERE 기계ID = 103");
        play(103, 202, "성공", 1500);
        play(103, 202, "성공", 1500);
        assertThat(cells(module("M8").param("productType", "키링")))
            .containsExactly(List.of("토끼 인형 키링", "키링", "샘플공급사", "000-0000-0001", "3", "4", "4"));
    }

    @Test
    void diagnosisUsesExactToleranceAndM9OmitsGachaAndInsufficientSamples() throws Exception {
        machine(109, 2, "경계 직상 인형뽑기", "인형뽑기", 1200, new BigDecimal("23.33"));
        stock(109, 201, 8);
        play(109, 201, "성공", 1200);
        play(109, 201, "실패", 1200);
        play(109, 201, "실패", 1200);
        var report = diagnosis();
        assertThat(report.diagnosedCount()).isEqualTo(4);
        assertThat(report.anomalyCount()).isEqualTo(3);
        assertThat(report.sampleShortageCount()).isEqualTo(1);
        assertThat(report.rows()).extracting(DiagnosisRow::machineId).containsExactly("103", "101", "109", "105", "107");
        assertThat(row(report, "103").judgmentText()).isEqualTo("과소 당첨");
        assertThat(row(report, "101").judgmentText()).isEqualTo("과다 당첨");
        assertThat(row(report, "105")).satisfies(boundary -> {
            assertThat(boundary.deviationText()).isEqualTo("10");
            assertThat(boundary.judgmentText()).isEqualTo("정상");
        });
        assertThat(row(report, "109")).satisfies(justOver -> {
            assertThat(justOver.deviationText()).isEqualTo("10");
            assertThat(justOver.anomaly()).isTrue();
        });
        assertThat(row(report, "107").judgmentText()).isEqualTo("표본 미달");
        assertThat(machineStatus(101)).isEqualTo("운영");

        List<List<String>> m9 = cells(module("M9").param("minPlays", "2").param("allowedDeviation", "10"));
        assertThat(m9).extracting(r -> r.get(1)).containsExactly("103", "101", "109", "105");
    }

    @Test
    void inspectionRechecksStoreSampleToleranceAndCurrentStatusBeforeUpdating() throws Exception {
        machine(108, 2, "부산 운영 인형뽑기", "인형뽑기", 1500, 70);
        stock(108, 202, 5);
        play(108, 202, "실패", 1500);
        play(108, 202, "실패", 1500);
        diagnosis();
        assertThat(machineStatus(101)).isEqualTo("운영");
        assertThat(machineStatus(108)).isEqualTo("운영");
        jdbc.update("UPDATE 기계 SET 현재상태 = '고장' WHERE 기계ID = 103");

        var first = inspect(diagnosisForm(post("/analytics/inspect")).param("diagStoreId", "1")
            .param("machineIds", "101", "101", "102", "103", "105", "107", "108", "999"));
        assertThat(first).isEqualTo(new InspectionOutcome(7, 1, 6));
        assertThat(machineStatus(101)).isEqualTo("점검");
        assertThat(machineStatus(102)).isEqualTo("운영");
        assertThat(machineStatus(103)).isEqualTo("고장");
        assertThat(machineStatus(105)).isEqualTo("운영");
        assertThat(machineStatus(107)).isEqualTo("운영");
        assertThat(machineStatus(108)).isEqualTo("운영");

        var second = inspect(diagnosisForm(post("/analytics/inspect")).param("machineIds", "101", "108"));
        assertThat(second).isEqualTo(new InspectionOutcome(2, 1, 1));
        assertThat(machineStatus(108)).isEqualTo("점검");
    }

    @Test
    void rejectsInvalidPeriodsSortAndUnselectedInspection() throws Exception {
        mvc.perform(get("/overview").param("storeId", "999").param("startDate", "2026-11-21").param("endDate", DAY))
            .andExpect(status().isOk()).andExpect(model().attributeHasFieldErrors("overviewFilter", "storeId", "endDate"));
        mvc.perform(module("M1").param("sort", "revenue DESC NULLS FIRST"))
            .andExpect(model().attributeHasFieldErrors("moduleFilter", "sort")).andExpect(model().attributeDoesNotExist("moduleReport"));
        mvc.perform(module("M3")).andExpect(model().attributeHasFieldErrors("moduleFilter", "baseRegion"));
        mvc.perform(get("/analytics").param("run", "diagnosis").param("diagMinPlays", "0").param("diagAllowedDeviation", "101"))
            .andExpect(model().attributeHasFieldErrors("diagnosisFilter", "diagStartDate", "diagEndDate", "diagMinPlays", "diagAllowedDeviation"));
        mvc.perform(diagnosisForm(post("/analytics/inspect")))
            .andExpect(model().attributeHasFieldErrors("inspect", "machineIds"));
        assertThat(machineStatus(101)).isEqualTo("운영");
    }

    private OverviewReport overview(MockHttpServletRequestBuilder request) throws Exception {
        return (OverviewReport) mvc.perform(request).andExpect(status().isOk()).andExpect(model().hasNoErrors())
            .andExpect(content().string(containsString("최근 플레이")))
            .andReturn().getModelAndView().getModel().get("report");
    }

    private MockHttpServletRequestBuilder module(String code) {
        return get("/analytics").param("run", "module").param("module", code).param("startDate", DAY).param("endDate", DAY);
    }

    private List<List<String>> cells(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mvc.perform(request).andExpect(status().isOk()).andExpect(model().hasNoErrors())
            .andExpect(content().string(containsString("module-results-title"))).andReturn();
        var report = (ModuleReport) result.getModelAndView().getModel().get("moduleReport");
        assertThat(report.rows()).allSatisfy(row -> assertThat(row.cells()).hasSize(report.columns().size()));
        return report.rows().stream().map(ModuleRow::cells).toList();
    }

    private MockHttpServletRequestBuilder diagnosisForm(MockHttpServletRequestBuilder request) {
        return request.param("diagStartDate", DAY).param("diagEndDate", DAY).param("diagMinPlays", "2")
            .param("diagAllowedDeviation", "10");
    }

    private DiagnosisReport diagnosis() throws Exception {
        return (DiagnosisReport) mvc.perform(diagnosisForm(get("/analytics").param("run", "diagnosis")))
            .andExpect(status().isOk()).andExpect(model().hasNoErrors())
            .andExpect(content().string(containsString("선택 기계 점검으로 전환")))
            .andReturn().getModelAndView().getModel().get("diagnosisReport");
    }

    private InspectionOutcome inspect(MockHttpServletRequestBuilder request) throws Exception {
        var result = mvc.perform(request).andExpect(status().is3xxRedirection()).andReturn();
        mvc.perform(diagnosisForm(get("/analytics").param("run", "diagnosis")).flashAttrs(result.getFlashMap()))
            .andExpect(content().string(containsString("조건 미충족으로 건너뜀")));
        return (InspectionOutcome) result.getFlashMap().get("inspectionOutcome");
    }

    private DiagnosisRow row(DiagnosisReport report, String machineId) {
        return report.rows().stream().filter(row -> row.machineId().equals(machineId)).findFirst().orElseThrow();
    }

    private String machineStatus(int id) {
        return jdbc.queryForObject("SELECT 현재상태 FROM 기계 WHERE 기계ID = ?", String.class, id);
    }

    private void store(int id, String name, String region) {
        jdbc.update("""
            INSERT INTO 매장 (매장ID, 매장명, 상세주소, 지역명, 오픈시간, 마감시간, 담당자ID)
            VALUES (?, ?, ?, ?, '10:00', '22:00', 1)
            """, id, name, "분석 fixture 주소 " + id, region);
    }

    private void machine(int id, int store, String name, String type, int price, Number target) {
        jdbc.update("""
            INSERT INTO 기계 (기계ID, 매장ID, 기계이름, 기계종류, 이용가격, 목표성공률)
            VALUES (?, ?, ?, ?, ?, ?)
            """, id, store, name, type, price, new SqlParameterValue(Types.NUMERIC, target));
    }

    private void stock(int machine, int product, int amount) {
        jdbc.update("INSERT INTO 재고 (기계ID, 상품ID, 수량) VALUES (?, ?, ?)", machine, product, amount);
    }

    private void play(int machine, int product, String result, int amount) {
        playAt(machine, product, result, amount, DAY + " 23:59:59");
    }

    private void playAt(int machine, int product, String result, int amount, String time) {
        jdbc.update("""
            INSERT INTO 플레이기록 (기록ID, 기계ID, 상품ID, 결과상태, 실제지불금액, 플레이일시)
            VALUES (seq_play_id.NEXTVAL, ?, ?, ?, ?, TO_DATE(?, 'YYYY-MM-DD HH24:MI:SS'))
            """, machine, product, result, amount, time);
    }
}
