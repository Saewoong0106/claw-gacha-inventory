package com.clawgacha.inventory;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Profile("!oracle")
@Component
class InventoryPreview implements InventoryService {
    private final Store mainStore = new Store("1", "예시 서면점");
    private final Store secondStore = new Store("2", "예시 동의점");
    private final Machine claw = new Machine("101", mainStore, "인형뽑기 A");
    private final Machine gacha = new Machine("102", mainStore, "가챠 B");
    private final Machine secondClaw = new Machine("103", secondStore, "인형뽑기 C");
    private final List<Stock> stock = List.of(
        new Stock(claw, "201", "곰 인형 키링", BigInteger.valueOf(10), BigInteger.valueOf(5), "2026-11-30 10:00"),
        new Stock(claw, "202", "토끼 인형 키링", BigInteger.valueOf(0), BigInteger.valueOf(5), "2026-11-30 11:00"),
        new Stock(gacha, "201", "곰 인형 키링", BigInteger.valueOf(4), BigInteger.valueOf(5), "2026-11-30 09:00"),
        new Stock(secondClaw, "203", "고양이 인형", BigInteger.valueOf(6), BigInteger.valueOf(6), "2026-11-30 12:00")
    );
    private final List<SavedDraft> drafts = List.of(
        new SavedDraft("1001", claw, List.of(
            new SavedLine("201", BigInteger.TWO, "주말 운영분 보충"),
            new SavedLine("202", BigInteger.valueOf(-1), "파손 상품 차감")
        ), "수동조정")
    );

    @Override
    public List<Store> stores() {
        return List.of(mainStore, secondStore);
    }

    @Override
    public List<Machine> machines() {
        return List.of(claw, gacha, secondClaw);
    }

    @Override
    public List<SavedDraft> drafts() {
        return drafts;
    }

    @Override
    public boolean hasStore(String storeId) {
        for (Store store : stores()) {
            if (store.getId().equals(storeId)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Machine findMachine(String id) {
        for (Machine machine : machines()) {
            if (machine.getId().equals(id)) {
                return machine;
            }
        }
        return null;
    }

    @Override
    public SavedDraft findDraft(String id) {
        for (SavedDraft draft : drafts) {
            if (draft.getId().equals(id)) {
                return draft;
            }
        }
        return null;
    }

    @Override
    public List<Stock> itemsFor(String machineId) {
        List<Stock> items = new ArrayList<>();
        for (Stock row : stock) {
            if (row.getMachine().getId().equals(machineId)) {
                items.add(row);
            }
        }
        return items;
    }

    @Override
    public List<Stock> search(InventoryForms.Search filter, BigInteger maxQuantity) {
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
            if (maxQuantity != null && maxQuantity.compareTo(row.getQuantity()) < 0) {
                continue;
            }
            if (filter.isBelowSafetyStock() && row.getQuantity().compareTo(row.getSafetyStock()) >= 0) {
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
            order = right.getQuantity().compareTo(left.getQuantity());
        } else {
            order = left.getQuantity().compareTo(right.getQuantity());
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

    @Override
    public DraftSave saveDraft(String machineId, String requestId, List<DraftChange> lines) {
        throw new UnsupportedOperationException();
    }

    @Override
    public RestockResult generateRestock(String storeId, BigInteger analysisDays, BigInteger targetDays) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Confirmation confirm(String machineId, String requestId) {
        throw new Rejected("예시 재고 부족 · 토끼 인형 키링의 현재 수량은 0개입니다.");
    }

    @Override
    public boolean isPreview() {
        return true;
    }
}
