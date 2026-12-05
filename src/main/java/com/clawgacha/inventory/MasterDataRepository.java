package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.stereotype.Repository;

import com.clawgacha.inventory.MasterDataService.MissingRow;
import com.clawgacha.inventory.MasterDataService.Option;
import com.clawgacha.inventory.MasterDataService.Row;

import static java.sql.Types.NUMERIC;

@Profile("oracle")
@Repository
class MasterDataRepository {
    private final JdbcTemplate jdbc;

    MasterDataRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Option> supplierOptions() {
        return options("SELECT 업체ID, 업체명 FROM 공급업체 ORDER BY 업체ID");
    }

    List<Option> managerOptions() {
        return options("SELECT 담당자ID, 담당자이름 FROM 담당자 ORDER BY 담당자ID");
    }

    List<Option> storeOptions() {
        return options("SELECT 매장ID, 매장명 FROM 매장 ORDER BY 매장ID");
    }

    private List<Option> options(String sql) {
        return jdbc.query(sql, (row, i) ->
            new Option(row.getBigDecimal(1).stripTrailingZeros().toPlainString(), row.getString(2)));
    }

    List<Row> rows(MasterDataSection section) {
        String sql = switch (section) {
            case SUPPLIER -> "SELECT t.* FROM 공급업체 t ORDER BY t.업체ID";
            case MANAGER -> "SELECT t.* FROM 담당자 t ORDER BY t.담당자ID";
            case CONTACT -> """
                SELECT t.*, m.담당자이름 AS 관련이름
                FROM 담당자연락처 t JOIN 담당자 m ON m.담당자ID = t.담당자ID
                ORDER BY t.담당자ID, t.담당자연락처
                """;
            case STORE -> """
                SELECT t.*, m.담당자이름 AS 관련이름
                FROM 매장 t JOIN 담당자 m ON m.담당자ID = t.담당자ID ORDER BY t.매장ID
                """;
            case MACHINE -> """
                SELECT t.*, s.매장명 AS 관련이름
                FROM 기계 t JOIN 매장 s ON s.매장ID = t.매장ID ORDER BY t.기계ID
                """;
            case PRODUCT -> """
                SELECT t.*, s.업체명 AS 관련이름,
                    CASE WHEN EXISTS (SELECT 1 FROM 재고 r WHERE r.상품ID = t.상품ID)
                         THEN '배치됨' ELSE '미배치' END AS 배치여부
                FROM 상품 t JOIN 공급업체 s ON s.업체ID = t.업체ID ORDER BY t.상품ID
                """;
        };
        return jdbc.query(sql, (row, i) -> masterRow(section, row));
    }

    void insert(MasterDataSection section, MasterDataForm form) {
        Table table = table(section);
        Map<String, Object> values = fields(section, form);
        if (table.sequence() != null) {
            BigDecimal id = jdbc.queryForObject("SELECT " + table.sequence() + ".NEXTVAL FROM dual", BigDecimal.class);
            values.put(table.idColumn(), id);
        }
        String placeholders = String.join(", ", Collections.nCopies(values.size(), "?"));
        jdbc.update("INSERT INTO " + table.name() + " (" + String.join(", ", values.keySet())
            + ") VALUES (" + placeholders + ")", bindValues(section, values));
    }

    boolean update(MasterDataSection section, Row original, MasterDataForm form) {
        Table table = table(section);
        String where = " WHERE " + table.idColumn() + " = ?";
        List<Object> keys = new ArrayList<>();
        if (section == MasterDataSection.CONTACT) {
            where += " AND 담당자연락처 = ?";
            keys.add(new BigDecimal(original.getForm().getManagerId()));
            keys.add(original.getForm().getPhone());
        } else {
            keys.add(new BigDecimal(original.getKey()));
        }

        String select = "SELECT * FROM " + table.name() + where;
        MasterDataForm current = jdbc.query(select + " FOR UPDATE", (row, i) -> readForm(section, row),
            keys.toArray()).stream().findFirst().orElseThrow(MissingRow::new);
        Map<String, Object> previous = fields(section, current);
        Map<String, Object> changed = fields(section, form);
        changed.entrySet().removeIf(entry -> Objects.equals(entry.getValue(), previous.get(entry.getKey())));
        if (changed.isEmpty()) {
            return false;
        }
        List<String> assignments = changed.keySet().stream().map(column -> column + " = ?").toList();
        List<Object> values = new ArrayList<>(Arrays.asList(bindValues(section, changed)));
        values.addAll(keys);
        if (jdbc.update("UPDATE " + table.name() + " SET " + String.join(", ", assignments) + where,
                values.toArray()) != 1) {
            throw new MissingRow();
        }
        return true;
    }

    private Object[] bindValues(MasterDataSection section, Map<String, Object> fields) {
        if (section == MasterDataSection.MACHINE && fields.containsKey("목표성공률")) {
            fields.put("목표성공률", new SqlParameterValue(NUMERIC, fields.get("목표성공률")));
        }
        return fields.values().toArray();
    }

    private Map<String, Object> fields(MasterDataSection section, MasterDataForm form) {
        Map<String, Object> values = new LinkedHashMap<>();
        switch (section) {
            case SUPPLIER -> {
                values.put("업체명", form.getName());
                values.put("업체연락처", form.getPhone());
                values.put("주소", form.getAddress());
            }
            case MANAGER -> values.put("담당자이름", form.getName());
            case CONTACT -> {
                values.put("담당자ID", new BigDecimal(form.getManagerId()));
                values.put("담당자연락처", form.getPhone());
            }
            case STORE -> {
                values.put("매장명", form.getName());
                values.put("상세주소", form.getAddress());
                values.put("지역명", form.getRegion());
                values.put("오픈시간", form.getOpensAt());
                values.put("마감시간", form.getClosesAt());
                values.put("담당자ID", new BigDecimal(form.getManagerId()));
            }
            case MACHINE -> {
                values.put("기계이름", form.getName());
                values.put("매장ID", new BigDecimal(form.getStoreId()));
                values.put("기계종류", form.getMachineType());
                values.put("이용가격", new BigDecimal(form.getPrice()));
                values.put("현재상태", form.getStatus());
                values.put("목표성공률", "가챠".equals(form.getMachineType()) || form.getTargetWinRate() == null
                    ? null : new BigDecimal(form.getTargetWinRate()).stripTrailingZeros());
            }
            case PRODUCT -> {
                values.put("상품명", form.getName());
                values.put("상품종류", form.getProductType());
                values.put("업체ID", new BigDecimal(form.getSupplierId()));
            }
        }
        return values;
    }

    private MasterDataForm readForm(MasterDataSection section, ResultSet row) throws SQLException {
        MasterDataForm form = new MasterDataForm();
        switch (section) {
            case SUPPLIER -> {
                form.setName(row.getString("업체명"));
                form.setPhone(row.getString("업체연락처"));
                form.setAddress(row.getString("주소"));
            }
            case MANAGER -> form.setName(row.getString("담당자이름"));
            case CONTACT -> {
                form.setManagerId(id(row, "담당자ID"));
                form.setPhone(row.getString("담당자연락처"));
            }
            case STORE -> {
                form.setName(row.getString("매장명"));
                form.setAddress(row.getString("상세주소"));
                form.setRegion(row.getString("지역명"));
                form.setOpensAt(row.getString("오픈시간"));
                form.setClosesAt(row.getString("마감시간"));
                form.setManagerId(id(row, "담당자ID"));
            }
            case MACHINE -> {
                form.setName(row.getString("기계이름"));
                form.setStoreId(id(row, "매장ID"));
                form.setMachineType(row.getString("기계종류"));
                form.setPrice(id(row, "이용가격"));
                form.setStatus(row.getString("현재상태"));
                BigDecimal rate = row.getBigDecimal("목표성공률");
                form.setTargetWinRate(rate == null ? null : rate.toPlainString());
            }
            case PRODUCT -> {
                form.setName(row.getString("상품명"));
                form.setProductType(row.getString("상품종류"));
                form.setSupplierId(id(row, "업체ID"));
            }
        }
        return form;
    }

    private Row masterRow(MasterDataSection section, ResultSet row) throws SQLException {
        MasterDataForm form = readForm(section, row);
        String key = id(row, table(section).idColumn());
        List<String> cells = switch (section) {
            case SUPPLIER -> List.of(key, form.getName(), form.getPhone(), form.getAddress());
            case MANAGER -> List.of(key, form.getName());
            case CONTACT -> List.of(row.getString("관련이름"), form.getPhone());
            case STORE -> List.of(key, form.getName(), form.getAddress(), form.getRegion(),
                form.getOpensAt(), form.getClosesAt(), row.getString("관련이름"));
            case MACHINE -> List.of(key, form.getName(), row.getString("관련이름"), form.getMachineType(),
                form.getPrice(), form.getStatus(),
                form.getTargetWinRate() == null ? "해당 없음" : form.getTargetWinRate() + "%");
            case PRODUCT -> List.of(key, form.getName(), form.getProductType(), row.getString("관련이름"), row.getString("배치여부"));
        };
        if (section == MasterDataSection.CONTACT) {
            key += "-" + form.getPhone();
        }
        return new Row(key, cells, form);
    }

    private String id(ResultSet row, String column) throws SQLException {
        return row.getBigDecimal(column).stripTrailingZeros().toPlainString();
    }

    private Table table(MasterDataSection section) {
        return switch (section) {
            case SUPPLIER -> new Table("공급업체", "업체ID", "seq_supplier_id");
            case MANAGER -> new Table("담당자", "담당자ID", "seq_manager_id");
            case CONTACT -> new Table("담당자연락처", "담당자ID", null);
            case STORE -> new Table("매장", "매장ID", "seq_store_id");
            case MACHINE -> new Table("기계", "기계ID", "seq_machine_id");
            case PRODUCT -> new Table("상품", "상품ID", "seq_product_id");
        };
    }

    private record Table(String name, String idColumn, String sequence) {
    }
}
