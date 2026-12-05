package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Profile("oracle")
@Service
class OracleAnalyticsService implements AnalyticsService {
    private final AnalyticsRepository reports;
    private final InventoryRepository inventory;

    OracleAnalyticsService(AnalyticsRepository reports, InventoryRepository inventory) {
        this.reports = reports;
        this.inventory = inventory;
    }

    @Override
    public List<StoreItem> stores() {
        return reports.stores();
    }

    @Override
    public List<String> regions() {
        return reports.regions();
    }

    @Override
    public List<String> productTypes() {
        return reports.productTypes();
    }

    @Override
    public boolean hasStore(String storeId) {
        return reports.hasStore(storeId);
    }

    @Override
    public OverviewReport overview(OverviewQuery query) {
        return reports.overview(query);
    }

    @Override
    public ModuleReport runModule(ModuleQuery query) {
        return reports.runModule(query);
    }

    @Override
    public DiagnosisReport diagnose(DiagnosisQuery query) {
        return DiagnosisReport.fromRows(reports.diagnosisRows(query, false));
    }

    @Override
    @Transactional
    public InspectionOutcome transitionToInspection(DiagnosisQuery query, List<String> machineIds) {
        Set<BigDecimal> requested = new TreeSet<>();
        for (String id : machineIds) {
            BigDecimal machineId = AnalyticsSql.idValue(id);
            if (machineId == null) {
                throw new Rejected("유효한 기계를 선택하세요.");
            }
            requested.add(machineId);
        }
        if (requested.isEmpty()) {
            throw new Rejected("점검으로 전환할 기계를 선택하세요.");
        }
        Set<BigDecimal> locked = new TreeSet<>();
        // Play registration and correction also lock the machine before recording a stock change.
        for (BigDecimal id : requested) {
            if (inventory.lockMachine(id)) {
                locked.add(id);
            }
        }
        Set<BigDecimal> eligible = new TreeSet<>();
        for (DiagnosisRow row : reports.diagnosisRows(query, true)) {
            BigDecimal id = AnalyticsSql.idValue(row.machineId());
            if (row.isInspectable() && locked.contains(id)) {
                eligible.add(id);
            }
        }
        int changed = 0;
        for (BigDecimal id : eligible) {
            changed += reports.transitionToInspection(id);
        }
        return new InspectionOutcome(requested.size(), changed, requested.size() - changed);
    }
}
