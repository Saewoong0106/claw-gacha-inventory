package com.clawgacha.inventory;

import java.util.ArrayList;
import java.util.List;

public class AnalyticsForms {
    public static class OverviewFilter {
        private String storeId = "";
        private String machineType = "";
        private String startDate = "";
        private String endDate = "";

        public String getStoreId() {
            return storeId;
        }

        public void setStoreId(String storeId) {
            this.storeId = storeId;
        }

        public String getMachineType() {
            return machineType;
        }

        public void setMachineType(String machineType) {
            this.machineType = machineType;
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

    public static class ModuleFilter {
        private String module = "M1";
        private String startDate = "";
        private String endDate = "";
        private String region = "";
        private String baseRegion = "";
        private String storeId = "";
        private String machineType = "";
        private String productType = "";
        private String topN = "5";
        private String minPlays = "5";
        private String allowedDeviation = "10";
        private String sort = "";

        public String getModule() {
            return module;
        }

        public void setModule(String module) {
            this.module = module;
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

        public String getRegion() {
            return region;
        }

        public void setRegion(String region) {
            this.region = region;
        }

        public String getBaseRegion() {
            return baseRegion;
        }

        public void setBaseRegion(String baseRegion) {
            this.baseRegion = baseRegion;
        }

        public String getStoreId() {
            return storeId;
        }

        public void setStoreId(String storeId) {
            this.storeId = storeId;
        }

        public String getMachineType() {
            return machineType;
        }

        public void setMachineType(String machineType) {
            this.machineType = machineType;
        }

        public String getProductType() {
            return productType;
        }

        public void setProductType(String productType) {
            this.productType = productType;
        }

        public String getTopN() {
            return topN;
        }

        public void setTopN(String topN) {
            this.topN = topN;
        }

        public String getMinPlays() {
            return minPlays;
        }

        public void setMinPlays(String minPlays) {
            this.minPlays = minPlays;
        }

        public String getAllowedDeviation() {
            return allowedDeviation;
        }

        public void setAllowedDeviation(String allowedDeviation) {
            this.allowedDeviation = allowedDeviation;
        }

        public String getSort() {
            return sort;
        }

        public void setSort(String sort) {
            this.sort = sort;
        }
    }

    public static class DiagnosisFilter {
        private String diagStoreId = "";
        private String diagStartDate = "";
        private String diagEndDate = "";
        private String diagMinPlays = "5";
        private String diagAllowedDeviation = "10";
        private String diagSort = "deviationDesc";

        public String getDiagStoreId() {
            return diagStoreId;
        }

        public void setDiagStoreId(String diagStoreId) {
            this.diagStoreId = diagStoreId;
        }

        public String getDiagStartDate() {
            return diagStartDate;
        }

        public void setDiagStartDate(String diagStartDate) {
            this.diagStartDate = diagStartDate;
        }

        public String getDiagEndDate() {
            return diagEndDate;
        }

        public void setDiagEndDate(String diagEndDate) {
            this.diagEndDate = diagEndDate;
        }

        public String getDiagMinPlays() {
            return diagMinPlays;
        }

        public void setDiagMinPlays(String diagMinPlays) {
            this.diagMinPlays = diagMinPlays;
        }

        public String getDiagAllowedDeviation() {
            return diagAllowedDeviation;
        }

        public void setDiagAllowedDeviation(String diagAllowedDeviation) {
            this.diagAllowedDeviation = diagAllowedDeviation;
        }

        public String getDiagSort() {
            return diagSort;
        }

        public void setDiagSort(String diagSort) {
            this.diagSort = diagSort;
        }
    }

    public static class InspectForm {
        private List<String> machineIds = new ArrayList<>();

        public List<String> getMachineIds() {
            return machineIds;
        }

        public void setMachineIds(List<String> machineIds) {
            this.machineIds = machineIds == null ? new ArrayList<>() : machineIds;
        }
    }
}
