package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.List;

interface AnalyticsService {
    List<StoreItem> stores();

    List<String> regions();

    List<String> productTypes();

    boolean hasStore(String storeId);

    OverviewReport overview(OverviewQuery query);

    ModuleReport runModule(ModuleQuery query);

    DiagnosisReport diagnose(DiagnosisQuery query);

    InspectionOutcome transitionToInspection(DiagnosisQuery query, List<String> machineIds);

    default boolean isPreview() {
        return false;
    }

    record StoreItem(String id, String name, String region) {
    }

    record OverviewQuery(String storeId, String machineType, LocalDate startDate, LocalDate endDate) {
    }

    record StockAlertRow(String storeName, String machineName, String machineType,
                         String productName, BigInteger quantity, BigInteger safetyStock, String alertType) {
    }

    record MachineAlertRow(String storeName, String machineName, String machineType,
                           String status, BigInteger totalStock) {
    }

    record RecentPlayRow(String playedAt, String storeName, String machineName, String machineType,
                         String productName, String resultStatus, String paidAmountText) {
    }

    record OverviewReport(int operatingMachines, int inspectionMachines, int brokenMachines,
                          long playCount, long successCount, String winRateText, String revenueText,
                          List<StockAlertRow> stockAlerts, List<MachineAlertRow> machineAlerts,
                          List<RecentPlayRow> recentPlays) {
    }

    record ModuleQuery(AnalyticsModule module, LocalDate startDate, LocalDate endDate,
                       String region, String baseRegion, String storeId, String machineType,
                       String productType, int topN, int minPlays, BigDecimal allowedDeviation, String sort) {
    }

    record ModuleRow(List<String> cells) {
    }

    record ModuleReport(AnalyticsModule module, List<String> columns, List<ModuleRow> rows) {
    }

    record DiagnosisQuery(String storeId, LocalDate startDate, LocalDate endDate,
                          int minPlays, BigDecimal allowedDeviation, String sort) {
    }

    record DiagnosisRow(String storeName, String machineId, String machineName, String status,
                        long playCount, long successCount, String targetRateText, String actualRateText,
                        String deviationText, boolean anomaly, String judgmentText) {
        public boolean isInspectable() {
            return anomaly && "운영".equals(status);
        }

        ModuleRow toModuleRow() {
            return new ModuleRow(List.of(storeName, machineId, machineName, status, Long.toString(playCount),
                Long.toString(successCount), targetRateText, actualRateText, deviationText, judgmentText));
        }
    }

    record DiagnosisReport(int diagnosedCount, int anomalyCount, int sampleShortageCount,
                           List<DiagnosisRow> rows) {
        static DiagnosisReport fromRows(List<DiagnosisRow> rows) {
            int anomalies = 0;
            int shortage = 0;
            for (DiagnosisRow row : rows) {
                if (row.anomaly()) {
                    anomalies++;
                }
                if ("표본 미달".equals(row.judgmentText())) {
                    shortage++;
                }
            }
            return new DiagnosisReport(rows.size() - shortage, anomalies, shortage, rows);
        }
    }

    record InspectionOutcome(int requestedCount, int transitionedCount, int skippedCount) {
    }

    class Rejected extends RuntimeException {
        Rejected(String message) {
            super(message);
        }

        Rejected(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
