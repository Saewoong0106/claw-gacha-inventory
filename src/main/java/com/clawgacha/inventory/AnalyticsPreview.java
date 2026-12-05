package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Profile("!oracle")
@Component
class AnalyticsPreview implements AnalyticsService {
    private static final LocalDate SAMPLE_DATE = LocalDate.of(2026, 11, 2);
    private static final List<StoreItem> STORES = List.of(
        new StoreItem("1", "테스트매장", "부산"), new StoreItem("2", "예시 동의점", "부산"),
        new StoreItem("3", "예시 서울점", "서울"));
    private static final int PLAYS = 10;
    private static final int SUCCESSES = 2;

    @Override
    public List<StoreItem> stores() {
        return STORES;
    }

    @Override
    public List<String> regions() {
        return List.of("부산", "서울");
    }

    @Override
    public List<String> productTypes() {
        return List.of("키링");
    }

    @Override
    public boolean hasStore(String storeId) {
        return STORES.stream().anyMatch(store -> store.id().equals(storeId));
    }

    @Override
    public OverviewReport overview(OverviewQuery query) {
        boolean sampleStore = accepts(query.storeId(), "1");
        boolean claw = accepts(query.machineType(), "인형뽑기");
        boolean gacha = accepts(query.machineType(), "가챠");
        boolean samplePlay = sampleStore && claw && includesSampleDate(query.startDate(), query.endDate());
        var stockAlerts = sampleStore && claw ? List.of(new StockAlertRow("테스트매장", "인형뽑기 A", "인형뽑기",
            "토끼 인형 키링", BigInteger.ZERO, BigInteger.valueOf(5), "품절")) : List.<StockAlertRow>of();
        var machineAlerts = accepts(query.storeId(), "2") && claw
            ? List.of(new MachineAlertRow("예시 동의점", "인형뽑기 C", "인형뽑기", "점검", BigInteger.ZERO))
            : List.<MachineAlertRow>of();
        var recent = samplePlay ? List.of(new RecentPlayRow("2026-11-02 14:30:00", "테스트매장", "인형뽑기 A",
            "인형뽑기", "곰 인형 키링", "성공", "1,000원")) : List.<RecentPlayRow>of();
        int operating = sampleStore ? (claw ? 1 : 0) + (gacha ? 1 : 0) : 0;
        return new OverviewReport(operating, machineAlerts.size(), 0, samplePlay ? PLAYS : 0,
            samplePlay ? SUCCESSES : 0, samplePlay ? "20%" : "기록 없음", samplePlay ? "10,000원" : "0원",
            stockAlerts, machineAlerts, recent);
    }

    @Override
    public ModuleReport runModule(ModuleQuery query) {
        AnalyticsModule module = query.module();
        boolean inPeriod = includesSampleDate(query.startDate(), query.endDate());
        boolean busan = accepts(query.region(), "부산");
        boolean firstStore = accepts(query.storeId(), "1");
        boolean claw = accepts(query.machineType(), "인형뽑기");
        List<ModuleRow> rows = switch (module) {
            case M1 -> example(inPeriod && busan, "부산", "테스트매장", "인형뽑기 A", "인형뽑기", "10", "10000", "14");
            case M2 -> example(busan, "부산", "테스트매장", query.machineType() == null || query.machineType().isBlank() ? "2" : "1",
                "0", "0", claw ? "14" : "4", "1");
            case M3 -> example("부산".equals(query.baseRegion()), "서울", "예시 서울점", "2", "2500", "1000");
            case M4 -> example(claw, "부산", "테스트매장", "샘플담당자", "000-0000-0002",
                inPeriod ? "10" : "0", inPeriod ? "10000" : "0");
            case M5 -> example(firstStore, "1", "테스트매장", "인형뽑기 A", "인형뽑기", inPeriod ? "10" : "0",
                inPeriod ? "20%" : "기록 없음", inPeriod ? "10000" : "0");
            case M6 -> example(inPeriod && busan, "부산", "예시 동의점", "1", "0", "0", "5000");
            case M7 -> example(busan, "부산", "테스트매장", inPeriod ? "10000" : "0", "0",
                inPeriod ? "10000" : "0", inPeriod ? "100%" : "0%", "0%", inPeriod ? "10000" : "0");
            case M8 -> example(inPeriod, "곰 인형 키링", "키링", "샘플공급사", "000-0000-0001", "2", "14", "2");
            case M9 -> diagnose(new DiagnosisQuery(query.storeId(), query.startDate(), query.endDate(),
                    query.minPlays(), query.allowedDeviation(), query.sort())).rows().stream()
                .filter(row -> row.playCount() >= query.minPlays()).map(DiagnosisRow::toModuleRow).toList();
        };
        return new ModuleReport(module, module.getColumns(), rows);
    }

    @Override
    public DiagnosisReport diagnose(DiagnosisQuery query) {
        if (!accepts(query.storeId(), "1")) {
            return DiagnosisReport.fromRows(List.of());
        }
        boolean inPeriod = includesSampleDate(query.startDate(), query.endDate());
        long plays = inPeriod ? PLAYS : 0;
        boolean enough = plays >= query.minPlays();
        boolean anomaly = enough && BigDecimal.valueOf(15).compareTo(query.allowedDeviation()) > 0;
        String judgment = !enough ? "표본 미달" : (anomaly ? "과소 당첨" : "정상");
        return DiagnosisReport.fromRows(List.of(new DiagnosisRow("테스트매장", "101", "인형뽑기 A", "운영",
            plays, inPeriod ? SUCCESSES : 0, "35%", inPeriod ? "20%" : "기록 없음",
            inPeriod ? "-15" : "기록 없음", anomaly, judgment)));
    }

    @Override
    public InspectionOutcome transitionToInspection(DiagnosisQuery query, List<String> machineIds) {
        int requested = (int) machineIds.stream().distinct().count();
        return new InspectionOutcome(requested, 0, requested);
    }

    @Override
    public boolean isPreview() {
        return true;
    }

    private static boolean accepts(String filter, String value) {
        return filter == null || filter.isBlank() || filter.equals(value);
    }

    private static boolean includesSampleDate(LocalDate start, LocalDate end) {
        return (start == null || !start.isAfter(SAMPLE_DATE)) && (end == null || !end.isBefore(SAMPLE_DATE));
    }

    private static List<ModuleRow> example(boolean include, String... cells) {
        return include ? List.of(new ModuleRow(List.of(cells))) : List.of();
    }
}
