package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

interface PlayService {
    List<StoreOption> stores();

    List<MachineOption> machines();

    List<PlacementOption> placements();

    List<PlacementOption> placementsFor(String machineId);

    boolean hasStore(String storeId);

    MachineOption findMachine(String machineId);

    PlayRecord findPlay(String playId);

    List<PlayRecord> searchPlays(PlaySearchCriteria criteria);

    List<CorrectionLog> correctionsFor(String playId);

    CreatedPlay createPlay(CreatePlayCommand command);

    CorrectionOutcome correctPlay(CorrectPlayCommand command);

    default boolean isPreview() {
        return false;
    }

    record StoreOption(String id, String name) {
    }

    record MachineOption(String id, String storeId, String storeName, String name,
                         String machineType, String status, BigInteger price) {
        public String getDisplayName() {
            return storeName + " / " + name + " (" + status + " · " + price + "원)";
        }
    }

    record PlacementOption(String machineId, String productId, String productName, BigInteger quantity) {
        public String getDisplayName() {
            return productName + " (재고 " + quantity + "개)";
        }
    }

    record PlaySearchCriteria(String storeId, String machineId, String resultStatus,
                              LocalDate startDate, LocalDate endDate) {
    }

    record PlayRecord(String id, String playedAt, String storeId, String storeName,
                      String machineId, String machineName, String productId, String productName,
                      String resultStatus, BigDecimal paidAmount, int version) {
    }

    record CorrectionLog(String correctionId, int version, String beforeResult, String afterResult,
                         String beforeProductName, String afterProductName, String reason, String correctedAt) {
    }

    record CreatePlayCommand(String storeId, String machineId, String productId, String resultStatus,
                             BigDecimal paidAmount, LocalDateTime playedAt) {
    }

    record CreatedPlay(String playId, String machineName, String productName, String resultStatus,
                       BigDecimal paidAmount, String playedAt, BigInteger afterQuantity,
                       String machineStatus, String stockTransition) {
    }

    record CorrectPlayCommand(String playId, int expectedVersion, String newResult,
                              String newProductId, String reason) {
    }

    record AffectedStock(String productId, String productName, BigInteger currentQuantity, String stockTransition) {
    }

    record CorrectionOutcome(String correctionId, String playId, int newVersion,
                             String machineStatus, List<AffectedStock> stocks) {
    }

    class Rejected extends RuntimeException {
        Rejected(String message) {
            super(message);
        }

        Rejected(String message, Throwable cause) {
            super(message, cause);
        }
    }

    class VersionConflict extends Rejected {
        private final String playId;
        private final Integer currentVersion;

        VersionConflict(String message, String playId, Integer currentVersion) {
            super(message);
            this.playId = playId;
            this.currentVersion = currentVersion;
        }

        VersionConflict(String message, String playId, Integer currentVersion, Throwable cause) {
            super(message, cause);
            this.playId = playId;
            this.currentVersion = currentVersion;
        }

        public String getPlayId() {
            return playId;
        }

        public Integer getCurrentVersion() {
            return currentVersion;
        }
    }
}
