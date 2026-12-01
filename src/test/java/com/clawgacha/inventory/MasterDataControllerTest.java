package com.clawgacha.inventory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MasterDataControllerTest {
    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @CsvSource({
        "supplier, 공급업체, 1, name, 예시 공급업체",
        "manager, 담당자, 1, name, 예시 담당자",
        "contact, 연락처, 1-010-0000-0101, phone, 010-0000-0101",
        "store, 매장, 1, opensAt, '10:00'",
        "machine, 기계, 1, targetWinRate, '25.50'",
        "product, 상품, 1, productType, 인형"
    })
    void showsOnlySelectedSectionAndPrefillsEdit(String section, String label, String key,
                                                  String editField, String editValue) throws Exception {
        mvc.perform(get("/master-data").param("section", section))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString(label + " 목록")))
            .andExpect(content().string(containsString(label + " 등록 입력")))
            .andExpect(content().string(containsString("Oracle 연결 전")))
            .andExpect(result -> {
                String html = result.getResponse().getContentAsString();
                assertEquals(1, html.split("<form ", -1).length - 1);
            });

        mvc.perform(get("/master-data").param("section", section).param("edit", key))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString(label + " 수정 입력")))
            .andExpect(content().string(containsString("value=\"" + editValue + "\"")))
            .andExpect(model().attribute("masterDataForm", hasProperty(editField, is(editValue))));
    }

    @Test
    void rendersForeignKeyOptions() throws Exception {
        mvc.perform(get("/master-data").param("section", "store").param("edit", "1"))
            .andExpect(content().string(containsString("name=\"managerId\"")))
            .andExpect(content().string(matchesPattern("(?s).*<option[^>]*value=\"1\"[^>]*selected=\"selected\"[^>]*>예시 담당자</option>.*")));
        mvc.perform(get("/master-data").param("section", "machine"))
            .andExpect(content().string(containsString("name=\"storeId\"")))
            .andExpect(content().string(containsString(">예시 매장</option>")));
        mvc.perform(get("/master-data").param("section", "product"))
            .andExpect(content().string(containsString("name=\"supplierId\"")))
            .andExpect(content().string(containsString(">예시 공급업체</option>")));
    }

    @Test
    void returnsErrorsForUnknownSectionOrEditRecord() throws Exception {
        mvc.perform(get("/master-data").param("section", "unknown")).andExpect(status().isBadRequest());
        mvc.perform(get("/master-data").param("section", "supplier").param("edit", "999"))
            .andExpect(status().isNotFound());
    }

    @Test
    void keepsSubmittedEditValuesWhenRequiredAndLengthChecksFail() throws Exception {
        String phone = "1".repeat(31);
        mvc.perform(post("/master-data").param("section", "supplier").param("edit", "1")
                .param("name", "  ").param("phone", phone).param("address", "직접 입력한 주소"))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("masterDataForm", "name", "phone"))
            .andExpect(content().string(containsString("공급업체 수정 입력")))
            .andExpect(content().string(containsString("필수 입력 항목입니다.")))
            .andExpect(content().string(containsString("30자 이하로 입력하세요.")))
            .andExpect(content().string(containsString("value=\"" + phone + "\"")))
            .andExpect(content().string(containsString("value=\"직접 입력한 주소\"")))
            .andExpect(content().string(not(containsString("입력값 검증을 통과했습니다."))));
    }

    @Test
    void checksStoreTimeAndRejectsUnknownManager() throws Exception {
        mvc.perform(post("/master-data").param("section", "store")
                .param("name", "시연 매장").param("address", "시연로 10").param("region", "부산")
                .param("opensAt", "24:00").param("closesAt", "9:05").param("managerId", "999"))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("masterDataForm", "opensAt", "closesAt", "managerId"))
            .andExpect(content().string(containsString("HH:mm 형식으로 입력하세요.")))
            .andExpect(content().string(containsString("목록에 있는 값을 선택하세요.")))
            .andExpect(content().string(containsString("value=\"24:00\"")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "100.01", "10.001", "1e2"})
    void rejectsMissingOrInvalidClawTarget(String target) throws Exception {
        mvc.perform(machineForm("인형뽑기").param("price", "1000").param("targetWinRate", target))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("masterDataForm", "targetWinRate"))
            .andExpect(model().attribute("masterDataForm", hasProperty("targetWinRate", is(target))))
            .andExpect(content().string(containsString("목표성공률은 0~100의 수로 소수 둘째 자리까지 입력하세요.")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "100", "35.25"})
    void acceptsValidClawTargetAndMaximumPrice(String target) throws Exception {
        mvc.perform(machineForm("인형뽑기").param("price", "9999999999").param("targetWinRate", target))
            .andExpect(status().isOk())
            .andExpect(model().hasNoErrors())
            .andExpect(content().string(containsString("입력값 검증을 통과했습니다. 데이터는 저장되지 않았습니다.")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.25", "10000000000"})
    void rejectsInvalidMachinePrice(String price) throws Exception {
        mvc.perform(machineForm("인형뽑기").param("price", price).param("targetWinRate", "50"))
            .andExpect(status().isOk())
            .andExpect(model().attributeHasFieldErrors("masterDataForm", "price"))
            .andExpect(content().string(containsString("value=\"" + price + "\"")));
    }

    @Test
    void disablesGachaTargetAndClearsPostedValue() throws Exception {
        mvc.perform(get("/master-data").param("section", "machine").param("edit", "2"))
            .andExpect(status().isOk())
            .andExpect(content().string(matchesPattern("(?s).*<input(?=[^>]*id=\"targetWinRate\")(?=[^>]*disabled=\"disabled\")[^>]*>.*")));

        mvc.perform(machineForm("가챠").param("price", "1000").param("targetWinRate", "500"))
            .andExpect(status().isOk())
            .andExpect(model().hasNoErrors())
            .andExpect(model().attribute("masterDataForm", hasProperty("targetWinRate", nullValue())))
            .andExpect(content().string(matchesPattern("(?s).*<input(?=[^>]*id=\"targetWinRate\")(?=[^>]*disabled=\"disabled\")[^>]*>.*")));
    }

    @Test
    void successfulValidationDoesNotChangePreviewRows() throws Exception {
        mvc.perform(post("/master-data").param("section", "manager").param("edit", "1").param("name", "검증용 이름"))
            .andExpect(status().isOk())
            .andExpect(model().hasNoErrors())
            .andExpect(content().string(containsString("데이터는 저장되지 않았습니다.")))
            .andExpect(content().string(containsString("value=\"검증용 이름\"")));
        mvc.perform(get("/master-data").param("section", "manager").param("edit", "1"))
            .andExpect(model().attribute("masterDataForm", hasProperty("name", is("예시 담당자"))));
    }

    private MockHttpServletRequestBuilder machineForm(String machineType) {
        return post("/master-data").param("section", "machine")
            .param("name", "시연 기계").param("storeId", "1")
            .param("machineType", machineType).param("status", "운영");
    }
}
