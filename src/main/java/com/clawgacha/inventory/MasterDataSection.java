package com.clawgacha.inventory;

import java.util.List;

enum MasterDataSection {
    SUPPLIER("supplier", "공급업체", "업체명", 50, List.of("업체 ID", "업체명", "연락처", "주소")),
    MANAGER("manager", "담당자", "담당자 이름", 20, List.of("담당자 ID", "담당자 이름")),
    CONTACT("contact", "연락처", "", 0, List.of("담당자", "연락처")),
    STORE("store", "매장", "매장명", 50, List.of("매장 ID", "매장명", "상세주소", "지역명", "오픈", "마감", "담당자")),
    MACHINE("machine", "기계", "기계 이름", 50, List.of("기계 ID", "기계 이름", "매장", "기계 종류", "이용가격", "상태", "목표성공률")),
    PRODUCT("product", "상품", "상품명", 50, List.of("상품 ID", "상품명", "상품 종류", "공급업체", "재고 배치"));

    private final String key;
    private final String label;
    private final String nameLabel;
    private final int nameLength;
    private final List<String> columns;

    MasterDataSection(String key, String label, String nameLabel, int nameLength, List<String> columns) {
        this.key = key;
        this.label = label;
        this.nameLabel = nameLabel;
        this.nameLength = nameLength;
        this.columns = columns;
    }

    public String getKey() {
        return key;
    }

    public String getLabel() {
        return label;
    }

    public String getNameLabel() {
        return nameLabel;
    }

    public int getNameLength() {
        return nameLength;
    }

    public List<String> getColumns() {
        return columns;
    }
}
