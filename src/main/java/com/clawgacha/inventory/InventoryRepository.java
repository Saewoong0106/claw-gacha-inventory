package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.clawgacha.inventory.InventoryService.AppliedLine;
import com.clawgacha.inventory.InventoryService.Confirmation;
import com.clawgacha.inventory.InventoryService.DraftChange;
import com.clawgacha.inventory.InventoryService.Machine;
import com.clawgacha.inventory.InventoryService.SavedDraft;
import com.clawgacha.inventory.InventoryService.SavedLine;
import com.clawgacha.inventory.InventoryService.Stock;
import com.clawgacha.inventory.InventoryService.Store;

@Profile("oracle")
@Repository
class InventoryRepository {
    private static final String MACHINE_COLUMNS = "m.기계ID, m.기계이름, s.매장ID, s.매장명";
    private static final String MACHINE_FROM = " FROM 기계 m JOIN 매장 s ON s.매장ID = m.매장ID";
    private static final String STOCK_SELECT = "SELECT " + MACHINE_COLUMNS + """
        , r.상품ID, p.상품명, r.수량, r.안전재고,
          TO_CHAR(r.마지막갱신일시, 'YYYY-MM-DD HH24:MI') AS 갱신시각
        """ + MACHINE_FROM + """
         JOIN 재고 r ON r.기계ID = m.기계ID
         JOIN 상품 p ON p.상품ID = r.상품ID
        """;
    private static final String REQUEST_COLUMNS = MACHINE_COLUMNS + ", q.요청ID, q.요청유형";
    private static final String REQUEST_FROM = MACHINE_FROM + " JOIN 재고조정요청 q ON q.기계ID = m.기계ID";
    private static final Map<String, String> STOCK_SORTS = Map.of(
        "quantityAsc", "r.수량 ASC", "quantityDesc", "r.수량 DESC", "updatedDesc", "r.마지막갱신일시 DESC");

    private final JdbcTemplate jdbc;

    InventoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<BigDecimal> findQuantity(long machineId, long productId) {
        return jdbc.query("""
            SELECT 수량
            FROM 재고
            WHERE 기계ID = ? AND 상품ID = ?
            """, (row, index) -> row.getBigDecimal("수량"), machineId, productId)
            .stream()
            .findFirst();
    }

    List<Store> stores() {
        return jdbc.query("SELECT 매장ID, 매장명 FROM 매장 ORDER BY 매장ID", (row, i) -> store(row));
    }

    List<Machine> machines() {
        return jdbc.query("SELECT " + MACHINE_COLUMNS + MACHINE_FROM + " ORDER BY m.기계ID",
            (row, i) -> machine(row));
    }

    boolean hasStore(String id) {
        BigDecimal key = parseId(id);
        return key != null && !jdbc.queryForList("SELECT 1 FROM 매장 WHERE 매장ID = ?", Integer.class, key).isEmpty();
    }

    Machine findMachine(String id) {
        BigDecimal key = parseId(id);
        if (key == null) {
            return null;
        }
        return jdbc.query("SELECT " + MACHINE_COLUMNS + MACHINE_FROM + " WHERE m.기계ID = ?",
            (row, i) -> machine(row), key).stream().findFirst().orElse(null);
    }

    List<SavedDraft> drafts() {
        return jdbc.query("SELECT " + REQUEST_COLUMNS + REQUEST_FROM + " WHERE q.상태 = '작성중' ORDER BY q.요청ID DESC",
            (row, i) -> new SavedDraft(id(row, "요청ID"), machine(row), List.of(), row.getString("요청유형")));
    }

    SavedDraft findDraft(String id) {
        BigDecimal key = parseId(id);
        if (key == null) {
            return null;
        }
        return jdbc.query("SELECT " + REQUEST_COLUMNS + ", d.상품ID, d.증감량, d.사유" + REQUEST_FROM + """
             LEFT JOIN 재고조정상세 d ON d.요청ID = q.요청ID
             WHERE q.요청ID = ? AND q.상태 = '작성중'
             ORDER BY d.상품ID
            """, rows -> {
                if (!rows.next()) {
                    return null;
                }
                Machine machine = machine(rows);
                String type = rows.getString("요청유형");
                Map<String, SavedLine> lines = new LinkedHashMap<>();
                do {
                    readLine(rows, lines);
                } while (rows.next());
                return new SavedDraft(id, machine, List.copyOf(lines.values()), type);
            }, key);
    }

    List<Stock> itemsFor(String machineId) {
        BigDecimal key = parseId(machineId);
        if (key == null) {
            return List.of();
        }
        return jdbc.query(STOCK_SELECT + " WHERE m.기계ID = ? ORDER BY r.상품ID", (row, i) -> stock(row), key);
    }

    List<Stock> search(InventoryForms.Search filter, BigInteger maxQuantity) {
        String order = STOCK_SORTS.get(filter.getSort());
        if (order == null) {
            throw new IllegalArgumentException("Unknown inventory sort");
        }
        List<String> conditions = new ArrayList<>();
        List<Object> arguments = new ArrayList<>();
        if (filter.getStoreId() != null && !filter.getStoreId().isBlank()) {
            conditions.add("s.매장ID = ?");
            arguments.add(new BigDecimal(filter.getStoreId()));
        }
        if (filter.getMachineId() != null && !filter.getMachineId().isBlank()) {
            conditions.add("m.기계ID = ?");
            arguments.add(new BigDecimal(filter.getMachineId()));
        }
        if (filter.getProductName() != null && !filter.getProductName().isBlank()) {
            conditions.add("p.상품명 LIKE ? ESCAPE '!'");
            String term = filter.getProductName().strip();
            if (term.codePointCount(0, term.length()) > 50) {
                return List.of();
            }
            arguments.add("%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
        }
        // Oracle NUMBER cannot reach 10^126. A larger upper bound includes every stored quantity.
        if (maxQuantity != null && maxQuantity.toString().length() <= 126) {
            conditions.add("r.수량 <= ?");
            arguments.add(new BigDecimal(maxQuantity));
        }
        if (filter.isBelowSafetyStock()) {
            conditions.add("r.수량 < r.안전재고");
        }
        String where = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        return jdbc.query(STOCK_SELECT + where + " ORDER BY " + order + ", m.기계ID, r.상품ID",
            (row, i) -> stock(row), arguments.toArray());
    }

    List<BigDecimal> machineIds(BigDecimal storeId) {
        return jdbc.queryForList("SELECT 기계ID FROM 기계 WHERE 매장ID = ? ORDER BY 기계ID",
            BigDecimal.class, storeId);
    }

    boolean lockMachine(BigDecimal machineId) {
        return !jdbc.queryForList("SELECT 기계ID FROM 기계 WHERE 기계ID = ? FOR UPDATE",
            BigDecimal.class, machineId).isEmpty();
    }

    boolean machineBelongsToStore(BigDecimal machineId, BigDecimal storeId) {
        return !jdbc.queryForList("SELECT 1 FROM 기계 WHERE 기계ID = ? AND 매장ID = ?",
            Integer.class, machineId, storeId).isEmpty();
    }

    boolean lockDraft(BigDecimal requestId, BigDecimal machineId) {
        if (jdbc.queryForList("SELECT 요청ID FROM 재고조정요청 WHERE 요청ID = ? AND 기계ID = ? FOR UPDATE",
                BigDecimal.class, requestId, machineId).isEmpty()) {
            return false;
        }
        return "작성중".equals(jdbc.queryForObject("SELECT 상태 FROM 재고조정요청 WHERE 요청ID = ?",
            String.class, requestId));
    }

    Map<String, SavedLine> savedLines(BigDecimal requestId) {
        return jdbc.query("SELECT 상품ID, 증감량, 사유 FROM 재고조정상세 WHERE 요청ID = ?", rows -> {
            Map<String, SavedLine> lines = new LinkedHashMap<>();
            while (rows.next()) {
                readLine(rows, lines);
            }
            return lines;
        }, requestId);
    }

    BigDecimal insertDraft(BigDecimal machineId, String type) {
        BigDecimal requestId = jdbc.queryForObject("SELECT seq_stock_request_id.NEXTVAL FROM dual", BigDecimal.class);
        jdbc.update("INSERT INTO 재고조정요청 (요청ID, 기계ID, 요청유형) VALUES (?, ?, ?)", requestId, machineId, type);
        return requestId;
    }

    void insertDraftLines(List<Object[]> rows) {
        batch("""
            INSERT INTO 재고조정상세 (요청ID, 상품ID, 증감량, 사유) VALUES (?, ?, ?, ?)
            """, rows);
    }

    int saveLines(BigDecimal requestId, List<DraftChange> changes, Map<String, SavedLine> saved) {
        List<Object[]> inserts = new ArrayList<>();
        Map<String, List<Object[]>> updates = new LinkedHashMap<>();
        for (DraftChange change : changes) {
            BigDecimal productId = new BigDecimal(change.productId());
            BigDecimal delta = new BigDecimal(change.delta());
            SavedLine old = saved.get(change.productId());
            if (old == null) {
                inserts.add(new Object[]{requestId, productId, delta, change.reason()});
                continue;
            }
            List<String> set = new ArrayList<>();
            List<Object> parameters = new ArrayList<>();
            if (!old.getDelta().equals(change.delta())) {
                set.add("증감량 = ?");
                parameters.add(delta);
            }
            if (!Objects.equals(old.getReason(), change.reason())) {
                set.add("사유 = ?");
                parameters.add(change.reason());
            }
            if (!set.isEmpty()) {
                parameters.add(requestId);
                parameters.add(productId);
                updates.computeIfAbsent(String.join(", ", set), key -> new ArrayList<>()).add(parameters.toArray());
            }
        }

        insertDraftLines(inserts);
        int changed = inserts.size();
        for (var group : updates.entrySet()) {
            batch("UPDATE 재고조정상세 SET " + group.getKey() + " WHERE 요청ID = ? AND 상품ID = ?", group.getValue());
            changed += group.getValue().size();
        }
        return changed;
    }

    private void batch(String sql, List<Object[]> rows) {
        if (rows.isEmpty()) {
            return;
        }
        int[] counts = jdbc.batchUpdate(sql, rows);
        if (counts.length != rows.size()) {
            throw new DataIntegrityViolationException("Unexpected stock draft batch result size");
        }
        for (int count : counts) {
            if (count != 1 && count != Statement.SUCCESS_NO_INFO) {
                throw new DataIntegrityViolationException("A stock draft batch statement did not save a row");
            }
        }
    }

    List<Recommendation> recommendations(BigDecimal storeId, BigInteger analysisDays, BigInteger targetDays) {
        return jdbc.query("""
            WITH inputs AS (SELECT ? AS store_id, ? AS analysis_days, ? AS target_days, SYSDATE AS as_of FROM dual),
            required AS (
                SELECT r.기계ID, r.상품ID,
                    GREATEST(r.안전재고 - r.수량,
                        CEIL(COUNT(p.기계ID) * i.target_days / i.analysis_days) - r.수량) AS 권장량
                FROM inputs i
                JOIN 기계 m ON m.매장ID = i.store_id
                JOIN 재고 r ON r.기계ID = m.기계ID
                LEFT JOIN 플레이기록 p ON p.기계ID = r.기계ID AND p.상품ID = r.상품ID
                    AND p.결과상태 = '성공'
                    AND p.플레이일시 >= i.as_of - LEAST(i.analysis_days, i.as_of - DATE '0001-01-01')
                    AND p.플레이일시 <= i.as_of
                WHERE NOT EXISTS (
                    SELECT 1 FROM 재고조정요청 q WHERE q.기계ID = m.기계ID AND q.상태 = '작성중'
                )
                GROUP BY r.기계ID, r.상품ID, r.안전재고, r.수량, i.target_days, i.analysis_days
            )
            SELECT 기계ID, 상품ID, 권장량 FROM required WHERE 권장량 > 0 ORDER BY 기계ID, 상품ID
            """, (row, i) -> new Recommendation(row.getBigDecimal("기계ID"), row.getBigDecimal("상품ID"),
                row.getBigDecimal("권장량")), storeId, new BigDecimal(analysisDays), new BigDecimal(targetDays));
    }

    record Recommendation(BigDecimal machineId, BigDecimal productId, BigDecimal quantity) {
    }

    List<String> unresolvedStockouts(BigDecimal requestId, BigDecimal machineId) {
        return jdbc.query("""
            SELECT d.상품ID
            FROM 재고조정상세 d
            WHERE d.요청ID = ?
              AND EXISTS (
                  SELECT 1 FROM 재고상태이력 h
                  WHERE h.기계ID = ? AND h.상품ID = d.상품ID AND h.구분 = '품절'
                    AND NOT EXISTS (SELECT 1 FROM 재고상태이력 r WHERE r.연결품절ID = h.이력ID)
              )
            """, (row, i) -> id(row, "상품ID"), requestId, machineId);
    }

    Confirmation applyDraft(BigDecimal requestId, Set<String> unresolvedStockouts) {
        ProcedureResult result = jdbc.execute("{call SP_APPLY_STOCK_BATCH(?, ?, ?)}",
            (CallableStatementCallback<ProcedureResult>) call -> {
                call.setBigDecimal(1, requestId);
                call.registerOutParameter(2, Types.NUMERIC);
                call.registerOutParameter(3, Types.VARCHAR);
                call.execute();
                return new ProcedureResult(call.getInt(2), call.getString(3));
            });
        List<AppliedLine> applied = jdbc.query("""
            SELECT d.상품ID, p.상품명, d.변경전수량, d.변경후수량
            FROM 재고조정상세 d JOIN 상품 p ON p.상품ID = d.상품ID
            WHERE d.요청ID = ? ORDER BY d.상품ID
            """, (row, i) -> appliedLine(row, unresolvedStockouts), requestId);
        return new Confirmation(result.count(), result.status(), applied);
    }

    private record ProcedureResult(int count, String status) {
    }

    private AppliedLine appliedLine(ResultSet row, Set<String> unresolvedStockouts) throws SQLException {
        BigInteger before = quantity(row, "변경전수량");
        BigInteger after = quantity(row, "변경후수량");
        String transition = "—";
        if (before.signum() > 0 && after.signum() == 0) {
            transition = "품절";
        } else if (before.signum() == 0 && after.signum() > 0) {
            transition = unresolvedStockouts.contains(id(row, "상품ID")) ? "재입고" : "초기입고";
        }
        return new AppliedLine(row.getString("상품명"), before, after, transition);
    }

    private void readLine(ResultSet row, Map<String, SavedLine> lines) throws SQLException {
        if (row.getBigDecimal("상품ID") != null) {
            String id = id(row, "상품ID");
            lines.put(id, new SavedLine(id, quantity(row, "증감량"), row.getString("사유")));
        }
    }

    private Stock stock(ResultSet row) throws SQLException {
        return new Stock(machine(row), id(row, "상품ID"), row.getString("상품명"), quantity(row, "수량"),
            quantity(row, "안전재고"), row.getString("갱신시각"));
    }

    private Machine machine(ResultSet row) throws SQLException {
        return new Machine(id(row, "기계ID"), store(row), row.getString("기계이름"));
    }

    private Store store(ResultSet row) throws SQLException {
        return new Store(id(row, "매장ID"), row.getString("매장명"));
    }

    private BigInteger quantity(ResultSet row, String column) throws SQLException {
        return row.getBigDecimal(column).toBigIntegerExact();
    }

    static String id(ResultSet row, String column) throws SQLException {
        return row.getBigDecimal(column).stripTrailingZeros().toPlainString();
    }

    static BigDecimal parseId(String id) {
        if (id == null || id.length() > 129 || !id.matches("-?[0-9]+(\\.[0-9]+)?")) {
            return null;
        }
        BigDecimal parsed = new BigDecimal(id).stripTrailingZeros();
        return id.equals(parsed.toPlainString()) ? parsed : null;
    }
}
