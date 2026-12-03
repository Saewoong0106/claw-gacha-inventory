package com.clawgacha.inventory;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class InventoryPreview {
    private final Store mainStore = new Store("1", "예시 서면점");
    private final Store secondStore = new Store("2", "예시 동의점");
    private final Machine claw = new Machine("101", mainStore, "인형뽑기 A");
    private final Machine gacha = new Machine("102", mainStore, "가챠 B");
    private final Machine secondClaw = new Machine("103", secondStore, "인형뽑기 C");
    private final List<Stock> stock = List.of(
        new Stock(claw, "201", "곰 인형 키링", 10, 5, "2026-11-30 10:00"),
        new Stock(claw, "202", "토끼 인형 키링", 0, 5, "2026-11-30 11:00"),
        new Stock(gacha, "201", "곰 인형 키링", 4, 5, "2026-11-30 09:00"),
        new Stock(secondClaw, "203", "고양이 인형", 6, 6, "2026-11-30 12:00")
    );
    private final List<SavedDraft> drafts = List.of(
        new SavedDraft("1001", claw, List.of(
            new SavedLine("201", 2, "주말 운영분 보충"),
            new SavedLine("202", -1, "파손 상품 차감")
        ), "예시 재고 부족 · 토끼 인형 키링의 현재 수량은 0개입니다.")
    );

    List<Store> stores() {
        return List.of(mainStore, secondStore);
    }

    List<Machine> machines() {
        return List.of(claw, gacha, secondClaw);
    }

    List<SavedDraft> drafts() {
        return drafts;
    }

    boolean hasStore(String storeId) {
        for (Store store : stores()) {
            if (store.getId().equals(storeId)) {
                return true;
            }
        }
        return false;
    }

    Machine findMachine(String id) {
        for (Machine machine : machines()) {
            if (machine.getId().equals(id)) {
                return machine;
            }
        }
        return null;
    }

    SavedDraft findDraft(String id) {
        for (SavedDraft draft : drafts) {
            if (draft.getId().equals(id)) {
                return draft;
            }
        }
        return null;
    }

    List<Stock> itemsFor(String machineId) {
        List<Stock> items = new ArrayList<>();
        for (Stock row : stock) {
            if (row.getMachine().getId().equals(machineId)) {
                items.add(row);
            }
        }
        return items;
    }

    Stock findStock(String machineId, String productId) {
        for (Stock row : stock) {
            if (row.getMachine().getId().equals(machineId) && row.getProductId().equals(productId)) {
                return row;
            }
        }
        return null;
    }

    List<Stock> search(InventoryForms.Search filter, BigInteger maxQuantity) {
        List<Stock> matches = new ArrayList<>();
        for (Stock row : stock) {
            if (filter.getStoreId() != null && !filter.getStoreId().isBlank()
                    && !row.getMachine().getStore().getId().equals(filter.getStoreId())) {
                continue;
            }
            if (filter.getMachineId() != null && !filter.getMachineId().isBlank()
                    && !row.getMachine().getId().equals(filter.getMachineId())) {
                continue;
            }
            if (filter.getProductName() != null && !row.getProductName().contains(filter.getProductName().strip())) {
                continue;
            }
            if (maxQuantity != null && maxQuantity.compareTo(BigInteger.valueOf(row.getQuantity())) < 0) {
                continue;
            }
            if (filter.isBelowSafetyStock() && row.getQuantity() >= row.getSafetyStock()) {
                continue;
            }
            matches.add(row);
        }
        matches.sort((left, right) -> compareRows(left, right, filter.getSort()));
        return matches;
    }

    private int compareRows(Stock left, Stock right, String sort) {
        int order;
        if ("updatedDesc".equals(sort)) {
            order = right.getUpdatedAt().compareTo(left.getUpdatedAt());
        } else if ("quantityDesc".equals(sort)) {
            order = Integer.compare(right.getQuantity(), left.getQuantity());
        } else {
            order = Integer.compare(left.getQuantity(), right.getQuantity());
        }
        if (order != 0) {
            return order;
        }
        order = left.getMachine().getId().compareTo(right.getMachine().getId());
        if (order != 0) {
            return order;
        }
        return left.getProductId().compareTo(right.getProductId());
    }

    static class Store {
        private final String id;
        private final String name;

        Store(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }
    }

    static class Machine {
        private final String id;
        private final Store store;
        private final String name;

        Machine(String id, Store store, String name) {
            this.id = id;
            this.store = store;
            this.name = name;
        }

        public String getId() {
            return id;
        }

        public Store getStore() {
            return store;
        }

        public String getName() {
            return name;
        }

        public String getDisplayName() {
            return store.getName() + " / " + name;
        }
    }

    static class Stock {
        private final Machine machine;
        private final String productId;
        private final String productName;
        private final int quantity;
        private final int safetyStock;
        private final String updatedAt;

        Stock(Machine machine, String productId, String productName, int quantity, int safetyStock, String updatedAt) {
            this.machine = machine;
            this.productId = productId;
            this.productName = productName;
            this.quantity = quantity;
            this.safetyStock = safetyStock;
            this.updatedAt = updatedAt;
        }

        public Machine getMachine() {
            return machine;
        }

        public String getProductId() {
            return productId;
        }

        public String getProductName() {
            return productName;
        }

        public int getQuantity() {
            return quantity;
        }

        public int getSafetyStock() {
            return safetyStock;
        }

        public String getUpdatedAt() {
            return updatedAt;
        }

        public String getAvailability() {
            if (quantity == 0) {
                return "품절";
            }
            return "재고 있음";
        }
    }

    static class SavedLine {
        private final String productId;
        private final int delta;
        private final String reason;

        SavedLine(String productId, int delta, String reason) {
            this.productId = productId;
            this.delta = delta;
            this.reason = reason;
        }

        public String getProductId() {
            return productId;
        }

        public int getDelta() {
            return delta;
        }

        public String getReason() {
            return reason;
        }
    }

    static class SavedDraft {
        private final String id;
        private final Machine machine;
        private final List<SavedLine> lines;
        private final String shortageExample;

        SavedDraft(String id, Machine machine, List<SavedLine> lines, String shortageExample) {
            this.id = id;
            this.machine = machine;
            this.lines = lines;
            this.shortageExample = shortageExample;
        }

        public String getId() {
            return id;
        }

        public Machine getMachine() {
            return machine;
        }

        public String getShortageExample() {
            return shortageExample;
        }

        public String getDisplayName() {
            return "#" + id + " · " + machine.getName() + " · 작성중";
        }

        SavedLine findLine(String productId) {
            for (SavedLine line : lines) {
                if (line.getProductId().equals(productId)) {
                    return line;
                }
            }
            return null;
        }
    }
}
