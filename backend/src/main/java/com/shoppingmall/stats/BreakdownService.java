package com.shoppingmall.stats;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.shoppingmall.common.web.ApiException;
import lombok.RequiredArgsConstructor;

/** 상세 통계. 요청 값은 분기 선택에만 사용하고, SQL에는 서버가 정한 식과 바인딩한 날짜만 넣는다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BreakdownService {
    private final JdbcTemplate jdbc;

    private static ApiException unknown() {
        return ApiException.badRequest("INVALID_REPORT", "지원하지 않는 통계입니다.");
    }

    private static final String PAID = " AND " + StatsService.PAID_ORDER;
    private static final String PERIOD = " o.ordered_at >= ? AND o.ordered_at < ?";
    private static final String ITEMS = """
        FROM orders o JOIN order_item i ON i.order_id=o.order_id
        JOIN product_variant v ON v.product_variant_id=i.product_variant_id
        JOIN product p ON p.product_id=v.product_id
        """;

    public List<Map<String,Object>> orders(String report, StatsService.Range range) {
        return switch (report) {
            case "products", "category", "options", "canceled", "maker" -> products(report, range);
            case "weekday", "hour", "channel", "source", "zone", "buyer" -> {
                String dimension = switch (report) {
                    case "weekday" -> "WEEKDAY(o.ordered_at)";
                    case "hour" -> "HOUR(o.ordered_at)";
                    case "channel" -> "o.order_channel_code";
                    case "source" -> "o.order_source_code";
                    case "zone" -> "COALESCE(LEFT(a.postal_code,2),'--')";
                    default -> "IF(o.member_id IS NULL,'비회원','회원')";
                };
                String join = report.equals("zone") ? " LEFT JOIN order_address a ON a.order_id=o.order_id " : "";
                yield jdbc.queryForList("SELECT " + dimension + " AS label, COUNT(*) AS n, "
                    + "SUM(o.expected_payment_amount) AS amount, SUM(o.used_point_amount) AS points, "
                    + "SUM(o.delivery_fee_amount + o.extra_delivery_fee_amount) AS shipping "
                    + "FROM orders o" + join + " WHERE" + PERIOD + PAID + " GROUP BY 1 ORDER BY 1", range.args());
            }
            default -> throw unknown();
        };
    }

    private List<Map<String,Object>> products(String report, StatsService.Range range) {
        String key = switch (report) {
            case "category" -> "COALESCE(g.display_group_id,0) AS gid, COALESCE(g.display_group_name,'미분류')";
            case "maker" -> "COALESCE(p.manufacture_company_name,'미등록') AS gid, COALESCE(p.manufacture_company_name,'미등록')";
            case "options" -> "v.product_variant_id AS gid, CONCAT_WS(' / ',p.product_name,i.color_name,i.size_name)";
            default -> "p.product_id AS gid, p.product_name";
        };
        String join = report.equals("category")
                ? " LEFT JOIN display_group g ON g.display_group_id=p.representative_display_group_id " : "";
        String status = report.equals("canceled") ? " = 'CANCELED'" : " <> 'CANCELED'";
        return jdbc.queryForList("SELECT " + key + " AS label, "
            + "COUNT(DISTINCT o.order_id) AS n, SUM(i.order_quantity) AS qty, SUM(i.order_item_payment_amount) AS amount "
            + ITEMS + join + " WHERE" + PERIOD + PAID + " AND i.order_item_status_code" + status
            + " GROUP BY 1,2 ORDER BY qty DESC, amount DESC, gid", range.args());
    }

    public List<Map<String,Object>> claims(StatsService.Range range) {
        return jdbc.queryForList("""
            SELECT p.product_id AS gid,p.product_name AS label,COUNT(DISTINCT r.return_request_id) AS n,
                   SUM(ri.return_request_quantity) AS qty,
                   SUM(IF(r.return_request_type_code='EXCHANGE',ri.return_request_quantity,0)) AS exchanges
            FROM return_request r JOIN return_item ri ON ri.return_request_id=r.return_request_id
            JOIN order_item i ON i.order_item_id=ri.order_item_id
            JOIN product_variant v ON v.product_variant_id=i.product_variant_id
            JOIN product p ON p.product_id=v.product_id
            WHERE r.return_requested_at >= ? AND r.return_requested_at < ? AND r.return_request_status_code <> 'REVOKED'
            GROUP BY 1,2 ORDER BY qty DESC, gid
            """, range.args());
    }

    public List<Map<String,Object>> interest(String report, StatsService.Range range) {
        String fields = "SELECT p.product_id AS gid,p.product_name AS label,";
        if (report.equals("cart") || report.equals("cartOptions")) {
            boolean options = report.equals("cartOptions");
            return jdbc.queryForList((options ? "SELECT v.product_variant_id AS gid, CONCAT_WS(' / ',p.product_name,v.color_code,v.size_code) AS label," : fields)
                + """
                COUNT(DISTINCT c.cart_id) AS n,SUM(i.cart_quantity) AS qty
                FROM cart_item i JOIN cart c ON c.cart_id=i.cart_id
                JOIN product_variant v ON v.product_variant_id=i.product_variant_id
                JOIN product p ON p.product_id=v.product_id
                WHERE i.created_at >= ? AND i.created_at < ? AND (c.expires_at IS NULL OR c.expires_at > NOW())
                GROUP BY 1,2 ORDER BY qty DESC,gid
                """, range.args());
        }
        String table = switch (report) {
            case "wishlist" -> "wishlist";
            case "likes" -> "product_like";
            default -> throw unknown();
        };
        return jdbc.queryForList(fields + "COUNT(*) AS n FROM " + table + " w JOIN product p ON p.product_id=w.product_id "
            + "WHERE w.created_at >= ? AND w.created_at < ? GROUP BY 1,2 ORDER BY n DESC,gid", range.args());
    }

    public List<Map<String,Object>> members(String report, StatsService.Range range) {
        return switch (report) {
            case "grade" -> jdbc.queryForList("""
                SELECT COALESCE(g.member_grade_name,'미지정') AS label, COUNT(*) AS n,
                       SUM(m.member_status_code='ACTIVE') AS active, SUM(m.withdrawn_at IS NOT NULL) AS withdrawn
                FROM member m LEFT JOIN member_grade g ON g.member_grade_id=m.member_grade_id
                WHERE m.joined_at >= ? AND m.joined_at < ? GROUP BY 1 ORDER BY n DESC, label
                """, range.args());
            case "points" -> jdbc.queryForList("""
                SELECT point_change_type_code AS label, COUNT(*) AS n,
                       SUM(GREATEST(point_change_amount,0)) AS added,
                       SUM(GREATEST(-point_change_amount,0)) AS deducted, SUM(point_change_amount) AS amount
                FROM point_history WHERE point_changed_at >= ? AND point_changed_at < ?
                GROUP BY 1 ORDER BY n DESC, label
                """, range.args());
            default -> throw unknown();
        };
    }
}
