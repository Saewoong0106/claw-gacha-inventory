package com.clawgacha.inventory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("oracle")
@EnabledIfEnvironmentVariable(named = "CLAW_GACHA_DB_URL", matches = ".+")
class OracleInventoryIntegrationTest {
    @Autowired
    private MockMvc mvc;

    @Test
    void returnsSeededQuantity() throws Exception {
        mvc.perform(get("/inventory/sample").param("machineId", "101").param("productId", "201"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.machineId").value(101))
            .andExpect(jsonPath("$.productId").value(201))
            .andExpect(jsonPath("$.quantity").value(10));
    }

    @Test
    void returnsZeroForAnOutOfStockProduct() throws Exception {
        mvc.perform(get("/inventory/sample").param("machineId", "101").param("productId", "202"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.quantity").value(0));
    }

    @Test
    void returnsNotFoundForAnUnassignedProduct() throws Exception {
        mvc.perform(get("/inventory/sample").param("machineId", "102").param("productId", "202"))
            .andExpect(status().isNotFound());
    }
}
