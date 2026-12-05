package com.clawgacha.inventory;

import java.util.ArrayList;
import java.util.List;

public class InventoryForms {
    // 숫자 입력은 검증에 실패해도 제출한 문자열을 그대로 표시한다.
    public static class Search {
        private String storeId;
        private String machineId;
        private String productName;
        private String maxQuantity;
        private boolean belowSafetyStock;
        private String sort = "quantityAsc";

        public String getStoreId() {
            return storeId;
        }

        public void setStoreId(String storeId) {
            this.storeId = storeId;
        }

        public String getMachineId() {
            return machineId;
        }

        public void setMachineId(String machineId) {
            this.machineId = machineId;
        }

        public String getProductName() {
            return productName;
        }

        public void setProductName(String productName) {
            this.productName = productName;
        }

        public String getMaxQuantity() {
            return maxQuantity;
        }

        public void setMaxQuantity(String maxQuantity) {
            this.maxQuantity = maxQuantity;
        }

        public boolean isBelowSafetyStock() {
            return belowSafetyStock;
        }

        public void setBelowSafetyStock(boolean belowSafetyStock) {
            this.belowSafetyStock = belowSafetyStock;
        }

        public String getSort() {
            return sort;
        }

        public void setSort(String sort) {
            this.sort = sort;
        }
    }

    public static class Draft {
        private String draftMachineId;
        private String draftRequestId;
        private int draftPage = 1;
        private List<Line> lines = new ArrayList<>();

        public String getDraftMachineId() {
            return draftMachineId;
        }

        public void setDraftMachineId(String draftMachineId) {
            this.draftMachineId = draftMachineId;
        }

        public String getDraftRequestId() {
            return draftRequestId;
        }

        public void setDraftRequestId(String draftRequestId) {
            this.draftRequestId = draftRequestId;
        }

        public int getDraftPage() {
            return draftPage;
        }

        public void setDraftPage(int draftPage) {
            this.draftPage = draftPage;
        }

        public List<Line> getLines() {
            return lines;
        }

        public void setLines(List<Line> lines) {
            this.lines = lines;
        }
    }

    public static class Line {
        private String productId;
        private String delta;
        private String reason;

        public Line() {
        }

        Line(String productId, String delta, String reason) {
            this.productId = productId;
            this.delta = delta;
            this.reason = reason;
        }

        public String getProductId() {
            return productId;
        }

        public void setProductId(String productId) {
            this.productId = productId;
        }

        public String getDelta() {
            return delta;
        }

        public void setDelta(String delta) {
            this.delta = delta;
        }

        public String getReason() {
            return reason;
        }

        public void setReason(String reason) {
            this.reason = reason;
        }
    }

    public static class Restock {
        private String restockStoreId;
        private String analysisDays;
        private String targetDays;

        public String getRestockStoreId() {
            return restockStoreId;
        }

        public void setRestockStoreId(String restockStoreId) {
            this.restockStoreId = restockStoreId;
        }

        public String getAnalysisDays() {
            return analysisDays;
        }

        public void setAnalysisDays(String analysisDays) {
            this.analysisDays = analysisDays;
        }

        public String getTargetDays() {
            return targetDays;
        }

        public void setTargetDays(String targetDays) {
            this.targetDays = targetDays;
        }
    }
}
