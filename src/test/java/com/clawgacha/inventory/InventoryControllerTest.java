package com.clawgacha.inventory;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class InventoryControllerTest {
    @Autowired
    private MockMvc mvc;

    @Test
    void searchDistinguishesBlankMaximumFromZero() throws Exception {
        mvc.perform(get("/inventory").param("maxQuantity", ""))
            .andExpect(status().isOk())
            .andExpect(stockQuantities(0, 4, 6, 10));
        mvc.perform(get("/inventory").param("maxQuantity", "0"))
            .andExpect(status().isOk())
            .andExpect(stockQuantities(0))
            .andExpect(content().string(containsString("value=\"0\"")))
            .andExpect(content().string(containsString("<td>품절</td>")));
    }

    @Test
    void combinesStoreMachineProductMaximumSafetyAndSorting() throws Exception {
        mvc.perform(get("/inventory").param("storeId", "1").param("machineId", "101")
                .param("productName", "키링").param("maxQuantity", "10").param("sort", "quantityDesc"))
            .andExpect(status().isOk())
            .andExpect(stockQuantities(10, 0))
            .andExpect(content().string(containsString("2026-11-30 10:00")));
        mvc.perform(get("/inventory").param("belowSafetyStock", "true").param("sort", "updatedDesc"))
            .andExpect(status().isOk())
            .andExpect(stockQuantities(0, 4))
            .andExpect(content().string(containsString("checked=\"checked\"")));
    }

    @Test
    void rejectsUnrelatedMachineOrUnsupportedSort() throws Exception {
        mvc.perform(get("/inventory").param("storeId", "2").param("machineId", "101").param("sort", "other"))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("search", "machineId", "sort"))
            .andExpect(model().attribute("rows", hasSize(0)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1.5", "abc"})
    void rejectsInvalidMaximumAndPreservesInput(String maximum) throws Exception {
        mvc.perform(get("/inventory").param("maxQuantity", maximum).param("productName", "키링"))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("search", "maxQuantity"))
            .andExpect(content().string(containsString("value=\"" + maximum + "\"")))
            .andExpect(content().string(containsString("value=\"키링\"")));
    }

    @Test
    void showsAnErrorForInvalidSafetyStockFilter() throws Exception {
        mvc.perform(get("/inventory").param("belowSafetyStock", "maybe").param("maxQuantity", "0"))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("search", "belowSafetyStock"))
            .andExpect(content().string(containsString("안전재고 미달 조건을 다시 선택하세요.")))
            .andExpect(content().string(containsString("name=\"maxQuantity\" value=\"0\"")));
    }

    @Test
    void opensOnlySelectedMachinePlacementsAndSavedDraft() throws Exception {
        mvc.perform(get("/inventory").param("draftMachineId", "102"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("가챠 B · 새 초안")))
            .andExpect(content().string(containsString("name=\"lines[0].productId\" value=\"201\"")))
            .andExpect(content().string(not(containsString("name=\"lines[1].productId\""))));
        mvc.perform(get("/inventory").param("draftRequestId", "1001"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("인형뽑기 A · 저장된 예시 #1001")))
            .andExpect(content().string(containsString("<td>주말 운영분 보충</td>")))
            .andExpect(content().string(containsString("name=\"lines[0].delta\" value=\"2\"")))
            .andExpect(content().string(containsString("저장된 초안 확정 확인")));
    }

    @Test
    void rejectsZeroAndBlankReasonAndKeepsSearchAndSubmittedValues() throws Exception {
        mvc.perform(line(post("/inventory/draft").param("draftMachineId", "101")
                .param("storeId", "1").param("maxQuantity", "0").param("productName", "토끼"),
                0, "202", "0", "  "))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("draft", "lines[0].delta", "lines[0].reason"))
            .andExpect(stockQuantities(0))
            .andExpect(content().string(containsString("name=\"lines[0].delta\" value=\"0\"")))
            .andExpect(content().string(containsString("name=\"lines[0].reason\" value=\"  \"")))
            .andExpect(content().string(containsString("name=\"productName\" value=\"토끼\"")));
    }

    @Test
    void rejectsDuplicateAndOtherMachineProduct() throws Exception {
        MockHttpServletRequestBuilder form = post("/inventory/draft").param("draftMachineId", "101");
        line(form, 0, "201", "+1", "보충");
        line(form, 1, "201", "-1", "중복");
        line(form, 2, "203", "-1", "타 기계");
        mvc.perform(form)
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("draft", "lines[1].productId", "lines[2].productId"))
            .andExpect(content().string(containsString("같은 상품을 두 번 입력할 수 없습니다.")))
            .andExpect(content().string(containsString("선택한 기계에 배치된 상품만 입력할 수 있습니다.")));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void rendersErrorsWhenProductIdIsMissingOrRowIndexIsSkipped(int row) throws Exception {
        String field = "lines[" + row + "].";
        MockHttpServletRequestBuilder form = post("/inventory/draft").param("draftMachineId", "101")
            .param("maxQuantity", "0").param(field + "delta", "2").param(field + "reason", "보존할 입력");
        if (row == 1) {
            form.param(field + "productId", "201");
        }
        mvc.perform(form)
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("draft", "lines[0].productId"))
            .andExpect(content().string(containsString("상품 ID 없음")))
            .andExpect(content().string(containsString("선택한 기계에 배치된 상품만 입력할 수 있습니다.")))
            .andExpect(content().string(containsString("name=\"" + field + "reason\" value=\"보존할 입력\"")))
            .andExpect(stockQuantities(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/inventory/draft", "/inventory/confirm"})
    void rejectsOutOfRangeRowOnBothDraftActions(String path) throws Exception {
        MockHttpServletRequestBuilder form = post(path).param("draftMachineId", "101")
            .param("draftRequestId", "1001").param("maxQuantity", "0");
        line(form, 0, "201", "2", "보존할 입력");
        line(form, 256, "202", "-1", "범위 초과");
        mvc.perform(form)
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("draft", "lines"))
            .andExpect(model().attributeDoesNotExist("changes", "confirmationError"))
            .andExpect(content().string(containsString("한 번에 최대 256행까지 입력할 수 있습니다.")))
            .andExpect(content().string(containsString("name=\"lines[0].reason\" value=\"보존할 입력\"")))
            .andExpect(stockQuantities(0));
    }

    @Test
    void requiresAtLeastOneLineForANewDraft() throws Exception {
        MockHttpServletRequestBuilder form = post("/inventory/draft").param("draftMachineId", "101");
        line(form, 0, "201", "", "");
        line(form, 1, "202", "", " ");
        mvc.perform(form)
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("draft", "lines"))
            .andExpect(model().attributeDoesNotExist("changes"))
            .andExpect(content().string(containsString("신규 초안에 조정 품목을 한 개 이상 입력하세요.")));
    }

    @Test
    void unchangedSavedDraftRemainsAValidNoOp() throws Exception {
        MockHttpServletRequestBuilder form = post("/inventory/draft")
            .param("draftMachineId", "101").param("draftRequestId", "1001");
        line(form, 0, "201", "2", "주말 운영분 보충");
        line(form, 1, "202", "-1", "파손 상품 차감");
        mvc.perform(form)
            .andExpect(status().isOk())
            .andExpect(model().hasNoErrors())
            .andExpect(model().attribute("changes", List.of()))
            .andExpect(content().string(containsString("저장 대상 0행을 확인했습니다.")));
    }

    @Test
    void onlyChangedRowsAreCandidatesAndNoPreviewRowsAreWritten() throws Exception {
        MockHttpServletRequestBuilder form = post("/inventory/draft")
            .param("draftMachineId", "101").param("draftRequestId", "1001");
        line(form, 0, "201", "+2", "주말 운영분 보충");
        line(form, 1, "202", "-2", "파손 상품 차감");
        mvc.perform(form)
            .andExpect(status().isOk())
            .andExpect(model().hasNoErrors())
            .andExpect(draftChange("202", -2, "파손 상품 차감"))
            .andExpect(content().string(containsString("저장 대상 1행을 확인했습니다. 초안은 저장되지 않았습니다.")));
        mvc.perform(get("/inventory").param("draftRequestId", "1001"))
            .andExpect(content().string(containsString("name=\"lines[1].delta\" value=\"-1\"")));
    }

    @Test
    void acceptsSignedQuantityChangesAndSkipsBlankNewRows() throws Exception {
        MockHttpServletRequestBuilder form = post("/inventory/draft").param("draftMachineId", "101");
        line(form, 0, "201", "+3", "보충");
        line(form, 1, "202", "", "");
        mvc.perform(form)
            .andExpect(status().isOk())
            .andExpect(model().hasNoErrors())
            .andExpect(draftChange("201", 3, "보충"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-3", "2.5", "abc"})
    void rejectsInvalidRestockDaysAndPreservesSearch(String invalid) throws Exception {
        mvc.perform(post("/inventory/restock").param("restockStoreId", "1")
                .param("analysisDays", invalid).param("targetDays", invalid).param("maxQuantity", "0"))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("restock", "analysisDays", "targetDays"))
            .andExpect(stockQuantities(0))
            .andExpect(content().string(containsString("일수는 양의 정수로 입력하세요.")))
            .andExpect(content().string(containsString("name=\"targetDays\" value=\"" + invalid + "\"")));
    }

    @Test
    void validRestockInputShowsResultAreaWithoutGeneratingRequests() throws Exception {
        mvc.perform(post("/inventory/restock").param("restockStoreId", "1")
                .param("analysisDays", "14").param("targetDays", "7"))
            .andExpect(status().isOk())
            .andExpect(model().hasNoErrors())
            .andExpect(content().string(containsString("보충 요청은 생성되지 않았습니다.")))
            .andExpect(content().string(containsString("생성 요청 건수")))
            .andExpect(content().string(containsString("생성 품목 수")))
            .andExpect(content().string(containsString("갱신된 초안 목록")));
    }

    @Test
    void requiresSavedDraftForConfirmation() throws Exception {
        mvc.perform(post("/inventory/confirm").param("draftMachineId", "101"))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("draft", "draftRequestId"))
            .andExpect(content().string(containsString("저장된 초안을 먼저 선택하세요.")));
    }

    @Test
    void rejectsDraftRequestThatBelongsToAnotherMachine() throws Exception {
        mvc.perform(post("/inventory/confirm").param("draftMachineId", "102").param("draftRequestId", "1001"))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("draft", "draftRequestId"))
            .andExpect(content().string(containsString("선택한 기계의 저장된 초안을 사용하세요.")))
            .andExpect(content().string(not(containsString("예시 재고 부족"))));
    }

    @Test
    void exampleShortagePreservesSubmittedEditsAndFiltersWithoutConfirming() throws Exception {
        MockHttpServletRequestBuilder form = post("/inventory/confirm")
            .param("draftMachineId", "101").param("draftRequestId", "1001").param("maxQuantity", "0");
        line(form, 0, "202", "+9", "미저장 편집");
        mvc.perform(form)
            .andExpect(status().isOk())
            .andExpect(stockQuantities(0))
            .andExpect(content().string(containsString("예시 재고 부족")))
            .andExpect(content().string(containsString("name=\"lines[0].delta\" value=\"+9\"")))
            .andExpect(content().string(containsString("name=\"lines[0].reason\" value=\"미저장 편집\"")))
            .andExpect(content().string(containsString("확정된 내역이 없습니다.")))
            .andExpect(content().string(containsString("품절·재입고 결과")));
    }

    private MockHttpServletRequestBuilder line(MockHttpServletRequestBuilder form, int row, String productId,
                                                String delta, String reason) {
        String field = "lines[" + row + "].";
        return form.param(field + "productId", productId).param(field + "delta", delta).param(field + "reason", reason);
    }

    private ResultMatcher stockQuantities(Integer... expected) {
        return result -> {
            List<?> rows = (List<?>) result.getModelAndView().getModel().get("rows");
            List<BigInteger> quantities = new ArrayList<>();
            for (Object row : rows) {
                quantities.add(((InventoryService.Stock) row).getQuantity());
            }
            assertEquals(Arrays.stream(expected).map(BigInteger::valueOf).toList(), quantities);
        };
    }

    private ResultMatcher draftChange(String productId, int delta, String reason) {
        return result -> {
            List<?> changes = (List<?>) result.getModelAndView().getModel().get("changes");
            assertEquals(1, changes.size());
            InventoryService.DraftChange change = (InventoryService.DraftChange) changes.get(0);
            assertEquals(productId, change.productId());
            assertEquals(BigInteger.valueOf(delta), change.delta());
            assertEquals(reason, change.reason());
        };
    }
}
