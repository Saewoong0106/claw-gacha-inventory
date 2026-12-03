package com.clawgacha.inventory;

import java.util.List;
import org.springframework.stereotype.Component;

@Component
class MasterDataPreview {
    private static final Option SUPPLIER = new Option("1", "예시 공급업체");
    private static final Option MANAGER = new Option("1", "예시 담당자");
    private static final Option STORE = new Option("1", "예시 매장");

    static class Option {
        private final String id;
        private final String label;

        Option(String id, String label) {
            this.id = id;
            this.label = label;
        }

        public String getId() {
            return id;
        }

        public String getLabel() {
            return label;
        }
    }

    static class Row {
        private final String key;
        private final List<String> cells;
        private final MasterDataForm form;

        Row(String key, List<String> cells, MasterDataForm form) {
            this.key = key;
            this.cells = cells;
            this.form = form;
        }

        public String getKey() {
            return key;
        }

        public List<String> getCells() {
            return cells;
        }

        public MasterDataForm getForm() {
            return form;
        }
    }

    List<Option> supplierOptions() {
        return List.of(SUPPLIER);
    }

    List<Option> managerOptions() {
        return List.of(MANAGER);
    }

    List<Option> storeOptions() {
        return List.of(STORE);
    }

    List<Row> rows(MasterDataSection section) {
        if (section == MasterDataSection.SUPPLIER) {
            return List.of(supplier());
        }
        if (section == MasterDataSection.MANAGER) {
            return List.of(manager());
        }
        if (section == MasterDataSection.CONTACT) {
            return List.of(contact());
        }
        if (section == MasterDataSection.STORE) {
            return List.of(store());
        }
        if (section == MasterDataSection.MACHINE) {
            return List.of(
                machine("1", "예시 인형뽑기", "인형뽑기", "25.50"),
                machine("2", "예시 가챠", "가챠", null)
            );
        }
        return List.of(product());
    }

    private Row supplier() {
        MasterDataForm form = new MasterDataForm();
        form.setName(SUPPLIER.getLabel());
        form.setPhone("051-000-0100");
        form.setAddress("부산 예시로 10");
        return new Row(SUPPLIER.getId(), List.of(SUPPLIER.getId(), form.getName(), form.getPhone(), form.getAddress()), form);
    }

    private Row manager() {
        MasterDataForm form = new MasterDataForm();
        form.setName(MANAGER.getLabel());
        return new Row(MANAGER.getId(), List.of(MANAGER.getId(), form.getName()), form);
    }

    private Row contact() {
        MasterDataForm form = new MasterDataForm();
        form.setManagerId(MANAGER.getId());
        form.setPhone("010-0000-0101");
        return new Row(MANAGER.getId() + "-" + form.getPhone(), List.of(MANAGER.getLabel(), form.getPhone()), form);
    }

    private Row store() {
        MasterDataForm form = new MasterDataForm();
        form.setName(STORE.getLabel());
        form.setAddress("부산 예시로 20");
        form.setRegion("부산");
        form.setOpensAt("10:00");
        form.setClosesAt("22:00");
        form.setManagerId(MANAGER.getId());
        return new Row(STORE.getId(), List.of(STORE.getId(), form.getName(), form.getAddress(), form.getRegion(),
            form.getOpensAt(), form.getClosesAt(), MANAGER.getLabel()), form);
    }

    private Row machine(String id, String name, String type, String targetWinRate) {
        MasterDataForm form = new MasterDataForm();
        form.setName(name);
        form.setStoreId(STORE.getId());
        form.setMachineType(type);
        form.setPrice("1000");
        form.setStatus("운영");
        form.setTargetWinRate(targetWinRate);
        return new Row(id, List.of(id, form.getName(), STORE.getLabel(), form.getMachineType(), form.getPrice(),
            form.getStatus(), targetWinRate == null ? "해당 없음" : targetWinRate + "%"), form);
    }

    private Row product() {
        MasterDataForm form = new MasterDataForm();
        form.setName("예시 곰 인형");
        form.setProductType("인형");
        form.setSupplierId(SUPPLIER.getId());
        return new Row("1", List.of("1", form.getName(), form.getProductType(), SUPPLIER.getLabel()), form);
    }
}
