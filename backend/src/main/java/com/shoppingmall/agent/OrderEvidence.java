package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import com.shoppingmall.common.web.ApiException;
import lombok.RequiredArgsConstructor;

/**
 * 주문 증거 모으기: 주문마다 결제·상품·적립금·출고 숫자를 따로 모아 서로 맞는지 대조하고(inspect),
 * 주문 하나에 생긴 일을 시간 순으로 보여 줌(timeline)
 */
@Component
@RequiredArgsConstructor
class OrderEvidence {
    private final JdbcTemplate db;

    // Aggregating each ledger independently prevents payment × item × refund fan-out.
    record Snapshot(Long id, long expected, long approved, int approvals, boolean collected,
                    boolean pending, boolean fulfilled, int inFlight, long points, long allocated,
                    long used, long due, long restored, int stockDifferences) {
        /**
         * 이 주문의 숫자를 대조해 어긋난 것을 보고서에 발견으로 적음: 결제 응답 모름, 중복 승인, 금액, 결제·상품 상태,
         * 적립금 합계, 적립금 돌려주기, 출고 수량
         */
        void inspect(Report report) {
            if (inFlight > 0) add(report,"PAYMENT_UNKNOWN","UNKNOWN","승인중 " + inFlight, "대행사 응답 유실 가능 · PaymentJobs 재조회 결과 확인");
            if (approvals > 1) add(report,"MULTIPLE_APPROVALS","HIGH","승인 " + approvals,"중복 승인과 취소 이력 대조");
            if (approvals > 0 && approved != expected)
                add(report,"AMOUNT","HIGH","예정 " + expected + " / 승인 " + approved,"주문 수납액과 승인 원장 대조");
            if (expected > 0 && (collected != (approvals > 0) || collected && pending || !collected && fulfilled && inFlight == 0))
                add(report,"PAYMENT_STATE","HIGH","수납완료 " + collected + " / 승인 " + approvals + " / 입금전 상품 " + pending + " / 이행 " + fulfilled,"수납과 상품 상태 전이 확인");
            if (points != used || points != allocated)
                add(report,"POINT_TOTAL","HIGH","주문 " + points + " / 사용 " + used + " / 배분 " + allocated,"사용 원장 및 상품별 배분 합 확인");
            if (due != restored)
                add(report,"POINT_RETURN","HIGH","복원 대상 " + due + " / 복원 " + restored,"취소·반품 상품별 몫과 복원 이력 확인");
            if (stockDifferences > 0)
                add(report,"STOCK","HIGH","출고 불일치 단품 " + stockDifferences,"유효 송장 수량과 순출고 이력 대조");
        }
        /** 이 주문 번호로 발견 한 줄(코드, 심각도, 근거, 할 일)을 보고서에 더함 */
        private void add(Report r, String code, String severity, String evidence, String advice) {
            r.findings.add(new Finding(id, code, severity, evidence, advice));
        }
    }

    private static final String SNAPSHOTS = """
        WITH scope_orders AS (SELECT order_id,expected_payment_amount,used_point_amount FROM orders
          WHERE ((? IS NULL AND ordered_at >= CURDATE() - INTERVAL ? DAY) OR order_id=?)),
        amounts AS (SELECT c.order_id, MAX(c.collection_status_code='PAID') collected,
          SUM(IF(p.payment_status_code IN ('PAID','PARTIAL_CANCELED','CANCELED'),p.approved_payment_amount,0)) approved,
          SUM(p.payment_status_code IN ('PAID','PARTIAL_CANCELED','CANCELED')) approvals,
          SUM(p.payment_status_code='IN_PROGRESS') flight
          FROM scope_orders JOIN payment_collection c USING(order_id) LEFT JOIN payment p USING(payment_collection_id)
          WHERE c.collection_reason_code='ORDER' GROUP BY c.order_id),
        items AS (SELECT order_id, MAX(order_item_status_code='PENDING') pending,
          MAX(order_item_status_code NOT IN ('PENDING','CANCELED')) fulfilled,
          SUM(point_discount_amount) allocated,
          SUM(IF(order_item_status_code IN ('CANCELED','RETURNED'),point_discount_amount,0)) due
          FROM scope_orders JOIN order_item USING(order_id) GROUP BY order_id),
        points AS (SELECT order_id, SUM(IF(point_change_type_code='USE',-point_change_amount,0)) spent,
          SUM(IF(point_change_type_code='USE_CNCL',point_change_amount,0)) restored
          FROM scope_orders JOIN point_history USING(order_id) GROUP BY order_id),
        movements AS (
          SELECT d.order_id,di.sent_product_variant_id product_variant_id,di.delivery_quantity qty FROM scope_orders
          JOIN delivery d USING(order_id) JOIN delivery_item di USING(delivery_id)
          WHERE d.delivery_reason_code NOT IN ('PICKUP','RETURN_BACK') AND d.delivery_status_code<>'CANCELED'
          UNION ALL SELECT order_id,product_variant_id,stock_change_quantity FROM scope_orders
          JOIN stock_change_history USING(order_id) WHERE stock_change_reason_code IN ('OUT','OUT_CNCL')),
        differences AS (SELECT order_id, product_variant_id FROM movements GROUP BY order_id,product_variant_id HAVING SUM(qty)<>0)
        SELECT s.*, a.approved,a.approvals,a.collected,i.pending,i.fulfilled,a.flight,i.allocated,p.spent,i.due,p.restored,
          (SELECT COUNT(*) FROM differences x WHERE x.order_id=s.order_id) stock_diff
        FROM scope_orders s LEFT JOIN amounts a USING(order_id) LEFT JOIN items i USING(order_id)
          LEFT JOIN points p USING(order_id) ORDER BY s.order_id
        """;

    /**
     * 주문 번호가 없으면 오늘 주문 전부, 있으면 그 주문의 숫자 모음(Snapshot)을 만들어 대조하고, 환불도 대조함.
     * 고른 주문이 없으면 '찾지 못함' 오류. 숫자 모음 목록을 돌려줌
     */
    List<Snapshot> inspect(Long id, Report report) { return inspect(id,0,report); }

    /** 주문 번호가 없을 때 오늘부터 지난 days일 주문까지 넓혀 대조함(0이면 오늘만) */
    List<Snapshot> inspect(Long id, int days, Report report) {
        var rows = db.query(SNAPSHOTS, (r,n) -> new Snapshot(r.getLong("order_id"), r.getLong("expected_payment_amount"),
                r.getLong("approved"),r.getInt("approvals"),r.getBoolean("collected"),r.getBoolean("pending"),
                r.getBoolean("fulfilled"),r.getInt("flight"),r.getLong("used_point_amount"),r.getLong("allocated"),
                r.getLong("spent"),r.getLong("due"),r.getLong("restored"),r.getInt("stock_diff")), id,days,id);
        if (id != null && rows.isEmpty()) throw ApiException.notFound("ORDER_NOT_FOUND","주문을 찾지 못했습니다");
        report.facts.put("검사 주문", rows.size());
        if (id == null) report.facts.put("검사 범위", days==0 ? "오늘 주문" : "오늘과 지난 " + days + "일 주문");
        rows.forEach(s -> s.inspect(report));
        db.query("""
            SELECT o.order_id,f.refund_id,f.refund_status_code,f.refund_amount,
              SUM(IF(c.cancel_status_code='DONE',c.cancel_amount,0)) canceled,
              SUM(c.cancel_status_code='REQUESTED') waiting
            FROM orders o JOIN refund f USING(order_id) LEFT JOIN payment_cancel c USING(refund_id)
            WHERE ((? IS NULL AND o.ordered_at>=CURDATE() - INTERVAL ? DAY) OR o.order_id=?)
            GROUP BY o.order_id,f.refund_id,f.refund_status_code,f.refund_amount
            """, r -> {
            refund(report,r.getLong(1),r.getLong(2),r.getString(3),r.getLong(4),r.getLong(5),r.getInt(6));
        },id,days,id);
        return rows;
    }

    /** 환불 한 건의 금액과 결제 취소 합계를 대조해 넘치거나 모자라면 REFUND_AMOUNT, 처리 중·실패·대기면 REFUND_UNKNOWN 발견을 남김 */
    static void refund(Report r, long order, long refund, String status, long amount, long canceled, int waiting) {
        String evidence = "환불 #" + refund + " " + status + " " + amount + " / 취소완료 " + canceled;
        if (canceled > amount || "DONE".equals(status) && amount != canceled && waiting == 0)
            r.findings.add(new Finding(order,"REFUND_AMOUNT","HIGH", evidence,"중복 취소·수동 환불 원장 확인"));
        else if (waiting > 0 || "IN_PROGRESS".equals(status) || "FAILED".equals(status))
            r.findings.add(new Finding(order,"REFUND_UNKNOWN","UNKNOWN",evidence,"재환불 전 대행사 처리 결과 확인"));
    }

    /**
     * 주문 타임머신: 주문 하나의 주문·상품 상태·재고·적립금·결제·배송·반품·환불 기록과, 내가 돌린 AI 점검·모의 복구 기록을
     * 시간 순으로 모아 돌려줌. 복구 기록은 includeRecovery가 참일 때만 넣음
     */
    List<Map<String,Object>> timeline(long id, long owner, boolean includeRecovery) {
        // Do not project payloads, names, notes, identifiers from the gateway, or shipping addresses.
        var params = new ArrayList<Object>();
        params.add(owner);
        params.add(includeRecovery);
        params.addAll(Collections.nCopies(16,id));
        return db.queryForList("""
            WITH visible_runs AS (
              SELECT agent_run_id,created_at,agent_code,order_id FROM agent_run
              WHERE created_by=? AND (agent_code<>'RECOVERY' OR ?)
            )
            SELECT * FROM (
            SELECT 'ORDER' requiredMenu,ordered_at eventAt,'CUSTOMER' actor,'주문 생성' detail,'BUSINESS' source FROM orders WHERE order_id=?
            UNION ALL SELECT 'ORDER',status_changed_at,change_actor_code,CONCAT('상품 ',changed_status_code),'BUSINESS'
              FROM order_item_status_history h JOIN order_item i USING(order_item_id) WHERE i.order_id=?
            UNION ALL SELECT 'STOCK',stock_changed_at,IF(worker_id IS NULL,'SYSTEM','ADMIN'),CONCAT('재고 ',stock_change_reason_code,' ',stock_change_quantity),'BUSINESS'
              FROM stock_change_history WHERE order_id=?
            UNION ALL SELECT 'MEMBER',point_changed_at,IF(worker_id IS NULL,'SYSTEM','ADMIN'),CONCAT('적립금 ',point_change_type_code,' ',point_change_amount),'BUSINESS'
              FROM point_history WHERE order_id=?
            UNION ALL SELECT 'PAYMENT',payment_requested_at,'SYSTEM','결제 요청','BUSINESS' FROM payment JOIN payment_collection USING(payment_collection_id) WHERE order_id=?
            UNION ALL SELECT 'PAYMENT',payment_approved_at,'SYSTEM',CONCAT('결제 승인 ',approved_payment_amount),'BUSINESS' FROM payment JOIN payment_collection USING(payment_collection_id) WHERE order_id=?
            UNION ALL SELECT 'PAYMENT',provider_requested_at,'SYSTEM',CONCAT('대행사 요청 ',provider_request_type_code,' · 결과 ',provider_request_result_code),'BUSINESS'
              FROM payment_provider_request JOIN payment USING(payment_id) JOIN payment_collection USING(payment_collection_id) WHERE order_id=?
            UNION ALL SELECT 'DELIVERY',tracking_printed_at,'ADMIN','송장 출력','BUSINESS' FROM delivery WHERE order_id=?
            UNION ALL SELECT 'DELIVERY',delivery_completed_at,delivery_completed_actor_code,'배송 완료','BUSINESS' FROM delivery WHERE order_id=?
            UNION ALL SELECT 'RETURN',return_requested_at,request_actor_code,'반품·교환 요청','BUSINESS' FROM return_request WHERE order_id=?
            UNION ALL SELECT 'PAYMENT',refund_requested_at,'SYSTEM','환불 요청','BUSINESS' FROM refund WHERE order_id=?
            UNION ALL SELECT 'PAYMENT',refund_completed_at,'SYSTEM',CONCAT('환불 완료 ',refund_amount),'BUSINESS' FROM refund WHERE order_id=?
            UNION ALL SELECT 'ADMIN',created_at,'AI',agent_finding_code,'OBSERVED' FROM agent_finding WHERE order_id=? AND agent_run_id IN (SELECT agent_run_id FROM visible_runs)
            UNION ALL SELECT 'ADMIN',created_at,'AI',agent_code,'OBSERVED' FROM visible_runs WHERE order_id=?
            UNION ALL SELECT 'ADMIN',c.agent_tool_decided_at,'ADMIN',IF(c.agent_tool_call_status_code='REJECTED','모의 복구 거절','모의 복구 승인'),'OBSERVED'
              FROM recovery_plan p JOIN visible_runs r USING(agent_run_id) JOIN agent_tool_call c USING(agent_tool_call_id) WHERE r.order_id=?
            UNION ALL SELECT 'ADMIN',p.updated_at,'SYSTEM','모의 복구 재검사','OBSERVED'
              FROM recovery_plan p JOIN visible_runs r USING(agent_run_id) WHERE r.order_id=? AND p.recovery_result IS NOT NULL
            ) events WHERE eventAt IS NOT NULL ORDER BY eventAt, source, detail
            """, params.toArray());
    }
}
