package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

import com.clawgacha.inventory.AnalyticsService.ModuleQuery;

final class AnalyticsSql {
    private static final String MACHINE_REVENUE = """
        , machine_revenue AS (
            SELECT m.기계ID AS machine_id, m.기계이름 AS machine_name, m.기계종류 AS machine_type,
                   m.현재상태 AS status, s.매장ID AS store_id, s.매장명 AS store_name, s.지역명 AS region_name,
                   NVL(p.plays, 0) AS plays, NVL(p.successes, 0) AS successes, NVL(p.revenue, 0) AS revenue
            FROM 기계 m JOIN 매장 s ON s.매장ID = m.매장ID
            LEFT JOIN play_totals p ON p.machine_id = m.기계ID
        )
        """;
    private static final String MACHINE_STOCK = """
        machine_stock AS (
            SELECT 기계ID AS machine_id, SUM(수량) AS quantity,
                   SUM(CASE WHEN 수량 < 안전재고 THEN 1 ELSE 0 END) AS below_count
            FROM 재고 GROUP BY 기계ID
        )
        """;

    private AnalyticsSql() {
    }

    static BigDecimal idValue(String id) {
        BigDecimal value = InventoryRepository.parseId(id);
        if (value == null) {
            return null;
        }
        int exponent = value.precision() - value.scale() - 1;
        return exponent >= -130 && exponent <= 125 ? value : null;
    }

    static String optional(String column, String name, Object value, MapSqlParameterSource parameters) {
        if (value == null || (value instanceof String text && text.isBlank())) {
            return "";
        }
        parameters.addValue(name, value);
        return " AND " + column + " = :" + name;
    }

    static String period(LocalDate start, LocalDate end, MapSqlParameterSource parameters) {
        String where = "";
        if (start != null) {
            parameters.addValue("startDate", start.toString());
            where += " AND p.플레이일시 >= TO_DATE(:startDate, 'YYYY-MM-DD')";
        }
        // Oracle DATE does not extend past December 31, 9999.
        if (end != null && !end.equals(LocalDate.of(9999, 12, 31))) {
            parameters.addValue("untilDate", end.plusDays(1).toString());
            where += " AND p.플레이일시 < TO_DATE(:untilDate, 'YYYY-MM-DD')";
        }
        return where;
    }

    static String playTotals(LocalDate start, LocalDate end, MapSqlParameterSource parameters) {
        return """
            play_totals AS (
                SELECT p.기계ID AS machine_id, COUNT(*) AS plays, SUM(p.실제지불금액) AS revenue,
                       SUM(CASE WHEN p.결과상태 = '성공' THEN 1 ELSE 0 END) AS successes
                FROM 플레이기록 p WHERE 1 = 1
            """ + period(start, end, parameters) + " GROUP BY p.기계ID\n)\n";
    }

    static String module(ModuleQuery query, MapSqlParameterSource parameters) {
        return switch (query.module()) {
            case M1 -> m1(query, parameters);
            case M2 -> m2(query, parameters);
            case M3 -> m3(query, parameters);
            case M4 -> m4(query, parameters);
            case M5 -> m5(query, parameters);
            case M6 -> m6(query, parameters);
            case M7 -> m7(query, parameters);
            case M8 -> m8(query, parameters);
            case M9 -> throw new IllegalArgumentException("M9 uses the diagnosis query");
        };
    }

    private static String m1(ModuleQuery query, MapSqlParameterSource parameters) {
        String order = switch (query.sort()) {
            case "revenueAsc" -> "m.revenue ASC";
            case "stockAsc" -> "quantity ASC, m.revenue DESC";
            default -> "m.revenue DESC";
        };
        return "WITH " + playTotals(query.startDate(), query.endDate(), parameters)
            + MACHINE_REVENUE + ", " + MACHINE_STOCK + """
            SELECT m.region_name, m.store_name, m.machine_name, m.machine_type, m.plays, m.revenue,
                   NVL(s.quantity, 0) AS quantity
            FROM machine_revenue m LEFT JOIN machine_stock s ON s.machine_id = m.machine_id
            WHERE m.revenue > (SELECT AVG(revenue) FROM machine_revenue)
            """ + optional("m.region_name", "region", query.region(), parameters)
            + " ORDER BY " + order + ", m.machine_id";
    }

    private static String m2(ModuleQuery query, MapSqlParameterSource parameters) {
        String order = switch (query.sort()) {
            case "stockAsc" -> "quantity ASC";
            case "storeAsc" -> "s.매장명 ASC";
            default -> "below_count DESC";
        };
        return "WITH " + MACHINE_STOCK + """
            SELECT s.지역명, s.매장명,
                   SUM(CASE WHEN m.현재상태 = '운영' THEN 1 ELSE 0 END) AS operating,
                   SUM(CASE WHEN m.현재상태 = '점검' THEN 1 ELSE 0 END) AS inspecting,
                   SUM(CASE WHEN m.현재상태 = '고장' THEN 1 ELSE 0 END) AS broken,
                   NVL(SUM(st.quantity), 0) AS quantity, NVL(SUM(st.below_count), 0) AS below_count
            FROM 매장 s LEFT JOIN 기계 m ON m.매장ID = s.매장ID
            """ + optional("m.기계종류", "machineType", query.machineType(), parameters) + """
             LEFT JOIN machine_stock st ON st.machine_id = m.기계ID
            WHERE 1 = 1
            """ + optional("s.지역명", "region", query.region(), parameters)
            + " GROUP BY s.매장ID, s.지역명, s.매장명 ORDER BY " + order + ", s.매장ID";
    }

    private static String m3(ModuleQuery query, MapSqlParameterSource parameters) {
        parameters.addValue("baseRegion", query.baseRegion());
        String order = "machineCountDesc".equals(query.sort()) ? "machine_count DESC, avg_price DESC" : "avg_price DESC";
        return """
            WITH benchmark AS (
                SELECT AVG(m.이용가격) AS avg_price
                FROM 기계 m JOIN 매장 s ON s.매장ID = m.매장ID WHERE s.지역명 = :baseRegion
            ), qualified AS (
                SELECT s.매장ID AS store_id, s.지역명 AS region_name, s.매장명 AS store_name,
                       COUNT(*) AS machine_count, AVG(m.이용가격) AS avg_price, b.avg_price AS base_price
                FROM 기계 m JOIN 매장 s ON s.매장ID = m.매장ID CROSS JOIN benchmark b
                WHERE s.지역명 <> :baseRegion
                GROUP BY s.매장ID, s.지역명, s.매장명, b.avg_price
                HAVING AVG(m.이용가격) > b.avg_price
            )
            SELECT region_name, store_name, machine_count, ROUND(avg_price, 2), ROUND(avg_price - base_price, 2)
            FROM qualified
            """ + " ORDER BY " + order + ", store_id";
    }

    private static String m4(ModuleQuery query, MapSqlParameterSource parameters) {
        String order = "regionAsc".equals(query.sort()) ? "a.region_name ASC" : "a.revenue DESC";
        return "WITH " + playTotals(query.startDate(), query.endDate(), parameters) + MACHINE_REVENUE + """
            , ranked_stores AS (
                SELECT store_id, store_name, region_name, SUM(plays) AS plays, SUM(revenue) AS revenue,
                       DENSE_RANK() OVER (PARTITION BY region_name ORDER BY SUM(revenue) DESC) AS revenue_rank
                FROM machine_revenue WHERE 1 = 1
            """ + optional("machine_type", "machineType", query.machineType(), parameters) + """
                 GROUP BY store_id, store_name, region_name
            ), contacts AS (
                SELECT 담당자ID AS manager_id,
                       LISTAGG(담당자연락처, ', ' ON OVERFLOW TRUNCATE '…' WITH COUNT)
                           WITHIN GROUP (ORDER BY 담당자연락처) AS phones
                FROM 담당자연락처 GROUP BY 담당자ID
            )
            SELECT a.region_name, a.store_name, m.담당자이름, c.phones, a.plays, a.revenue
            FROM ranked_stores a JOIN 매장 s ON s.매장ID = a.store_id
            JOIN 담당자 m ON m.담당자ID = s.담당자ID
            LEFT JOIN contacts c ON c.manager_id = m.담당자ID
            WHERE a.revenue_rank = 1
            """ + " ORDER BY " + order + ", a.store_id";
    }

    private static String m5(ModuleQuery query, MapSqlParameterSource parameters) {
        parameters.addValue("topN", query.topN());
        String order = "playsDesc".equals(query.sort()) ? "plays DESC, revenue_rank" : "revenue_rank, plays DESC";
        return "WITH " + playTotals(query.startDate(), query.endDate(), parameters) + MACHINE_REVENUE + """
            , candidates AS (
                SELECT * FROM machine_revenue WHERE 1 = 1
            """ + optional("store_id", "storeId", idValue(query.storeId()), parameters) + """
            ), ranked AS (
                SELECT c.*, DENSE_RANK() OVER (ORDER BY revenue DESC) AS revenue_rank
                FROM candidates c WHERE plays >= (SELECT AVG(plays) FROM candidates)
            )
            SELECT revenue_rank, store_name, machine_name, machine_type, plays,
                   TO_CHAR(ROUND(successes * 100 / NULLIF(plays, 0), 2),
                       'TM9', 'NLS_NUMERIC_CHARACTERS = ''.,''') || CASE WHEN plays > 0 THEN '%' END,
                   revenue
            FROM ranked
            """ + " ORDER BY " + order + ", machine_id FETCH FIRST :topN ROWS ONLY";
    }

    private static String m6(ModuleQuery query, MapSqlParameterSource parameters) {
        String order = "operatingRevAsc".equals(query.sort()) ? "operating_revenue ASC" : "abnormal_count DESC";
        return "WITH " + playTotals(query.startDate(), query.endDate(), parameters) + MACHINE_REVENUE + """
            , store_totals AS (
                SELECT s.매장ID AS store_id, s.매장명 AS store_name, s.지역명 AS region_name,
                       SUM(CASE WHEN m.status IN ('점검', '고장') THEN 1 ELSE 0 END) AS abnormal_count,
                       SUM(CASE WHEN m.status = '운영' THEN 1 ELSE 0 END) AS operating_count,
                       SUM(CASE WHEN m.status = '운영' THEN m.revenue ELSE 0 END) AS operating_revenue
                FROM 매장 s LEFT JOIN machine_revenue m ON m.store_id = s.매장ID
                GROUP BY s.매장ID, s.매장명, s.지역명
            ), compared AS (
                SELECT t.*, AVG(operating_revenue) OVER (PARTITION BY region_name) AS region_average
                FROM store_totals t
            )
            SELECT region_name, store_name, abnormal_count, operating_count, operating_revenue, ROUND(region_average, 2)
            FROM compared WHERE abnormal_count > 0 AND operating_revenue < region_average
            """ + optional("region_name", "region", query.region(), parameters)
            + " ORDER BY " + order + ", store_id";
    }

    private static String m7(ModuleQuery query, MapSqlParameterSource parameters) {
        String order = switch (query.sort()) {
            case "totalDesc" -> "total_revenue DESC";
            case "storeAsc" -> "store_name ASC";
            default -> "revenue_gap DESC";
        };
        return "WITH " + playTotals(query.startDate(), query.endDate(), parameters) + MACHINE_REVENUE + """
            , store_revenues AS (
                SELECT s.매장ID AS store_id, s.매장명 AS store_name, s.지역명 AS region_name,
                       SUM(CASE WHEN m.machine_type = '인형뽑기' THEN m.revenue ELSE 0 END) AS claw_revenue,
                       SUM(CASE WHEN m.machine_type = '가챠' THEN m.revenue ELSE 0 END) AS gacha_revenue
                FROM 매장 s LEFT JOIN machine_revenue m ON m.store_id = s.매장ID
                WHERE 1 = 1
            """ + optional("s.지역명", "region", query.region(), parameters) + """
                 GROUP BY s.매장ID, s.매장명, s.지역명
            )
            SELECT region_name, store_name, claw_revenue, gacha_revenue, claw_revenue + gacha_revenue AS total_revenue,
                   TO_CHAR(NVL(ROUND(claw_revenue * 100 / NULLIF(claw_revenue + gacha_revenue, 0), 2), 0),
                       'TM9', 'NLS_NUMERIC_CHARACTERS = ''.,''') || '%',
                   TO_CHAR(NVL(ROUND(gacha_revenue * 100 / NULLIF(claw_revenue + gacha_revenue, 0), 2), 0),
                       'TM9', 'NLS_NUMERIC_CHARACTERS = ''.,''') || '%',
                   ABS(claw_revenue - gacha_revenue) AS revenue_gap
            FROM store_revenues
            """ + " ORDER BY " + order + ", store_id";
    }

    private static String m8(ModuleQuery query, MapSqlParameterSource parameters) {
        String order = "stockAsc".equals(query.sort()) ? "quantity ASC, discharged DESC" : "discharged DESC, quantity ASC";
        return """
            WITH product_plays AS (
                SELECT p.상품ID AS product_id, COUNT(*) AS discharged
                FROM 플레이기록 p WHERE p.결과상태 = '성공'
            """ + period(query.startDate(), query.endDate(), parameters) + """
                 GROUP BY p.상품ID
            ), product_stock AS (
                SELECT 상품ID AS product_id, SUM(수량) AS quantity, COUNT(*) AS placements
                FROM 재고 GROUP BY 상품ID
            ), products AS (
                SELECT p.상품ID AS product_id, p.상품명 AS product_name, p.상품종류 AS product_type,
                       a.업체명 AS supplier_name, a.업체연락처 AS supplier_phone,
                       NVL(g.discharged, 0) AS discharged, NVL(r.quantity, 0) AS quantity, NVL(r.placements, 0) AS placements
                FROM 상품 p JOIN 공급업체 a ON a.업체ID = p.업체ID
                LEFT JOIN product_plays g ON g.product_id = p.상품ID
                LEFT JOIN product_stock r ON r.product_id = p.상품ID
                WHERE 1 = 1
            """ + optional("p.상품종류", "productType", query.productType(), parameters) + """
            )
            SELECT product_name, product_type, supplier_name, supplier_phone, discharged, quantity, placements
            FROM products
            WHERE discharged >= (SELECT AVG(discharged) FROM products)
              AND quantity <= (SELECT AVG(quantity) FROM products)
            """ + " ORDER BY " + order + ", product_id";
    }
}
