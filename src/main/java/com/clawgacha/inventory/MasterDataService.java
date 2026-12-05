package com.clawgacha.inventory;

import java.util.List;

interface MasterDataService {
    List<Option> supplierOptions();

    List<Option> managerOptions();

    List<Option> storeOptions();

    List<Row> rows(MasterDataSection section);

    boolean save(MasterDataSection section, Row original, MasterDataForm form);

    default boolean isPreview() {
        return false;
    }

    class MissingRow extends RuntimeException {
    }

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

}
