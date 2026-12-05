package com.clawgacha.inventory;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

interface InventoryService {
    List<Store> stores();

    List<Machine> machines();

    List<SavedDraft> drafts();

    boolean hasStore(String id);

    Machine findMachine(String id);

    SavedDraft findDraft(String id);

    List<Stock> itemsFor(String machineId);

    List<Stock> search(InventoryForms.Search filter, BigInteger maxQuantity);

    DraftSave saveDraft(String machineId, String requestId, List<DraftChange> lines);

    RestockResult generateRestock(String storeId, BigInteger analysisDays, BigInteger targetDays);

    Confirmation confirm(String machineId, String requestId);

    default boolean isPreview() {
        return false;
    }

    record DraftChange(String productId, BigInteger delta, String reason) {
    }

    record DraftSave(String requestId, int changedCount) {
    }

    record RestockResult(int requestCount, int itemCount, List<SavedDraft> drafts) {
    }

    record AppliedLine(String productName, BigInteger beforeQuantity, BigInteger afterQuantity, String transition) {
    }

    record Confirmation(int appliedCount, String machineStatus, List<AppliedLine> lines) {
    }

    class Rejected extends RuntimeException {
        Rejected(String message) {
            super(message);
        }

        Rejected(String message, Throwable cause) {
            super(message, cause);
        }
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
        private final BigInteger quantity;
        private final BigInteger safetyStock;
        private final String updatedAt;

        Stock(Machine machine, String productId, String productName, BigInteger quantity, BigInteger safetyStock, String updatedAt) {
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

        public BigInteger getQuantity() {
            return quantity;
        }

        public BigInteger getSafetyStock() {
            return safetyStock;
        }

        public String getUpdatedAt() {
            return updatedAt;
        }

        public String getAvailability() {
            if (quantity.signum() == 0) {
                return "품절";
            }
            return "재고 있음";
        }
    }

    static class SavedLine {
        private final String productId;
        private final BigInteger delta;
        private final String reason;

        SavedLine(String productId, BigInteger delta, String reason) {
            this.productId = productId;
            this.delta = delta;
            this.reason = reason;
        }

        public String getProductId() {
            return productId;
        }

        public BigInteger getDelta() {
            return delta;
        }

        public String getReason() {
            return reason;
        }
    }

    static class SavedDraft {
        private final String id;
        private final Machine machine;
        private final Map<String, SavedLine> lines = new HashMap<>();
        private final String type;

        SavedDraft(String id, Machine machine, List<SavedLine> lines, String type) {
            this.id = id;
            this.machine = machine;
            for (SavedLine line : lines) {
                this.lines.put(line.getProductId(), line);
            }
            this.type = type;
        }

        public String getId() {
            return id;
        }

        public Machine getMachine() {
            return machine;
        }

        public String getType() {
            return type;
        }

        public String getDisplayName() {
            return "#" + id + " · " + machine.getName() + " · " + type + " · 작성중";
        }

        SavedLine findLine(String productId) {
            return lines.get(productId);
        }
    }
}
