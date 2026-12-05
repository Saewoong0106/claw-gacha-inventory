package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.clawgacha.inventory.AnalyticsService.DiagnosisQuery;
import com.clawgacha.inventory.AnalyticsService.DiagnosisRow;
import com.clawgacha.inventory.AnalyticsService.MachineAlertRow;
import com.clawgacha.inventory.AnalyticsService.ModuleQuery;
import com.clawgacha.inventory.AnalyticsService.ModuleReport;
import com.clawgacha.inventory.AnalyticsService.ModuleRow;
import com.clawgacha.inventory.AnalyticsService.OverviewQuery;
import com.clawgacha.inventory.AnalyticsService.OverviewReport;
import com.clawgacha.inventory.AnalyticsService.RecentPlayRow;
import com.clawgacha.inventory.AnalyticsService.StockAlertRow;
import com.clawgacha.inventory.AnalyticsService.StoreItem;

@Profile("oracle")
@Repository
class AnalyticsRepository {
    private final NamedParameterJdbcTemplate jdbc;
    private final JdbcTemplate plainJdbc;

    AnalyticsRepository(NamedParameterJdbcTemplate jdbc, JdbcTemplate plainJdbc) {
        this.jdbc = jdbc;
        this.plainJdbc = plainJdbc;
    }

    List<StoreItem> stores() {
        return plainJdbc.query("SELECT 매장ID, 매장명, 지역명 FROM 매장 ORDER BY 지역명, 매장명, 매장ID",
            (row, i) -> new StoreItem(number(row.getBigDecimal("매장ID")), row.getString("매장명"), row.getString("지역명")));
    }

    List<String> regions() {
        return plainJdbc.queryForList("SELECT DISTINCT 지역명 FROM 매장 ORDER BY 지역명", String.class);
    }

    List<String> productTypes() {
        return plainJdbc.queryForList("SELECT DISTINCT 상품종류 FROM 상품 ORDER BY 상품종류", String.class);
    }

    boolean hasStore(String storeId) {
        BigDecimal id = AnalyticsSql.idValue(storeId);
        return id != null && !plainJdbc.queryForList("SELECT 1 FROM 매장 WHERE 매장ID = ?", Integer.class, id).isEmpty();
    }

    OverviewReport overview(OverviewQuery query) {
        var parameters = new MapSqlParameterSource();
        String scope = """
            WITH scoped AS (
                SELECT m.기계ID AS machine_id, m.기계이름 AS machine_name, m.기계종류 AS machine_type,
                       m.현재상태 AS status, s.매장명 AS store_name
                FROM 기계 m JOIN 매장 s ON s.매장ID = m.매장ID
                WHERE 1 = 1
            """ + AnalyticsSql.optional("s.매장ID", "storeId", AnalyticsSql.idValue(query.storeId()), parameters)
            + AnalyticsSql.optional("m.기계종류", "machineType", query.machineType(), parameters) + "\n)\n";
        String playTotals = AnalyticsSql.playTotals(query.startDate(), query.endDate(), parameters);
        OverviewTotals totals = jdbc.queryForObject(scope + ", " + playTotals + """
            SELECT COUNT(CASE WHEN m.status = '운영' THEN 1 END) AS operating,
                   COUNT(CASE WHEN m.status = '점검' THEN 1 END) AS inspecting,
                   COUNT(CASE WHEN m.status = '고장' THEN 1 END) AS broken,
                   NVL(SUM(p.plays), 0) AS plays, NVL(SUM(p.successes), 0) AS successes,
                   NVL(SUM(p.revenue), 0) AS revenue,
                   SUM(p.successes) * 100 / NULLIF(SUM(p.plays), 0) AS win_rate
            FROM scoped m LEFT JOIN play_totals p ON p.machine_id = m.machine_id
            """, parameters, (row, i) -> new OverviewTotals(row.getInt("operating"), row.getInt("inspecting"),
                row.getInt("broken"), row.getLong("plays"), row.getLong("successes"),
                rate(row.getBigDecimal("win_rate")), number(row.getBigDecimal("revenue")) + "원"));

        List<StockAlertRow> stockAlerts = jdbc.query(scope + """
            SELECT m.store_name, m.machine_name, m.machine_type, p.상품명, r.수량, r.안전재고,
                   CASE WHEN r.수량 = 0 THEN '품절' ELSE '안전재고 미달' END AS alert
            FROM scoped m JOIN 재고 r ON r.기계ID = m.machine_id
            JOIN 상품 p ON p.상품ID = r.상품ID
            WHERE r.수량 = 0 OR r.수량 < r.안전재고
            ORDER BY r.수량, m.store_name, m.machine_id, r.상품ID
            """, parameters, (row, i) -> new StockAlertRow(row.getString("store_name"), row.getString("machine_name"),
                row.getString("machine_type"), row.getString("상품명"), row.getBigDecimal("수량").toBigIntegerExact(),
                row.getBigDecimal("안전재고").toBigIntegerExact(), row.getString("alert")));

        List<MachineAlertRow> machineAlerts = jdbc.query(scope + """
            SELECT m.store_name, m.machine_name, m.machine_type, m.status, NVL(SUM(r.수량), 0) AS quantity
            FROM scoped m LEFT JOIN 재고 r ON r.기계ID = m.machine_id
            WHERE m.status IN ('점검', '고장')
            GROUP BY m.machine_id, m.store_name, m.machine_name, m.machine_type, m.status
            ORDER BY m.store_name, m.machine_id
            """, parameters, (row, i) -> new MachineAlertRow(row.getString("store_name"), row.getString("machine_name"),
                row.getString("machine_type"), row.getString("status"), row.getBigDecimal("quantity").toBigIntegerExact()));

        List<RecentPlayRow> recentPlays = jdbc.query(scope + """
            SELECT TO_CHAR(p.플레이일시, 'YYYY-MM-DD HH24:MI:SS') AS played_at, m.store_name, m.machine_name,
                   m.machine_type, g.상품명, p.결과상태, p.실제지불금액
            FROM scoped m JOIN 플레이기록 p ON p.기계ID = m.machine_id
            JOIN 상품 g ON g.상품ID = p.상품ID
            WHERE 1 = 1
            """ + AnalyticsSql.period(query.startDate(), query.endDate(), parameters)
            + " ORDER BY p.플레이일시 DESC, p.기록ID DESC FETCH FIRST 10 ROWS ONLY",
            parameters, (row, i) -> new RecentPlayRow(row.getString("played_at"), row.getString("store_name"),
                row.getString("machine_name"), row.getString("machine_type"), row.getString("상품명"),
                row.getString("결과상태"), number(row.getBigDecimal("실제지불금액")) + "원"));

        return new OverviewReport(totals.operating(), totals.inspecting(), totals.broken(), totals.plays(),
            totals.successes(), totals.rate(), totals.revenue(), stockAlerts, machineAlerts, recentPlays);
    }

    ModuleReport runModule(ModuleQuery query) {
        AnalyticsModule module = query.module();
        List<ModuleRow> rows;
        if (module == AnalyticsModule.M9) {
            var criteria = new DiagnosisQuery(query.storeId(), query.startDate(), query.endDate(),
                query.minPlays(), query.allowedDeviation(), query.sort());
            rows = diagnosisRows(criteria, true).stream().map(DiagnosisRow::toModuleRow).toList();
        } else {
            var parameters = new MapSqlParameterSource();
            rows = jdbc.query(AnalyticsSql.module(query, parameters), parameters,
                (row, i) -> moduleRow(row, module.getColumns().size()));
        }
        return new ModuleReport(module, module.getColumns(), rows);
    }

    private ModuleRow moduleRow(ResultSet row, int columns) throws SQLException {
        List<String> cells = new ArrayList<>(columns);
        for (int column = 1; column <= columns; column++) {
            Object value = row.getObject(column);
            if (value instanceof BigDecimal decimal) {
                cells.add(number(decimal));
            } else if (value == null) {
                cells.add("기록 없음");
            } else {
                cells.add(value.toString());
            }
        }
        return new ModuleRow(cells);
    }

    List<DiagnosisRow> diagnosisRows(DiagnosisQuery query, boolean qualifiedOnly) {
        var parameters = new MapSqlParameterSource()
            .addValue("minPlays", query.minPlays())
            .addValue("allowedDeviation", query.allowedDeviation());
        String order = switch (query.sort()) {
            case "deviationAsc" -> "deviation ASC NULLS LAST";
            case "playsDesc" -> "plays DESC, ABS(deviation) DESC NULLS LAST";
            default -> "ABS(deviation) DESC NULLS LAST";
        };
        return jdbc.query("WITH " + AnalyticsSql.playTotals(query.startDate(), query.endDate(), parameters) + """
            , samples AS (
                SELECT s.매장명 AS store_name, m.기계ID AS machine_id, m.기계이름 AS machine_name,
                       m.현재상태 AS status, m.목표성공률 AS target,
                       NVL(p.plays, 0) AS plays, NVL(p.successes, 0) AS successes
                FROM 기계 m JOIN 매장 s ON s.매장ID = m.매장ID
                LEFT JOIN play_totals p ON p.machine_id = m.기계ID
                WHERE m.기계종류 = '인형뽑기'
            """ + AnalyticsSql.optional("m.매장ID", "storeId", AnalyticsSql.idValue(query.storeId()), parameters) + """
            ), rates AS (
                SELECT z.*, successes * 100 / NULLIF(plays, 0) AS win_rate,
                       (successes * 100 - target * plays) / NULLIF(plays, 0) AS deviation
                FROM samples z
            )
            SELECT r.*,
                   CASE WHEN plays < :minPlays THEN '표본 미달'
                        WHEN successes * 100 - target * plays > :allowedDeviation * plays THEN '과다 당첨'
                        WHEN target * plays - successes * 100 > :allowedDeviation * plays THEN '과소 당첨'
                        ELSE '정상' END AS judgment
            FROM rates r
            """ + (qualifiedOnly ? " WHERE plays >= :minPlays" : "")
            + " ORDER BY CASE WHEN plays < :minPlays THEN 1 ELSE 0 END, " + order + ", machine_id",
            parameters, this::diagnosisRow);
    }

    private DiagnosisRow diagnosisRow(ResultSet row, int index) throws SQLException {
        String judgment = row.getString("judgment");
        BigDecimal deviation = row.getBigDecimal("deviation");
        return new DiagnosisRow(row.getString("store_name"), number(row.getBigDecimal("machine_id")),
            row.getString("machine_name"), row.getString("status"), row.getLong("plays"), row.getLong("successes"),
            rate(row.getBigDecimal("target")), rate(row.getBigDecimal("win_rate")),
            deviation == null ? "기록 없음" : number(deviation.setScale(2, RoundingMode.HALF_UP)),
            "과다 당첨".equals(judgment) || "과소 당첨".equals(judgment), judgment);
    }

    int transitionToInspection(BigDecimal machineId) {
        return plainJdbc.update("""
            UPDATE 기계 SET 현재상태 = '점검'
            WHERE 기계ID = ? AND 현재상태 = '운영' AND 기계종류 = '인형뽑기'
            """, machineId);
    }

    private String rate(BigDecimal value) {
        return value == null ? "기록 없음" : number(value.setScale(2, RoundingMode.HALF_UP)) + "%";
    }

    private String number(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private record OverviewTotals(int operating, int inspecting, int broken, long plays, long successes,
                                  String rate, String revenue) {
    }
}
