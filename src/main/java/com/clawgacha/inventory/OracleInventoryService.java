package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.clawgacha.inventory.InventoryRepository.Recommendation;

@Profile("oracle")
@Service
class OracleInventoryService implements InventoryService {
    private final InventoryRepository repository;

    OracleInventoryService(InventoryRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<Store> stores() {
        return repository.stores();
    }

    @Override
    public List<Machine> machines() {
        return repository.machines();
    }

    @Override
    public List<SavedDraft> drafts() {
        return repository.drafts();
    }

    @Override
    public boolean hasStore(String id) {
        return repository.hasStore(id);
    }

    @Override
    public Machine findMachine(String id) {
        return repository.findMachine(id);
    }

    @Override
    public SavedDraft findDraft(String id) {
        return repository.findDraft(id);
    }

    @Override
    public List<Stock> itemsFor(String machineId) {
        return repository.itemsFor(machineId);
    }

    @Override
    public List<Stock> search(InventoryForms.Search filter, BigInteger maxQuantity) {
        return repository.search(filter, maxQuantity);
    }

    @Override
    @Transactional
    public DraftSave saveDraft(String machine, String request, List<DraftChange> changes) {
        BigDecimal machineId = new BigDecimal(machine);
        BigDecimal requestId = request == null || request.isBlank() ? null : new BigDecimal(request);

        // The confirmation procedure locks the request before the machine as well.
        if (requestId != null) {
            requireOpenDraft(requestId, machineId);
        }
        requireMachine(machineId);

        Set<String> placed = new HashSet<>();
        for (Stock stock : repository.itemsFor(machine)) {
            placed.add(stock.getProductId());
        }
        for (DraftChange change : changes) {
            if (!placed.contains(change.productId())) {
                throw new Rejected("선택한 기계에 배치된 상품만 저장할 수 있습니다.");
            }
        }

        if (requestId == null) {
            if (changes.isEmpty()) {
                throw new Rejected("신규 초안에 조정 품목을 한 개 이상 입력하세요.");
            }
            requestId = repository.insertDraft(machineId, "수동조정");
        }
        int changed = repository.saveLines(requestId, changes, repository.savedLines(requestId));
        return new DraftSave(requestId.toPlainString(), changed);
    }

    @Override
    @Transactional
    public RestockResult generateRestock(String store, BigInteger analysisDays, BigInteger targetDays) {
        BigDecimal storeId = new BigDecimal(store);
        Set<BigDecimal> lockedMachines = new HashSet<>();
        for (BigDecimal machineId : repository.machineIds(storeId)) {
            if (repository.lockMachine(machineId) && repository.machineBelongsToStore(machineId, storeId)) {
                lockedMachines.add(machineId.stripTrailingZeros());
            }
        }

        // Read current stock and open requests after acquiring the machine locks.
        Map<BigDecimal, List<Recommendation>> byMachine = new LinkedHashMap<>();
        for (Recommendation line : repository.recommendations(storeId, analysisDays, targetDays)) {
            if (lockedMachines.contains(line.machineId().stripTrailingZeros())) {
                byMachine.computeIfAbsent(line.machineId(), id -> new ArrayList<>()).add(line);
            }
        }

        List<Object[]> rows = new ArrayList<>();
        for (var group : byMachine.entrySet()) {
            BigDecimal requestId = repository.insertDraft(group.getKey(), "자동보충");
            for (Recommendation line : group.getValue()) {
                rows.add(new Object[]{requestId, line.productId(), line.quantity(), "자동 보충 권장량"});
            }
        }
        repository.insertDraftLines(rows);
        return new RestockResult(byMachine.size(), rows.size(), repository.drafts());
    }

    @Override
    @Transactional
    public Confirmation confirm(String machine, String request) {
        BigDecimal requestId = new BigDecimal(request);
        BigDecimal machineId = new BigDecimal(machine);
        requireOpenDraft(requestId, machineId);
        requireMachine(machineId);
        Set<String> stockouts = Set.copyOf(repository.unresolvedStockouts(requestId, machineId));
        try {
            return repository.applyDraft(requestId, stockouts);
        } catch (DataAccessException error) {
            String message = confirmationError(error);
            if (message != null) {
                throw new Rejected(message, error);
            }
            throw error;
        }
    }

    private String confirmationError(DataAccessException error) {
        for (Throwable cause = error.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) {
                return switch (sql.getErrorCode()) {
                    case 20001 -> "재고 부족으로 초안을 확정할 수 없습니다. 현재 수량과 저장된 증감량을 확인하세요.";
                    case 20003 -> "이미 확정된 조정 요청입니다.";
                    case 20004 -> "조정 품목을 한 개 이상 저장하세요.";
                    case 20005 -> "조정 요청을 찾을 수 없습니다.";
                    case 20006 -> "선택한 기계에서 배치가 해제된 상품이 있습니다.";
                    default -> null;
                };
            }
        }
        return null;
    }

    private void requireOpenDraft(BigDecimal requestId, BigDecimal machineId) {
        if (!repository.lockDraft(requestId, machineId)) {
            throw new Rejected("선택한 기계의 작성 중인 초안을 사용하세요.");
        }
    }

    private void requireMachine(BigDecimal machineId) {
        if (!repository.lockMachine(machineId)) {
            throw new Rejected("기계를 찾을 수 없습니다.");
        }
    }
}
