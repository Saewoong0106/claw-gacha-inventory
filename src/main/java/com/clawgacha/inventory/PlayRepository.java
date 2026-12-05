package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.clawgacha.inventory.PlayService.AffectedStock;
import com.clawgacha.inventory.PlayService.CorrectionLog;
import com.clawgacha.inventory.PlayService.CorrectionOutcome;
import com.clawgacha.inventory.PlayService.CreatedPlay;
import com.clawgacha.inventory.PlayService.MachineOption;
import com.clawgacha.inventory.PlayService.PlacementOption;
import com.clawgacha.inventory.PlayService.PlayRecord;
import com.clawgacha.inventory.PlayService.PlaySearchCriteria;
import com.clawgacha.inventory.PlayService.Rejected;
import com.clawgacha.inventory.PlayService.StoreOption;

@Profile("oracle")
@Repository
class PlayRepository {
    private static final DateTimeFormatter ORACLE_DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DISPLAY_DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final JdbcTemplate jdbc;

    PlayRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<StoreOption> stores() {
        return jdbc.query("SELECT 매장ID, 매장명 FROM 매장 ORDER BY 매장ID",
            (row, i) -> new StoreOption(id(row, "매장ID"), row.getString("매장명")));
    }

    List<MachineOption> machines() {
        return jdbc.query("""
            SELECT m.기계ID, s.매장ID, s.매장명, m.기계이름, m.기계종류, m.현재상태, m.이용가격
            FROM 기계 m
            JOIN 매장 s ON s.매장ID = m.매장ID
            ORDER BY m.기계ID
            """, (row, i) -> machineOption(row));
    }

    List<PlacementOption> placements() {
        return jdbc.query("""
            SELECT r.기계ID, r.상품ID, p.상품명, r.수량
            FROM 재고 r
            JOIN 상품 p ON p.상품ID = r.상품ID
            ORDER BY r.기계ID, r.상품ID
            """, (row, i) -> placementOption(row));
    }

    List<PlacementOption> placementsFor(String machineId) {
        BigDecimal key = parseId(machineId);
        if (key == null) {
            return List.of();
        }
        return jdbc.query("""
            SELECT r.기계ID, r.상품ID, p.상품명, r.수량
            FROM 재고 r
            JOIN 상품 p ON p.상품ID = r.상품ID
            WHERE r.기계ID = ?
            ORDER BY r.상품ID
            """, (row, i) -> placementOption(row), key);
    }

    boolean hasStore(String storeId) {
        BigDecimal key = parseId(storeId);
        return key != null && !jdbc.queryForList("SELECT 1 FROM 매장 WHERE 매장ID = ?", Integer.class, key).isEmpty();
    }

    MachineOption findMachine(String machineId) {
        BigDecimal key = parseId(machineId);
        if (key == null) {
            return null;
        }
        return jdbc.query("""
            SELECT m.기계ID, s.매장ID, s.매장명, m.기계이름, m.기계종류, m.현재상태, m.이용가격
            FROM 기계 m
            JOIN 매장 s ON s.매장ID = m.매장ID
            WHERE m.기계ID = ?
            """, (row, i) -> machineOption(row), key).stream().findFirst().orElse(null);
    }

    PlayRecord findPlay(String playId) {
        BigDecimal key = parseId(playId);
        if (key == null) {
            return null;
        }
        return jdbc.query("""
            SELECT p.기록ID, TO_CHAR(p.플레이일시, 'YYYY-MM-DD HH24:MI') AS 플레이시각,
                   s.매장ID, s.매장명, m.기계ID, m.기계이름,
                   pr.상품ID, pr.상품명, p.결과상태, p.실제지불금액, p.정정버전
            FROM 플레이기록 p
            JOIN 기계 m ON m.기계ID = p.기계ID
            JOIN 매장 s ON s.매장ID = m.매장ID
            JOIN 상품 pr ON pr.상품ID = p.상품ID
            WHERE p.기록ID = ?
            """, (row, i) -> playRecord(row), key).stream().findFirst().orElse(null);
    }

    List<PlayRecord> searchPlays(PlaySearchCriteria criteria) {
        List<String> conditions = new ArrayList<>();
        List<Object> arguments = new ArrayList<>();
        if (criteria.storeId() != null && !criteria.storeId().isBlank()) {
            conditions.add("s.매장ID = ?");
            arguments.add(new BigDecimal(criteria.storeId()));
        }
        if (criteria.machineId() != null && !criteria.machineId().isBlank()) {
            conditions.add("m.기계ID = ?");
            arguments.add(new BigDecimal(criteria.machineId()));
        }
        if (criteria.resultStatus() != null && !criteria.resultStatus().isBlank()) {
            conditions.add("p.결과상태 = ?");
            arguments.add(criteria.resultStatus());
        }
        if (criteria.startDate() != null) {
            conditions.add("p.플레이일시 >= TO_DATE(?, 'YYYY-MM-DD')");
            arguments.add(criteria.startDate().toString());
        }
        // No stored Oracle DATE can be later than the last day of 9999.
        if (criteria.endDate() != null && !criteria.endDate().equals(LocalDate.of(9999, 12, 31))) {
            conditions.add("p.플레이일시 < TO_DATE(?, 'YYYY-MM-DD') + 1");
            arguments.add(criteria.endDate().toString());
        }
        String where = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        return jdbc.query("""
            SELECT p.기록ID, TO_CHAR(p.플레이일시, 'YYYY-MM-DD HH24:MI') AS 플레이시각,
                   s.매장ID, s.매장명, m.기계ID, m.기계이름,
                   pr.상품ID, pr.상품명, p.결과상태, p.실제지불금액, p.정정버전
            FROM 플레이기록 p
            JOIN 기계 m ON m.기계ID = p.기계ID
            JOIN 매장 s ON s.매장ID = m.매장ID
            JOIN 상품 pr ON pr.상품ID = p.상품ID
            """ + where + " ORDER BY p.플레이일시 DESC, p.기록ID DESC",
            (row, i) -> playRecord(row), arguments.toArray());
    }

    List<CorrectionLog> correctionsFor(String playId) {
        BigDecimal key = parseId(playId);
        if (key == null) {
            return List.of();
        }
        return jdbc.query("""
            SELECT c.정정ID, c.버전, c.변경전결과상태, c.변경후결과상태,
                   pb.상품명 AS 변경전상품명, pa.상품명 AS 변경후상품명,
                   c.사유, TO_CHAR(c.시각, 'YYYY-MM-DD HH24:MI') AS 정정시각
            FROM 정정이력 c
            JOIN 상품 pb ON pb.상품ID = c.변경전상품ID
            JOIN 상품 pa ON pa.상품ID = c.변경후상품ID
            WHERE c.기록ID = ?
            ORDER BY c.버전 DESC
            """, (row, i) -> new CorrectionLog(
                id(row, "정정ID"),
                row.getInt("버전"),
                row.getString("변경전결과상태"),
                row.getString("변경후결과상태"),
                row.getString("변경전상품명"),
                row.getString("변경후상품명"),
                row.getString("사유"),
                row.getString("정정시각")
            ), key);
    }

    boolean lockMachine(BigDecimal machineId) {
        return !jdbc.queryForList("SELECT 기계ID FROM 기계 WHERE 기계ID = ? FOR UPDATE",
            BigDecimal.class, machineId).isEmpty();
    }

    CreatedPlay insertPlay(BigDecimal machineId, BigDecimal productId, String resultStatus,
                           BigDecimal paidAmount, LocalDateTime playedAt) {
        BigDecimal playId = jdbc.queryForObject("SELECT seq_play_id.NEXTVAL FROM dual", BigDecimal.class);
        jdbc.update("""
            INSERT INTO 플레이기록 (기록ID, 결과상태, 실제지불금액, 플레이일시, 기계ID, 상품ID)
            VALUES (?, ?, ?, TO_DATE(?, 'YYYY-MM-DD HH24:MI:SS'), ?, ?)
            """, playId, resultStatus, paidAmount, playedAt.format(ORACLE_DT), machineId, productId);

        Map<String, Object> state = jdbc.queryForMap("""
            SELECT m.기계이름, m.현재상태, p.상품명, r.수량
            FROM 재고 r
            JOIN 기계 m ON m.기계ID = r.기계ID
            JOIN 상품 p ON p.상품ID = r.상품ID
            WHERE r.기계ID = ? AND r.상품ID = ?
            """, machineId, productId);

        BigInteger quantity = ((BigDecimal) state.get("수량")).toBigIntegerExact();
        String transition = "성공".equals(resultStatus) && quantity.signum() == 0 ? "품절" : "변동 없음";
        return new CreatedPlay(
            playId.stripTrailingZeros().toPlainString(),
            (String) state.get("기계이름"),
            (String) state.get("상품명"),
            resultStatus,
            paidAmount,
            playedAt.format(DISPLAY_DT),
            quantity,
            (String) state.get("현재상태"),
            transition
        );
    }

    CorrectionOutcome correctPlay(BigDecimal playId, int expectedVersion, String newResult,
                                  BigDecimal newProductId, String reason) {
        // The procedure locks the play before the trigger locks the machine.
        if (jdbc.queryForList("SELECT 기록ID FROM 플레이기록 WHERE 기록ID = ? FOR UPDATE",
                BigDecimal.class, playId).isEmpty()) {
            throw new Rejected("플레이 기록을 찾을 수 없습니다.");
        }
        PlayTarget target = jdbc.queryForObject("SELECT 기계ID, 상품ID FROM 플레이기록 WHERE 기록ID = ?",
            (row, i) -> new PlayTarget(row.getBigDecimal("기계ID"), row.getBigDecimal("상품ID")), playId);
        if (!lockMachine(target.machineId())) {
            throw new Rejected("플레이를 기록한 기계를 찾을 수 없습니다.");
        }
        Map<String, StockBefore> before = stockBefore(target.machineId(), target.productId(), newProductId);
        CorrectionOut out = jdbc.execute("{call SP_CORRECT_PLAY(?, ?, ?, ?, ?, ?, ?)}",
            (CallableStatementCallback<CorrectionOut>) call -> {
                call.setBigDecimal(1, playId);
                call.setInt(2, expectedVersion);
                call.setString(3, newResult);
                call.setBigDecimal(4, newProductId);
                call.setString(5, reason);
                call.registerOutParameter(6, Types.NUMERIC);
                call.registerOutParameter(7, Types.NUMERIC);
                call.execute();
                return new CorrectionOut(call.getBigDecimal(6), call.getInt(7));
            });

        Map<String, Object> detail = jdbc.queryForMap("""
            SELECT p.기계ID, m.현재상태, c.변경전상품ID, c.변경후상품ID
            FROM 정정이력 c
            JOIN 플레이기록 p ON p.기록ID = c.기록ID
            JOIN 기계 m ON m.기계ID = p.기계ID
            WHERE c.정정ID = ?
            """, out.correctionId());

        BigDecimal machineId = (BigDecimal) detail.get("기계ID");
        String machineStatus = (String) detail.get("현재상태");
        BigDecimal beforeProductId = (BigDecimal) detail.get("변경전상품ID");
        BigDecimal afterProductId = (BigDecimal) detail.get("변경후상품ID");

        List<AffectedStock> stocks = new ArrayList<>();
        stocks.add(readAffectedStock(machineId, beforeProductId, before));
        if (beforeProductId.compareTo(afterProductId) != 0) {
            stocks.add(readAffectedStock(machineId, afterProductId, before));
        }

        return new CorrectionOutcome(
            out.correctionId().stripTrailingZeros().toPlainString(),
            playId.stripTrailingZeros().toPlainString(),
            out.newVersion(),
            machineStatus,
            stocks
        );
    }

    private AffectedStock readAffectedStock(BigDecimal machineId, BigDecimal productId,
                                            Map<String, StockBefore> before) {
        return jdbc.queryForObject("""
            SELECT r.상품ID, p.상품명, r.수량
            FROM 재고 r
            JOIN 상품 p ON p.상품ID = r.상품ID
            WHERE r.기계ID = ? AND r.상품ID = ?
            """, (row, i) -> {
                String pid = id(row, "상품ID");
                BigInteger quantity = row.getBigDecimal("수량").toBigIntegerExact();
                return new AffectedStock(pid, row.getString("상품명"), quantity, transition(before.get(pid), quantity));
            }, machineId, productId);
    }

    private Map<String, StockBefore> stockBefore(BigDecimal machineId, BigDecimal oldProductId, BigDecimal newProductId) {
        return jdbc.query("""
            SELECT r.상품ID, r.수량,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM 재고상태이력 h
                       WHERE h.기계ID = r.기계ID AND h.상품ID = r.상품ID AND h.구분 = '품절'
                         AND NOT EXISTS (SELECT 1 FROM 재고상태이력 l WHERE l.연결품절ID = h.이력ID)
                   ) THEN 1 ELSE 0 END AS 미해소품절
            FROM 재고 r WHERE r.기계ID = ? AND r.상품ID IN (?, ?)
            """, rows -> {
                Map<String, StockBefore> before = new LinkedHashMap<>();
                while (rows.next()) {
                    before.put(id(rows, "상품ID"), new StockBefore(rows.getBigDecimal("수량").toBigIntegerExact(),
                        rows.getInt("미해소품절") == 1));
                }
                return before;
            }, machineId, oldProductId, newProductId);
    }

    private String transition(StockBefore before, BigInteger after) {
        if (before.quantity().signum() > 0 && after.signum() == 0) {
            return "품절";
        }
        if (before.quantity().signum() == 0 && after.signum() > 0) {
            return before.unresolvedStockout() ? "재입고" : "초기입고";
        }
        return "변동 없음";
    }

    private MachineOption machineOption(ResultSet row) throws SQLException {
        return new MachineOption(
            id(row, "기계ID"),
            id(row, "매장ID"),
            row.getString("매장명"),
            row.getString("기계이름"),
            row.getString("기계종류"),
            row.getString("현재상태"),
            row.getBigDecimal("이용가격").toBigIntegerExact()
        );
    }

    private PlacementOption placementOption(ResultSet row) throws SQLException {
        return new PlacementOption(
            id(row, "기계ID"),
            id(row, "상품ID"),
            row.getString("상품명"),
            row.getBigDecimal("수량").toBigIntegerExact()
        );
    }

    private PlayRecord playRecord(ResultSet row) throws SQLException {
        return new PlayRecord(
            id(row, "기록ID"),
            row.getString("플레이시각"),
            id(row, "매장ID"),
            row.getString("매장명"),
            id(row, "기계ID"),
            row.getString("기계이름"),
            id(row, "상품ID"),
            row.getString("상품명"),
            row.getString("결과상태"),
            row.getBigDecimal("실제지불금액"),
            row.getInt("정정버전")
        );
    }

    private static String id(ResultSet row, String column) throws SQLException {
        return row.getBigDecimal(column).stripTrailingZeros().toPlainString();
    }

    static BigDecimal parseId(String id) {
        BigDecimal value = InventoryRepository.parseId(id);
        if (value == null) {
            return null;
        }
        int exponent = value.precision() - value.scale() - 1;
        return exponent >= -130 && exponent <= 125 ? value : null;
    }

    private record PlayTarget(BigDecimal machineId, BigDecimal productId) {
    }

    private record StockBefore(BigInteger quantity, boolean unresolvedStockout) {
    }

    private record CorrectionOut(BigDecimal correctionId, int newVersion) {
    }
}
