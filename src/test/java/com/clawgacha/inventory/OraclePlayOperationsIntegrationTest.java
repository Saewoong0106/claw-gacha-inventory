package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.clawgacha.inventory.PlayService.AffectedStock;
import com.clawgacha.inventory.PlayService.CorrectionOutcome;
import com.clawgacha.inventory.PlayService.CreatedPlay;
import com.clawgacha.inventory.PlayService.PlayRecord;

import static org.assertj.core.api.Assertions.assertThat;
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
@Transactional
class OraclePlayOperationsIntegrationTest {
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void registersSuccessAndFailureAndIncludesPlaysAtTheEndOfTheDay() throws Exception {
        putOneRabbitInStock();
        CreatedPlay success = register("101", "202", "성공", "2026-11-26T23:59:59", "1");
        CreatedPlay failure = register("101", "202", "실패", "2026-11-26T22:00", "0.50");
        register("101", "202", "실패", "2026-11-27T00:00", "0");
        assertThat(success.afterQuantity()).isEqualTo(BigInteger.ZERO);
        assertThat(success.stockTransition()).isEqualTo("품절");
        assertThat(failure.afterQuantity()).isEqualTo(BigInteger.ZERO);
        assertThat(failure.stockTransition()).isEqualTo("변동 없음");
        assertThat(quantity(201)).isEqualTo(10);
        assertVersion(failure.playId(), 1, "실패", 202);

        mvc.perform(get("/plays").param("storeId", "1").param("machineId", "101")
                .param("startDate", "2026-11-26").param("endDate", "2026-11-26"))
            .andExpect(status().isOk())
            .andExpect(playIds(success.playId(), failure.playId()))
            .andExpect(content().string(containsString("0.5원")))
            .andExpect(content().string(not(containsString("예시 데이터로"))));
        mvc.perform(get("/plays").param("resultStatus", "성공").param("startDate", "2026-11-26")
                .param("endDate", "2026-11-26"))
            .andExpect(playIds(success.playId()));
    }

    @Test
    void correctsBothResultsAndTheAwardedProductAndShowsStockTransitions() throws Exception {
        putOneRabbitInStock();
        String play = register("101", "201", "성공", "2026-11-26T17:00", "1000").playId();

        CorrectionOutcome removed = correct(play, "1", "실패", "201", "당첨 취소");
        assertThat(removed.newVersion()).isEqualTo(2);
        assertThat(removed.stocks()).extracting(AffectedStock::currentQuantity).containsExactly(BigInteger.TEN);
        assertVersion(play, 2, "실패", 201);

        CorrectionOutcome restored = correct(play, "2", "성공", "201", "누락 당첨 반영");
        assertThat(restored.newVersion()).isEqualTo(3);
        assertThat(quantity(201)).isEqualTo(9);
        assertVersion(play, 3, "성공", 201);

        MvcResult replacement = mvc.perform(correction(play, "3", "성공", "202", "지급 상품 변경"))
            .andExpect(status().is3xxRedirection()).andReturn();
        var outcome = (CorrectionOutcome) replacement.getFlashMap().get("correctionOutcome");
        assertThat(outcome.newVersion()).isEqualTo(4);
        assertThat(outcome.stocks()).extracting(AffectedStock::currentQuantity)
            .containsExactly(BigInteger.TEN, BigInteger.ZERO);
        assertThat(outcome.stocks()).extracting(AffectedStock::stockTransition).containsExactly("변동 없음", "품절");
        assertVersion(play, 4, "성공", 202);
        mvc.perform(get("/plays").param("edit", play).flashAttrs(replacement.getFlashMap()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("갱신 버전 4")))
            .andExpect(content().string(containsString("지급 상품 변경")))
            .andExpect(content().string(containsString("<td>품절</td>")));

        CorrectionOutcome replenished = correct(play, "4", "실패", "202", "지급 취소");
        assertThat(replenished.stocks()).extracting(AffectedStock::stockTransition).containsExactly("재입고");
        assertThat(quantity(202)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*) FROM 재고상태이력
            WHERE 기계ID = 101 AND 상품ID = 202 AND 구분 = '재입고' AND 연결품절ID IS NOT NULL
            """, Integer.class)).isEqualTo(1);
        assertThat(correctionCount(play)).isEqualTo(4);
    }

    @Test
    void rejectsTheSecondSubmissionOfTheSameVersionAndOffersToReload() throws Exception {
        String play = register("101", "201", "실패", "2026-11-26T14:00", "1000").playId();
        mvc.perform(get("/plays").param("edit", play))
            .andExpect(content().string(containsString("조회 버전 1")));
        correct(play, "1", "성공", "201", "첫 정정");
        mvc.perform(correction(play, "1", "실패", "201", "충돌한 입력"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("versionConflict", true))
            .andExpect(content().string(containsString("현재 버전 2")))
            .andExpect(content().string(containsString("최신 기록 다시 조회")))
            .andExpect(content().string(containsString("충돌한 입력")));
        assertVersion(play, 2, "성공", 201);
        assertThat(quantity(201)).isEqualTo(9);
        assertThat(correctionCount(play)).isEqualTo(1);
        mvc.perform(get("/plays").param("edit", play))
            .andExpect(content().string(containsString("조회 버전 2")));
    }

    @Test
    void rejectsNoOpEmptyReasonAndShortageAndPreservesStockAndHistory() throws Exception {
        String play = register("101", "202", "실패", "2026-11-26T13:00", "1000").playId();
        int history = jdbc.queryForObject("SELECT COUNT(*) FROM 재고상태이력 WHERE 기계ID = 101", Integer.class);
        mvc.perform(correction(play, "1", "실패", "202", "변경 없음"))
            .andExpect(content().string(containsString("변경할 결과 또는 상품")));
        mvc.perform(correction(play, "1", "성공", "202", " "))
            .andExpect(model().attributeHasFieldErrors("correction", "reason"));
        mvc.perform(correction(play, "1", "성공", "999", "미배치 상품"))
            .andExpect(model().attributeHasFieldErrors("correction", "newProductId"));
        mvc.perform(correction(play, "1", "성공", "202", "부족 시 보존할 사유").param("resultStatus", "실패"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("지급할 재고가 부족하여 정정이 취소되었습니다.")))
            .andExpect(content().string(containsString("부족 시 보존할 사유")))
            .andExpect(content().string(containsString("name=\"resultStatus\" value=\"실패\"")));
        assertVersion(play, 1, "실패", 202);
        assertThat(quantity(202)).isZero();
        assertThat(correctionCount(play)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM 재고상태이력 WHERE 기계ID = 101", Integer.class))
            .isEqualTo(history);
    }

    @Test
    void rejectsInvalidRegistrationAndRollsBackAWinningPlayWhenThereIsNoStock() throws Exception {
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM 플레이기록", Integer.class);
        mvc.perform(registration("102", "202", "실패", "2026-11-26T15:00", "500"))
            .andExpect(model().attributeHasFieldErrors("createPlay", "createProductId"));
        mvc.perform(registration("101", "201", "실패", "2026-02-30T15:00", "-1"))
            .andExpect(model().attributeHasFieldErrors("createPlay", "playedAt", "paidAmount"));
        jdbc.update("UPDATE 기계 SET 현재상태 = '점검' WHERE 기계ID = 102");
        mvc.perform(registration("102", "201", "실패", "2026-11-26T15:00", "500"))
            .andExpect(model().attributeHasFieldErrors("createPlay", "createMachineId"));
        mvc.perform(registration("101", "202", "성공", "2026-11-26T15:00", "500"))
            .andExpect(content().string(containsString("지급할 재고가 부족합니다.")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM 플레이기록", Integer.class)).isEqualTo(before);
        assertThat(quantity(202)).isZero();
    }

    private void putOneRabbitInStock() {
        jdbc.update("UPDATE 재고 SET 수량 = 1 WHERE 기계ID = 101 AND 상품ID = 202");
    }

    private int quantity(int productId) {
        return jdbc.queryForObject("SELECT 수량 FROM 재고 WHERE 기계ID = 101 AND 상품ID = ?", Integer.class, productId);
    }

    private int correctionCount(String playId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM 정정이력 WHERE 기록ID = ?", Integer.class, new BigDecimal(playId));
    }

    private void assertVersion(String playId, int version, String result, int product) {
        RecordState actual = jdbc.queryForObject("""
            SELECT 정정버전, 결과상태, 상품ID FROM 플레이기록 WHERE 기록ID = ?
            """, (row, i) -> new RecordState(row.getInt(1), row.getString(2), row.getInt(3)), new BigDecimal(playId));
        assertThat(actual).isEqualTo(new RecordState(version, result, product));
    }

    private record RecordState(int version, String result, int product) {
    }

    private CreatedPlay register(String machine, String product, String result, String time, String amount) throws Exception {
        return (CreatedPlay) mvc.perform(registration(machine, product, result, time, amount))
            .andExpect(status().is3xxRedirection()).andReturn().getFlashMap().get("createdPlay");
    }

    private CorrectionOutcome correct(String play, String version, String result, String product, String reason) throws Exception {
        return (CorrectionOutcome) mvc.perform(correction(play, version, result, product, reason))
            .andExpect(status().is3xxRedirection()).andReturn().getFlashMap().get("correctionOutcome");
    }

    private MockHttpServletRequestBuilder registration(String machine, String product, String result, String time, String amount) {
        return post("/plays/register").param("createStoreId", "1").param("createMachineId", machine)
            .param("createProductId", product).param("createResult", result).param("playedAt", time).param("paidAmount", amount);
    }

    private MockHttpServletRequestBuilder correction(String play, String version, String result, String product, String reason) {
        return post("/plays/correct").param("playId", play).param("expectedVersion", version)
            .param("newResult", result).param("newProductId", product).param("reason", reason);
    }

    private ResultMatcher playIds(String... ids) {
        return response -> {
            var plays = (List<?>) response.getModelAndView().getModel().get("plays");
            assertThat(plays.stream().map(PlayRecord.class::cast).map(PlayRecord::id)).containsExactly(ids);
        };
    }
}
