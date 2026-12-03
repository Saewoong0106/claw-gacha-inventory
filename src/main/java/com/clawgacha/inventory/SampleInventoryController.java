package com.clawgacha.inventory;

import java.math.BigDecimal;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Profile("oracle")
@RestController
class SampleInventoryController {
    private final InventoryRepository inventory;

    SampleInventoryController(InventoryRepository inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/inventory/sample")
    ResponseEntity<SampleStock> sample(@RequestParam("machineId") long machineId,
                                       @RequestParam("productId") long productId) {
        return ResponseEntity.of(inventory.findQuantity(machineId, productId)
            .map(quantity -> new SampleStock(machineId, productId, quantity)));
    }

    record SampleStock(long machineId, long productId, BigDecimal quantity) {
    }
}
