package com.clawgacha.inventory;

public class PlayForms {
    public static class Filter {
        private String storeId = "";
        private String machineId = "";
        private String resultStatus = "";
        private String startDate = "";
        private String endDate = "";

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

        public String getResultStatus() {
            return resultStatus;
        }

        public void setResultStatus(String resultStatus) {
            this.resultStatus = resultStatus;
        }

        public String getStartDate() {
            return startDate;
        }

        public void setStartDate(String startDate) {
            this.startDate = startDate;
        }

        public String getEndDate() {
            return endDate;
        }

        public void setEndDate(String endDate) {
            this.endDate = endDate;
        }
    }

    public static class Create {
        private String createStoreId = "";
        private String createMachineId = "";
        private String createProductId = "";
        private String createResult = "실패";
        private String paidAmount = "1000";
        private String playedAt = "";

        public String getCreateStoreId() {
            return createStoreId;
        }

        public void setCreateStoreId(String createStoreId) {
            this.createStoreId = createStoreId;
        }

        public String getCreateMachineId() {
            return createMachineId;
        }

        public void setCreateMachineId(String createMachineId) {
            this.createMachineId = createMachineId;
        }

        public String getCreateProductId() {
            return createProductId;
        }

        public void setCreateProductId(String createProductId) {
            this.createProductId = createProductId;
        }

        public String getCreateResult() {
            return createResult;
        }

        public void setCreateResult(String createResult) {
            this.createResult = createResult;
        }

        public String getPaidAmount() {
            return paidAmount;
        }

        public void setPaidAmount(String paidAmount) {
            this.paidAmount = paidAmount;
        }

        public String getPlayedAt() {
            return playedAt;
        }

        public void setPlayedAt(String playedAt) {
            this.playedAt = playedAt;
        }
    }

    public static class Correction {
        private String playId = "";
        private String expectedVersion = "";
        private String newResult = "";
        private String newProductId = "";
        private String reason = "";

        public String getPlayId() {
            return playId;
        }

        public void setPlayId(String playId) {
            this.playId = playId;
        }

        public String getExpectedVersion() {
            return expectedVersion;
        }

        public void setExpectedVersion(String expectedVersion) {
            this.expectedVersion = expectedVersion;
        }

        public String getNewResult() {
            return newResult;
        }

        public void setNewResult(String newResult) {
            this.newResult = newResult;
        }

        public String getNewProductId() {
            return newProductId;
        }

        public void setNewProductId(String newProductId) {
            this.newProductId = newProductId;
        }

        public String getReason() {
            return reason;
        }

        public void setReason(String reason) {
            this.reason = reason;
        }
    }
}
