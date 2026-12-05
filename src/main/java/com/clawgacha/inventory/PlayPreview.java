package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Profile("!oracle")
@Component
class PlayPreview implements PlayService {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final List<StoreOption> stores = List.of(
        new StoreOption("1", "예시 서면점"),
        new StoreOption("2", "예시 동의점")
    );
    private final List<MachineOption> machines = List.of(
        new MachineOption("101", "1", "예시 서면점", "인형뽑기 A", "인형뽑기", "운영", BigInteger.valueOf(1000)),
        new MachineOption("102", "1", "예시 서면점", "가챠 B", "가챠", "운영", BigInteger.valueOf(2000)),
        new MachineOption("104", "2", "예시 동의점", "인형뽑기 D", "인형뽑기", "고장", BigInteger.valueOf(1000))
    );
    private final List<PlacementOption> placements = List.of(
        new PlacementOption("101", "201", "곰 인형 키링", BigInteger.valueOf(10)),
        new PlacementOption("101", "202", "토끼 인형 키링", BigInteger.ZERO),
        new PlacementOption("102", "201", "곰 인형 키링", BigInteger.valueOf(4)),
        new PlacementOption("104", "201", "곰 인형 키링", BigInteger.valueOf(3))
    );
    private final List<PlayRecord> plays = List.of(
        new PlayRecord("2", "2026-11-02 14:30", "1", "예시 서면점", "101", "인형뽑기 A",
            "201", "곰 인형 키링", "성공", BigDecimal.valueOf(1000), 2),
        new PlayRecord("1", "2026-11-01 00:00", "1", "예시 서면점", "101", "인형뽑기 A",
            "201", "곰 인형 키링", "실패", BigDecimal.valueOf(1000), 1)
    );
    private final Map<String, List<CorrectionLog>> corrections = Map.of(
        "2", List.of(
            new CorrectionLog("9001", 2, "실패", "성공", "곰 인형 키링", "곰 인형 키링", "누락 당첨 반영", "2026-11-02 14:40")
        )
    );

    @Override
    public List<StoreOption> stores() {
        return stores;
    }

    @Override
    public List<MachineOption> machines() {
        return machines;
    }

    @Override
    public List<PlacementOption> placements() {
        return placements;
    }

    @Override
    public List<PlacementOption> placementsFor(String machineId) {
        if (machineId == null || machineId.isBlank()) {
            return List.of();
        }
        List<PlacementOption> list = new ArrayList<>();
        for (PlacementOption option : placements) {
            if (option.machineId().equals(machineId)) {
                list.add(option);
            }
        }
        return list;
    }

    @Override
    public boolean hasStore(String storeId) {
        for (StoreOption store : stores) {
            if (store.id().equals(storeId)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public MachineOption findMachine(String machineId) {
        if (machineId == null || machineId.isBlank()) {
            return null;
        }
        for (MachineOption machine : machines) {
            if (machine.id().equals(machineId)) {
                return machine;
            }
        }
        return null;
    }

    @Override
    public PlayRecord findPlay(String playId) {
        if (playId == null || playId.isBlank()) {
            return null;
        }
        for (PlayRecord record : plays) {
            if (record.id().equals(playId)) {
                return record;
            }
        }
        return null;
    }

    @Override
    public List<PlayRecord> searchPlays(PlaySearchCriteria criteria) {
        List<PlayRecord> matches = new ArrayList<>();
        for (PlayRecord row : plays) {
            if (criteria.storeId() != null && !criteria.storeId().isBlank()
                    && !row.storeId().equals(criteria.storeId())) {
                continue;
            }
            if (criteria.machineId() != null && !criteria.machineId().isBlank()
                    && !row.machineId().equals(criteria.machineId())) {
                continue;
            }
            if (criteria.resultStatus() != null && !criteria.resultStatus().isBlank()
                    && !row.resultStatus().equals(criteria.resultStatus())) {
                continue;
            }
            LocalDateTime playedAt = LocalDateTime.parse(row.playedAt(), DATE_TIME);
            LocalDate date = playedAt.toLocalDate();
            if (criteria.startDate() != null && date.isBefore(criteria.startDate())) {
                continue;
            }
            if (criteria.endDate() != null && date.isAfter(criteria.endDate())) {
                continue;
            }
            matches.add(row);
        }
        return matches;
    }

    @Override
    public List<CorrectionLog> correctionsFor(String playId) {
        if (playId == null || playId.isBlank()) {
            return List.of();
        }
        return corrections.getOrDefault(playId, List.of());
    }

    @Override
    public CreatedPlay createPlay(CreatePlayCommand command) {
        MachineOption machine = findMachine(command.machineId());
        if (machine == null || !machine.storeId().equals(command.storeId())) {
            throw new Rejected("선택한 매장에 등록된 기계가 아닙니다.");
        }
        if ("고장".equals(machine.status())) {
            throw new Rejected("고장 기계에는 플레이를 등록할 수 없습니다.");
        }
        if ("점검".equals(machine.status())) {
            throw new Rejected("점검 중인 기계에는 플레이를 등록할 수 없습니다. 운영 중인 기계를 선택하세요.");
        }
        PlacementOption placement = findPlacement(command.machineId(), command.productId());
        if (placement == null) {
            throw new Rejected("이 기계에 배치되지 않은 상품입니다.");
        }
        BigInteger after = placement.quantity();
        String transition = "변동 없음";
        if ("성공".equals(command.resultStatus())) {
            if (placement.quantity().signum() <= 0) {
                throw new Rejected("지급할 재고가 부족합니다. 현재 재고를 확인하세요.");
            }
            after = placement.quantity().subtract(BigInteger.ONE);
            if (after.signum() == 0) {
                transition = "품절";
            }
        }
        return new CreatedPlay(
            "예시-신규",
            machine.name(),
            placement.productName(),
            command.resultStatus(),
            command.paidAmount(),
            command.playedAt().format(DATE_TIME),
            after,
            machine.status(),
            transition
        );
    }

    @Override
    public CorrectionOutcome correctPlay(CorrectPlayCommand command) {
        PlayRecord play = findPlay(command.playId());
        if (play == null) {
            throw new Rejected("플레이 기록을 찾을 수 없습니다.");
        }
        if (play.version() != command.expectedVersion()) {
            throw new VersionConflict(
                "이미 다른 작업에서 정정된 기록입니다. 최신 버전을 다시 조회한 뒤 정정하세요.",
                play.id(),
                play.version()
            );
        }
        if (play.resultStatus().equals(command.newResult()) && play.productId().equals(command.newProductId())) {
            throw new Rejected("변경할 결과 또는 상품을 선택하세요.");
        }
        PlacementOption target = findPlacement(play.machineId(), command.newProductId());
        if (target == null) {
            throw new Rejected("이 기계에 배치되지 않은 상품입니다.");
        }
        PlacementOption oldPlacement = findPlacement(play.machineId(), play.productId());
        boolean restoreOld = "성공".equals(play.resultStatus());
        boolean deductNew = "성공".equals(command.newResult());
        if (deductNew && (!restoreOld || !play.productId().equals(command.newProductId()))
                && target.quantity().signum() <= 0) {
            throw new Rejected("지급할 재고가 부족하여 정정이 취소되었습니다.");
        }

        List<AffectedStock> stocks = new ArrayList<>();
        if (play.productId().equals(command.newProductId())) {
            BigInteger qty = target.quantity();
            String transition = "변동 없음";
            if (restoreOld && !deductNew) {
                qty = qty.add(BigInteger.ONE);
                if (target.quantity().signum() == 0) {
                    transition = "재입고";
                }
            } else if (!restoreOld && deductNew) {
                qty = qty.subtract(BigInteger.ONE);
                if (qty.signum() == 0) {
                    transition = "품절";
                }
            }
            stocks.add(new AffectedStock(target.productId(), target.productName(), qty, transition));
        } else {
            if (oldPlacement != null) {
                BigInteger oldQty = restoreOld ? oldPlacement.quantity().add(BigInteger.ONE) : oldPlacement.quantity();
                String oldTrans = (restoreOld && oldPlacement.quantity().signum() == 0) ? "재입고" : "변동 없음";
                stocks.add(new AffectedStock(oldPlacement.productId(), oldPlacement.productName(), oldQty, oldTrans));
            }
            BigInteger newQty = deductNew ? target.quantity().subtract(BigInteger.ONE) : target.quantity();
            String newTrans = (deductNew && newQty.signum() == 0) ? "품절" : "변동 없음";
            stocks.add(new AffectedStock(target.productId(), target.productName(), newQty, newTrans));
        }
        MachineOption machine = findMachine(play.machineId());
        return new CorrectionOutcome(
            "예시-정정",
            play.id(),
            play.version() + 1,
            machine == null ? "운영" : machine.status(),
            stocks
        );
    }

    @Override
    public boolean isPreview() {
        return true;
    }

    private PlacementOption findPlacement(String machineId, String productId) {
        for (PlacementOption option : placements) {
            if (option.machineId().equals(machineId) && option.productId().equals(productId)) {
                return option;
            }
        }
        return null;
    }
}
