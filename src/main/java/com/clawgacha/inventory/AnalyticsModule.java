package com.clawgacha.inventory;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public enum AnalyticsModule {
    M1("M1", "M1 · 평균 매출 초과 기계",
        "기간 내 전체 기계 평균 매출을 초과하는 기계의 매출과 잔여 총재고를 조회합니다.",
        List.of("지역", "매장", "기계", "종류", "플레이 수", "기간 매출", "잔여재고"),
        sorts("revenueDesc", "기간 매출 높은 순", "revenueAsc", "기간 매출 낮은 순", "stockAsc", "잔여재고 적은 순"),
        "revenueDesc", true, true, false, false, false, false, false, false),
    M2("M2", "M2 · 매장별 운영·재고 현황",
        "매장별 운영·점검·고장 기계 수, 총재고 및 안전재고 미달 품목 수를 집계합니다.",
        List.of("지역", "매장", "운영 기계", "점검 기계", "고장 기계", "총재고", "안전재고 미달 품목"),
        sorts("belowDesc", "안전재고 미달 많은 순", "stockAsc", "총재고 적은 순", "storeAsc", "매장명 순"),
        "belowDesc", false, true, false, false, true, false, false, false),
    M3("M3", "M3 · 기준 지역보다 이용가격이 높은 매장",
        "기준 지역의 기계 평균 이용가격을 넘는 타 지역 매장의 평균 단가와 기계 수를 조회합니다.",
        List.of("지역", "매장", "기계 수", "평균 이용가격", "기준 지역 평균 대비"),
        sorts("avgPriceDesc", "평균 단가 높은 순", "machineCountDesc", "기계 수 많은 순"),
        "avgPriceDesc", false, false, true, false, false, false, false, false),
    M4("M4", "M4 · 지역별 매출 1위 매장",
        "지역별 기간 매출 1위 매장과 담당자명·연락처 및 기간 매출을 조회합니다.",
        List.of("지역", "1위 매장", "담당자", "연락처", "기간 플레이 수", "기간 매출"),
        sorts("revenueDesc", "기간 매출 높은 순", "regionAsc", "지역명 순"),
        "revenueDesc", true, false, false, false, true, false, false, false),
    M5("M5", "M5 · 평균 이상 플레이 상위 N건",
        "평균 플레이 횟수 이상인 기계 중 상위 N건의 플레이 횟수와 매출 순위를 조회합니다.",
        List.of("매출 순위", "매장", "기계", "종류", "플레이 횟수", "성공률", "기간 매출"),
        sorts("revenueDesc", "매출 순위 순", "playsDesc", "플레이 많은 순"),
        "revenueDesc", true, false, false, true, false, false, true, false),
    M6("M6", "M6 · 비정상 기계·저매출 매장",
        "고장·점검 기계가 있고 운영 기계 매출이 지역 평균 미만인 매장을 조회합니다.",
        List.of("지역", "매장", "비정상 기계", "운영 기계", "운영 기계 매출", "지역 평균 운영 매출"),
        sorts("abnormalDesc", "비정상 기계 많은 순", "operatingRevAsc", "운영 매출 낮은 순"),
        "abnormalDesc", true, true, false, false, false, false, false, false),
    M7("M7", "M7 · 인형뽑기·가챠 매출 비중",
        "매장별 인형뽑기·가챠 매출과 비중, 매출 격차를 비교합니다.",
        List.of("지역", "매장", "인형뽑기 매출", "가챠 매출", "총매출", "인형뽑기 비중", "가챠 비중", "매출 격차"),
        sorts("gapDesc", "매출 격차 큰 순", "totalDesc", "총매출 높은 순", "storeAsc", "매장명 순"),
        "gapDesc", true, true, false, false, false, false, false, false),
    M8("M8", "M8 · 고소진·저재고 상품",
        "평균 이상 배출되고 잔여재고가 평균 이하인 상품과 공급업체·배치 기계 수를 조회합니다.",
        List.of("상품명", "상품종류", "공급업체", "업체 연락처", "기간 배출 수", "총 잔여재고", "배치 기계 수"),
        sorts("dischargedDesc", "배출 많은 순", "stockAsc", "잔여재고 적은 순"),
        "dischargedDesc", true, false, false, false, false, true, false, false),
    M9("M9", "M9 · 인형뽑기 성공률 편차",
        "최소 플레이 수를 충족한 인형뽑기 기계의 목표·실측 성공률과 편차(%p)를 조회합니다. 이상 여부는 반올림 전 편차로 판정합니다.",
        List.of("매장", "기계ID", "기계", "현재상태", "플레이 수", "성공 수", "목표성공률", "실측성공률", "편차(%p)", "진단 결과"),
        sorts("deviationDesc", "편차 절댓값 큰 순", "deviationAsc", "편차 낮은 순", "playsDesc", "플레이 많은 순"),
        "deviationDesc", true, false, false, true, false, false, false, true);

    private final String code;
    private final String title;
    private final String description;
    private final List<String> columns;
    private final Map<String, String> sorts;
    private final String defaultSort;
    private final boolean usesPeriod;
    private final boolean usesRegion;
    private final boolean usesBaseRegion;
    private final boolean usesStore;
    private final boolean usesMachineType;
    private final boolean usesProductType;
    private final boolean usesTopN;
    private final boolean usesMinPlaysAndDeviation;

    AnalyticsModule(String code, String title, String description, List<String> columns,
                    Map<String, String> sorts, String defaultSort,
                    boolean usesPeriod, boolean usesRegion, boolean usesBaseRegion,
                    boolean usesStore, boolean usesMachineType, boolean usesProductType,
                    boolean usesTopN, boolean usesMinPlaysAndDeviation) {
        this.code = code;
        this.title = title;
        this.description = description;
        this.columns = columns;
        this.sorts = sorts;
        this.defaultSort = defaultSort;
        this.usesPeriod = usesPeriod;
        this.usesRegion = usesRegion;
        this.usesBaseRegion = usesBaseRegion;
        this.usesStore = usesStore;
        this.usesMachineType = usesMachineType;
        this.usesProductType = usesProductType;
        this.usesTopN = usesTopN;
        this.usesMinPlaysAndDeviation = usesMinPlaysAndDeviation;
    }

    public static AnalyticsModule fromCode(String code) {
        if (code == null || code.isBlank()) {
            return M1;
        }
        for (AnalyticsModule module : values()) {
            if (module.code.equalsIgnoreCase(code.strip())) {
                return module;
            }
        }
        return null;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public List<String> getColumns() {
        return columns;
    }

    public Map<String, String> getSorts() {
        return sorts;
    }

    public String getDefaultSort() {
        return defaultSort;
    }

    public boolean isUsesPeriod() {
        return usesPeriod;
    }

    public boolean isUsesRegion() {
        return usesRegion;
    }

    public boolean isUsesBaseRegion() {
        return usesBaseRegion;
    }

    public boolean isUsesStore() {
        return usesStore;
    }

    public boolean isUsesMachineType() {
        return usesMachineType;
    }

    public boolean isUsesProductType() {
        return usesProductType;
    }

    public boolean isUsesTopN() {
        return usesTopN;
    }

    public boolean isUsesMinPlaysAndDeviation() {
        return usesMinPlaysAndDeviation;
    }

    private static Map<String, String> sorts(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }
}
