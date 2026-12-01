package com.clawgacha.inventory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OperationsControllerTest {
    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @CsvSource({
        "/, 운영 메뉴",
        "/overview, 운영 현황",
        "/master-data, 기본 정보 관리",
        "/inventory, 상품·재고 관리",
        "/plays, 플레이·정정 관리",
        "/analytics, 운영·확률 분석"
    })
    void rendersPageWithoutDatabase(String path, String heading) throws Exception {
        mvc.perform(get(path))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("<h1>" + heading + "</h1>")));
    }

    @Test
    void homeLinksToAllFiveMenus() throws Exception {
        mvc.perform(get("/"))
            .andExpect(content().string(containsString("href=\"/overview\"")))
            .andExpect(content().string(containsString("href=\"/master-data\"")))
            .andExpect(content().string(containsString("href=\"/inventory\"")))
            .andExpect(content().string(containsString("href=\"/plays\"")))
            .andExpect(content().string(containsString("href=\"/analytics\"")));
    }
}
