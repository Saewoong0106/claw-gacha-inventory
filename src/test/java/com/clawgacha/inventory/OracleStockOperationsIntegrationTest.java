package com.clawgacha.inventory;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.clawgacha.inventory.InventoryService.Confirmation;
import com.clawgacha.inventory.InventoryService.DraftChange;
import com.clawgacha.inventory.InventoryService.DraftSave;
import com.clawgacha.inventory.InventoryService.RestockResult;
import com.clawgacha.inventory.InventoryService.Stock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("oracle")
@EnabledIfEnvironmentVariable(named = "CLAW_GACHA_DB_URL", matches = ".+")
class OracleStockOperationsIntegrationTest {
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private InventoryService inventory;

    @Test
    void combinesStockFiltersAndUsesLiteralSubstringSearch() throws Exception {
        mvc.perform(get("/inventory").param("storeId", "1").param("machineId", "101")
                .param("productName", "인형").param("maxQuantity", "0").param("belowSafetyStock", "true")
                .param("sort", "updatedDesc"))
            .andExpect(status().isOk())
            .andExpect(quantities(0))
            .andExpect(content().string(not(containsString("예시 데이터입니다."))));
        mvc.perform(get("/inventory").param("maxQuantity", "").param("sort", "quantityDesc"))
            .andExpect(quantities(10, 4, 0));
        mvc.perform(get("/inventory").param("productName", "%_")).andExpect(quantities());
        mvc.perform(get("/inventory").param("sort", "r.수량 DESC"))
            .andExpect(model().attributeHasFieldErrors("search", "sort"));
    }

    @Test
    @Transactional
    void storesMasterDataAndShowsPlacementAndMachineTypeChanges() throws Exception {
        String manager = "신".repeat(20);
        saveMaster(post("/master-data").param("section", "manager").param("name", manager));
        String managerId = id("SELECT 담당자ID FROM 담당자 WHERE 담당자이름 = ?", manager);
        saveMaster(post("/master-data").param("section", "supplier").param("name", "연동 공급업체")
            .param("phone", "051-0100").param("address", "공급 주소"));
        String supplierId = id("SELECT 업체ID FROM 공급업체 WHERE 업체명 = ?", "연동 공급업체");
        saveMaster(post("/master-data").param("section", "contact").param("managerId", managerId)
            .param("phone", "010-1234-0000"));
        saveMaster(post("/master-data").param("section", "contact").param("edit", managerId + "-010-1234-0000")
            .param("managerId", managerId).param("phone", "010-1234-0001"));
        assertThat(id("SELECT 담당자ID FROM 담당자연락처 WHERE 담당자연락처 = ?", "010-1234-0001")).isEqualTo(managerId);
        saveMaster(post("/master-data").param("section", "store").param("name", "연동 매장")
            .param("managerId", managerId).param("address", "연동 매장 주소").param("region", "부산")
            .param("opensAt", "10:30").param("closesAt", "21:30"));
        String storeId = id("SELECT 매장ID FROM 매장 WHERE 매장명 = ?", "연동 매장");
        saveMaster(machine(storeId, "인형뽑기", "25.50", "1000"));
        String machineId = id("SELECT 기계ID FROM 기계 WHERE 기계이름 = ?", "연동 기계");

        mvc.perform(machine(storeId, "인형뽑기", "25.5", "01000").param("edit", machineId))
            .andExpect(status().isOk()).andExpect(model().attribute("saveMessage", "변경된 항목이 없습니다."));
        saveMaster(machine(storeId, "가챠", "25.50", "2500").param("edit", machineId));
        assertThat(jdbc.queryForMap("SELECT 기계종류, 이용가격, 목표성공률 FROM 기계 WHERE 기계ID = ?",
            Long.parseLong(machineId))).containsEntry("기계종류", "가챠").containsEntry("목표성공률", null);
        assertThat(jdbc.queryForObject("SELECT 이용가격 FROM 기계 WHERE 기계ID = ?", Integer.class, Long.parseLong(machineId)))
            .isEqualTo(2500);

        saveMaster(post("/master-data").param("section", "product").param("name", "연동 상품")
            .param("productType", "인형").param("supplierId", supplierId))
            .andExpect(content().string(containsString("<td>미배치</td>")))
            .andExpect(content().string(containsString("<td>배치됨</td>")));
        mvc.perform(get("/master-data").param("section", "machine").param("edit", machineId))
            .andExpect(content().string(containsString("연동 기계")))
            .andExpect(content().string(containsString("해당 없음")));
    }

    @Test
    @Transactional
    void savesAndEditsDraftThenShowsProcedureOutputAndHistory() throws Exception {
        String request = saveDraft(line(line(draftPost("101", null), 0, "201", "-9", "차감"),
            1, "202", "1", "보충")).requestId();
        DraftSave changed = saveDraft(line(line(draftPost("101", request), 0, "201", "-10", "차감"),
            1, "202", "1", "사유 수정"));
        assertThat(changed.changedCount()).isEqualTo(2);
        assertThat(saveDraft(line(draftPost("101", request), 0, "201", "-10", "차감")).changedCount()).isZero();

        // Submitted edits at confirmation do not change the persisted deltas.
        Confirmation applied = confirm(line(confirmPost("101", request), 0, "201", "9", "미저장"));
        assertThat(applied.appliedCount()).isEqualTo(2);
        assertThat(applied.machineStatus()).isEqualTo("운영");
        assertThat(applied.lines()).extracting(InventoryService.AppliedLine::transition)
            .containsExactly("품절", "초기입고");
        assertThat(applied.lines().get(0).beforeQuantity()).isEqualTo(BigInteger.TEN);
        assertThat(applied.lines().get(0).afterQuantity()).isEqualTo(BigInteger.ZERO);
        assertThat(quantity(101, 202)).isEqualTo(1);
        mvc.perform(line(draftPost("101", request), 0, "201", "3", "확정 후 수정"))
            .andExpect(model().attributeHasFieldErrors("draft", "draftRequestId"));

        String drain = saveDraft(line(draftPost("101", null), 0, "202", "-1", "마지막 상품 차감")).requestId();
        assertThat(confirm(confirmPost("101", drain)).machineStatus()).isEqualTo("점검");
        String replenish = saveDraft(line(draftPost("101", null), 0, "201", "2", "품절 해소")).requestId();
        Confirmation replenished = confirm(confirmPost("101", replenish));
        assertThat(replenished.machineStatus()).isEqualTo("운영");
        assertThat(replenished.lines().get(0).transition()).isEqualTo("재입고");
        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*) FROM 재고상태이력
            WHERE 기계ID = 101 AND 상품ID = 201 AND 구분 = '재입고' AND 연결품절ID IS NOT NULL
            """, Integer.class)).isEqualTo(1);
    }

    @Test
    @Transactional
    void shortageLeavesTheWholeRequestOpenAndPreservesTheSubmittedForm() throws Exception {
        String request = saveDraft(line(line(draftPost("101", null), 0, "201", "3", "입고"),
            1, "202", "-1", "차감")).requestId();
        mvc.perform(line(confirmPost("101", request).param("maxQuantity", "0"), 0, "202", "+9", "보존할 사유"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("재고 부족")))
            .andExpect(content().string(containsString("name=\"lines[0].delta\" value=\"+9\"")))
            .andExpect(content().string(containsString("name=\"lines[0].reason\" value=\"보존할 사유\"")))
            .andExpect(quantities(0));
        assertThat(quantity(101, 201)).isEqualTo(10);
        assertThat(quantity(101, 202)).isZero();
        assertThat(inventory.findDraft(request)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM 재고조정상세 WHERE 변경후수량 IS NOT NULL",
            Integer.class)).isZero();
    }

    @Test
    @Transactional
    void generatesOnlyPositiveRecommendationsForMachinesWithoutOpenDrafts() throws Exception {
        saveDraft(line(draftPost("101", null), 0, "201", "1", "수동 초안이 있는 기계"));
        play(1, "성공");
        play(2, "실패");
        play(10, "성공");
        RestockResult result = restock();
        assertThat(result.requestCount()).isEqualTo(1);
        assertThat(result.itemCount()).isEqualTo(1);
        String request = result.drafts().stream().filter(draft -> draft.getType().equals("자동보충")).findFirst().orElseThrow().getId();
        assertThat(inventory.findDraft(request).getMachine().getId()).isEqualTo("102");
        assertThat(inventory.findDraft(request).findLine("201").getDelta()).isEqualTo(BigInteger.valueOf(8));
        assertThat(restock().requestCount()).isZero();
    }

    @Test
    @Transactional
    void opensAndSavesTheLastPageOfALargeDraft() throws Exception {
        jdbc.update("""
            INSERT INTO 상품 (상품ID, 상품명, 상품종류, 업체ID)
            SELECT seq_product_id.NEXTVAL, name, '키링', 1
            FROM (SELECT '페이지 테스트 ' || LEVEL AS name FROM dual CONNECT BY LEVEL <= 255)
            """);
        jdbc.update("""
            INSERT INTO 재고 (기계ID, 상품ID, 수량)
            SELECT 101, 상품ID, 0 FROM 상품 WHERE 상품명 LIKE '페이지 테스트 %'
            """);
        mvc.perform(get("/inventory").param("draftMachineId", "101").param("productName", "없는 상품"))
            .andExpect(status().isOk()).andExpect(model().attribute("draftPageCount", 2))
            .andExpect(content().string(containsString("다음 품목")))
            .andExpect(content().string(not(containsString("lines[256].productId"))));
        InventoryForms.Draft draft = (InventoryForms.Draft) mvc.perform(get("/inventory")
                .param("draftMachineId", "101").param("draftPage", "2").param("productName", "없는 상품"))
            .andExpect(status().isOk()).andReturn().getModelAndView().getModel().get("draft");
        assertThat(draft.getLines()).hasSize(1);
        String productId = draft.getLines().get(0).getProductId();
        String request = saveDraft(line(draftPost("101", null).param("draftPage", "2"), 0, productId, "1", "다음 페이지"))
            .requestId();
        assertThat(inventory.findDraft(request).findLine(productId).getDelta()).isEqualTo(BigInteger.ONE);
    }

    @Test
    void simultaneousRestockRequestsCreateOneDraftForTheMachine() throws Exception {
        Long storeId = jdbc.queryForObject("SELECT seq_store_id.NEXTVAL FROM dual", Long.class);
        Long machineId = jdbc.queryForObject("SELECT seq_machine_id.NEXTVAL FROM dual", Long.class);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            jdbc.update("""
                INSERT INTO 매장 (매장ID, 매장명, 상세주소, 지역명, 오픈시간, 마감시간, 담당자ID)
                VALUES (?, '동시 보충 시험', '동시 보충 시험 주소', '부산', '10:00', '20:00', 1)
                """, storeId);
            jdbc.update("""
                INSERT INTO 기계 (기계ID, 이용가격, 기계이름, 기계종류, 매장ID)
                VALUES (?, 1000, '동시 보충 시험 기계', '가챠', ?)
                """, machineId, storeId);
            jdbc.update("INSERT INTO 재고 (기계ID, 상품ID, 수량) VALUES (?, 201, 0)", machineId);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<RestockResult>> results = List.of(
                executor.submit(() -> {
                    start.await();
                    return inventory.generateRestock(storeId.toString(), BigInteger.valueOf(7), BigInteger.valueOf(7));
                }),
                executor.submit(() -> {
                    start.await();
                    return inventory.generateRestock(storeId.toString(), BigInteger.valueOf(7), BigInteger.valueOf(7));
                }));
            start.countDown();
            assertThat(List.of(results.get(0).get(20, TimeUnit.SECONDS).requestCount(),
                results.get(1).get(20, TimeUnit.SECONDS).requestCount())).containsExactlyInAnyOrder(0, 1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM 재고조정요청 WHERE 기계ID = ?", Integer.class, machineId))
                .isEqualTo(1);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(20, TimeUnit.SECONDS);
            jdbc.update("""
                DELETE FROM 재고조정상세 WHERE 요청ID IN (SELECT 요청ID FROM 재고조정요청 WHERE 기계ID = ?)
                """, machineId);
            jdbc.update("DELETE FROM 재고조정요청 WHERE 기계ID = ?", machineId);
            jdbc.update("DELETE FROM 재고 WHERE 기계ID = ?", machineId);
            jdbc.update("DELETE FROM 기계 WHERE 기계ID = ?", machineId);
            jdbc.update("DELETE FROM 매장 WHERE 매장ID = ?", storeId);
        }
    }

    @Test
    void rollsBackAHeaderAndValidLineWhenAnotherLineFailsInJdbcBatch() {
        int requestsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM 재고조정요청", Integer.class);
        int linesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM 재고조정상세", Integer.class);
        assertThatThrownBy(() -> inventory.saveDraft("101", null, List.of(
            new DraftChange("201", BigInteger.ONE, "배치 첫 행"),
            new DraftChange("202", BigInteger.ONE, "초".repeat(201)))))
            .isInstanceOf(DataAccessException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM 재고조정요청", Integer.class)).isEqualTo(requestsBefore);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM 재고조정상세", Integer.class)).isEqualTo(linesBefore);
    }

    private ResultActions saveMaster(MockHttpServletRequestBuilder form) throws Exception {
        return mvc.perform(form).andExpect(status().isOk())
            .andExpect(model().attribute("saveMessage", "기본 정보를 저장했습니다."));
    }

    private MockHttpServletRequestBuilder machine(String storeId, String type, String rate, String price) {
        return post("/master-data").param("section", "machine").param("name", "연동 기계")
            .param("storeId", storeId).param("machineType", type).param("status", "운영")
            .param("targetWinRate", rate).param("price", price);
    }

    private String id(String sql, String key) {
        return jdbc.queryForObject(sql, Long.class, key).toString();
    }

    private int quantity(int machineId, int productId) {
        return jdbc.queryForObject("SELECT 수량 FROM 재고 WHERE 기계ID = ? AND 상품ID = ?",
            Integer.class, machineId, productId);
    }

    private void play(int daysAgo, String result) {
        jdbc.update("""
            INSERT INTO 플레이기록 (기록ID, 결과상태, 실제지불금액, 플레이일시, 기계ID, 상품ID)
            VALUES (seq_play_id.NEXTVAL, ?, 1000, SYSDATE - ?, 102, 201)
            """, result, daysAgo);
    }

    private RestockResult restock() throws Exception {
        return (RestockResult) mvc.perform(post("/inventory/restock")
                .param("restockStoreId", "1").param("analysisDays", "7").param("targetDays", "70"))
            .andExpect(status().isOk()).andExpect(model().hasNoErrors())
            .andExpect(content().string(containsString("생성 품목 수")))
            .andReturn().getModelAndView().getModel().get("restockResult");
    }

    private MockHttpServletRequestBuilder draftPost(String machine, String request) {
        MockHttpServletRequestBuilder form = post("/inventory/draft").param("draftMachineId", machine);
        return request == null ? form : form.param("draftRequestId", request);
    }

    private MockHttpServletRequestBuilder confirmPost(String machine, String request) {
        return post("/inventory/confirm").param("draftMachineId", machine).param("draftRequestId", request);
    }

    private MockHttpServletRequestBuilder line(MockHttpServletRequestBuilder form, int index, String product,
                                               String delta, String reason) {
        String field = "lines[" + index + "].";
        return form.param(field + "productId", product).param(field + "delta", delta).param(field + "reason", reason);
    }

    private DraftSave saveDraft(MockHttpServletRequestBuilder form) throws Exception {
        return (DraftSave) mvc.perform(form).andExpect(status().isOk()).andExpect(model().hasNoErrors())
            .andExpect(content().string(containsString("변경 품목 ")))
            .andReturn().getModelAndView().getModel().get("draftSave");
    }

    private Confirmation confirm(MockHttpServletRequestBuilder form) throws Exception {
        return (Confirmation) mvc.perform(form).andExpect(status().isOk()).andExpect(model().hasNoErrors())
            .andExpect(content().string(containsString("확정 후 기계 상태")))
            .andReturn().getModelAndView().getModel().get("confirmation");
    }

    private ResultMatcher quantities(int... expected) {
        return result -> {
            List<?> rows = (List<?>) result.getModelAndView().getModel().get("rows");
            assertThat(rows.stream().map(Stock.class::cast).map(Stock::getQuantity))
                .containsExactly(Arrays.stream(expected).mapToObj(BigInteger::valueOf).toArray(BigInteger[]::new));
        };
    }
}
