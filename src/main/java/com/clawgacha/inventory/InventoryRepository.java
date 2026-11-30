package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Profile("oracle")
@Repository
class InventoryRepository {
    private final JdbcTemplate jdbc;

    InventoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<BigDecimal> findQuantity(long machineId, long productId) {
        return jdbc.query("""
            SELECT 수량
            FROM 재고
            WHERE 기계ID = ? AND 상품ID = ?
            """, (row, index) -> row.getBigDecimal("수량"), machineId, productId)
            .stream()
            .findFirst();
    }
}
