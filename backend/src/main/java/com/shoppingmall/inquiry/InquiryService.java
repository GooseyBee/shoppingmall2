package com.shoppingmall.inquiry;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/**
 * 문의(문의 영역은 설계 보류 → 구현창이 정함 ◆, 대조표 5-24).
 * 상품 문의(PRD-11): 회원만, 비밀문의는 쓴 사람·관리자만 내용을 봄, 답변 전에만 고치기·지우기.
 * 상담(CSQ-01·02): 손님 1:1 문의(게시판)와 상담사가 받은 전화·채팅·이메일. 주문과 이어도 되고 안 이어도 됨.
 */
@Service
@RequiredArgsConstructor
public class InquiryService {

    public static final int PAGE_SIZE = 20;
    static final Set<String> METHODS = Set.of("PHONE", "CHAT", "EMAIL", "BOARD"), STATUSES = Set.of("RECEIVED", "IN_PROGRESS", "DONE");

    private final JdbcTemplate jdbc;

    /** 상품 문의 쓰기·고치기 입력: 내용과 비밀문의 여부 */
    public record Ask(String content, Boolean secret) {
    }

    /** 상담사가 적는 상담 입력: 상담방법·회원번호·주문번호(둘 다 비워도 됨)·제목·내용 */
    public record Consult(String method, Long memberId, Long orderId, String title, String content) {
    }

    /** 상담 답변 입력: 답변 내용과 바꿀 상태(RECEIVED·IN_PROGRESS·DONE) */
    public record Answer(String answer, String status) {
    }

    /** 글을 다듬고 글자 수(min~max)를 검사한 뒤 돌려줌. 어긋나면 code 오류 */
    static String text(String s, int min, int max, String code, String what) {
        String c = Rules.trimToNull(s);
        int n = c == null ? 0 : c.codePointCount(0, c.length());
        Rules.check(n >= min && n <= max, code, what + "은(는) " + min + "~" + max + "자로 써 주세요");
        return c;
    }

    /** 지금 시각(나노초를 0으로 맞춤) */
    private static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }

    /** 목록 한 쪽 응답을 만듦: 전체 개수·쪽 번호·쪽 크기·줄들 */
    private static Map<String, Object> page(Integer total, int p, List<Map<String, Object>> rows) {
        var m = new LinkedHashMap<String, Object>();
        m.put("total", total);
        m.put("page", p);
        m.put("pageSize", PAGE_SIZE);
        m.put("rows", rows);
        return m;
    }

    // ───────── 상품 문의 ─────────

    /** 상품 문의 쓰기(회원만): 내용 5~1000자 검사, 상품이 있는지 확인 후 저장. 새 문의 번호를 돌려줌 */
    @Transactional
    public long ask(long memberId, long productId, Ask a) {
        String content = text(a == null ? null : a.content(), 5, 1000, "INVALID_INQUIRY_CONTENT", "문의");
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM product WHERE product_id = ?", Integer.class, productId);
        if (n == null || n == 0) throw ApiException.notFound("PRODUCT_NOT_FOUND", "상품을 찾을 수 없습니다");
        LocalDateTime now = now();
        jdbc.update("INSERT INTO product_inquiry (product_id, member_id, inquiry_content, is_inquiry_secret, inquiry_written_at, created_at, updated_at) VALUES (?,?,?,?,?,?,?)",
                productId, memberId, content, Boolean.TRUE.equals(a.secret()), now, now, now);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 내가 쓴 문의이고 아직 답변 전인지 확인하며 잠금. 아니면 INQUIRY_NOT_FOUND·ALREADY_ANSWERED 오류 */
    private void mineUnanswered(long memberId, long inquiryId) {
        var l = jdbc.queryForList("SELECT inquiry_answered_at FROM product_inquiry WHERE product_inquiry_id = ? AND member_id = ? FOR UPDATE", inquiryId, memberId);
        if (l.isEmpty()) throw ApiException.notFound("INQUIRY_NOT_FOUND", "문의를 찾을 수 없습니다");
        if (l.get(0).get("inquiry_answered_at") != null) throw ApiException.conflict("ALREADY_ANSWERED", "답변이 달린 문의는 고치거나 지울 수 없습니다");
    }

    /** 내 상품 문의 고치기(답변 전에만): 내용과 비밀문의 여부를 바꿈 */
    @Transactional
    public void editAsk(long memberId, long inquiryId, Ask a) {
        String content = text(a == null ? null : a.content(), 5, 1000, "INVALID_INQUIRY_CONTENT", "문의");
        mineUnanswered(memberId, inquiryId);
        jdbc.update("UPDATE product_inquiry SET inquiry_content = ?, is_inquiry_secret = ?, updated_at = ? WHERE product_inquiry_id = ?",
                content, Boolean.TRUE.equals(a.secret()), now(), inquiryId);
    }

    /** 내 상품 문의 지우기(답변 전에만) */
    @Transactional
    public void deleteAsk(long memberId, long inquiryId) {
        mineUnanswered(memberId, inquiryId);
        jdbc.update("DELETE FROM product_inquiry WHERE product_inquiry_id = ?", inquiryId);
    }

    /** 상품 화면: 최근 것부터. 비밀문의는 쓴 사람이 아니면 내용·답변을 가림 */
    @Transactional(readOnly = true)
    public Map<String, Object> forProduct(long productId, Long viewer, int page) {
        int p = Math.max(1, page);
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM product_inquiry WHERE product_id = ?", Integer.class, productId);
        var rows = jdbc.queryForList("SELECT q.product_inquiry_id AS inquiryId, q.member_id, q.inquiry_content AS content, q.is_inquiry_secret AS secret, "
                + "q.inquiry_written_at AS writtenAt, q.inquiry_answer_content AS answer, q.inquiry_answered_at AS answeredAt, "
                + "(SELECT ml.login_identifier FROM member_login ml WHERE ml.member_id = q.member_id AND ml.login_method_code = 'ID' LIMIT 1) AS loginId "
                + "FROM product_inquiry q WHERE q.product_id = ? ORDER BY q.inquiry_written_at DESC, q.product_inquiry_id DESC LIMIT ? OFFSET ?",
                productId, PAGE_SIZE, (p - 1) * PAGE_SIZE);
        for (var r : rows) {
            long writer = ((Number) r.remove("member_id")).longValue();   // 회원번호는 화면에 보내지 않음
            boolean mine = viewer != null && viewer == writer;
            r.put("mine", mine);
            r.put("writer", mask((String) r.remove("loginId")));
            if (Boolean.TRUE.equals(r.get("secret")) && !mine) {
                r.put("content", null);
                r.put("answer", null);
            }
        }
        return page(total, p, rows);
    }

    /** 아이디 앞 3자 + ***(후기와 같음) */
    static String mask(String id) {
        if (id == null || id.isBlank()) return "회원";
        return id.substring(0, Math.min(3, id.length())) + "***";
    }

    // ───────── 1:1 문의(손님 쪽 상담) ─────────

    /** 손님이 쓰는 1:1 문의 = 상담방법 게시판. 주문을 고르면 내 주문만 */
    @Transactional
    public long askOneToOne(long memberId, Long orderId, String title, String content) {
        return insertConsultation("BOARD", memberId, orderId, title, content, null);
    }

    /** 내가 쓴 1:1 문의(게시판) 목록을 최근 것부터, 답변·이어진 주문번호와 함께 돌려줌 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> mine(long memberId) {
        return jdbc.queryForList("SELECT c.consultation_id AS consultationId, c.consultation_title AS title, c.consultation_content AS content, "
                + "c.consultation_status_code AS status, c.consultation_received_at AS receivedAt, c.consultation_answer_content AS answer, "
                + "c.consultation_answered_at AS answeredAt, o.order_number AS orderNumber FROM consultation c LEFT JOIN orders o ON o.order_id = c.order_id "
                + "WHERE c.member_id = ? AND c.consultation_method_code = 'BOARD' ORDER BY c.consultation_received_at DESC, c.consultation_id DESC", memberId);
    }

    /** 상담 1줄 저장 공통: 상담방법·제목(2~100자)·내용(5~2000자)을 검사하고, 회원·주문(회원이 있으면 그 회원 주문만)을 확인한 뒤 접수 상태로 넣음 */
    private long insertConsultation(String method, Long memberId, Long orderId, String title, String content, Long workerId) {
        Rules.check(method != null && METHODS.contains(method), "INVALID_METHOD", "상담방법을 골라 주세요");
        String t = text(title, 2, 100, "INVALID_TITLE", "제목");
        String c = text(content, 5, 2000, "INVALID_CONSULTATION_CONTENT", "내용");
        if (memberId != null) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE member_id = ?", Integer.class, memberId);
            if (n == null || n == 0) throw ApiException.notFound("MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다");
        }
        if (orderId != null) {
            var o = jdbc.queryForList("SELECT member_id FROM orders WHERE order_id = ?", orderId);
            boolean ok = !o.isEmpty() && (memberId == null || (o.get(0).get("member_id") instanceof Number m && m.longValue() == memberId));
            if (!ok) throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
        }
        LocalDateTime now = now();
        jdbc.update("INSERT INTO consultation (consultation_method_code, consultation_status_code, member_id, order_id, consultation_title, consultation_content, "
                + "consultation_received_at, created_at, created_by, updated_at, updated_by) VALUES (?, 'RECEIVED', ?,?,?,?,?,?,?,?,?)",
                method, memberId, orderId, t, c, now, now, workerId, now, workerId);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    // ───────── 관리자(상담 메뉴) ─────────

    /** 상담사가 받은 전화·채팅·이메일을 적음(게시판은 손님만 씀) */
    @Transactional
    public long record(Consult c, long workerId) {
        Rules.check(c != null && !"BOARD".equals(c.method()), "INVALID_METHOD", "게시판(1:1 문의)은 손님이 씁니다. 전화·채팅·이메일 중에서 골라 주세요");
        return insertConsultation(c.method(), c.memberId(), c.orderId(), c.title(), c.content(), workerId);
    }

    /** 관리자 상담 목록: 상태(OPEN은 완료 아닌 것)·상담방법·회원·주문으로 걸러, 완료 안 된 것·먼저 받은 것부터 한 쪽씩 돌려줌 */
    @Transactional(readOnly = true)
    public Map<String, Object> adminConsultations(String status, String method, Long memberId, Long orderId, int page) {
        int p = Math.max(1, page);
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            Rules.check(STATUSES.contains(status) || "OPEN".equals(status), "INVALID_STATUS", "상태를 확인해 주세요");
            if ("OPEN".equals(status)) where.append(" AND c.consultation_status_code <> 'DONE'");
            else { where.append(" AND c.consultation_status_code = ?"); args.add(status); }
        }
        if (method != null && !method.isBlank()) {
            Rules.check(METHODS.contains(method), "INVALID_METHOD", "상담방법을 확인해 주세요");
            where.append(" AND c.consultation_method_code = ?");
            args.add(method);
        }
        if (memberId != null) { where.append(" AND c.member_id = ?"); args.add(memberId); }
        if (orderId != null) { where.append(" AND c.order_id = ?"); args.add(orderId); }
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM consultation c" + where, Integer.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(PAGE_SIZE);
        pageArgs.add((p - 1) * PAGE_SIZE);
        var rows = jdbc.queryForList("SELECT c.consultation_id, c.consultation_method_code, c.consultation_status_code, c.member_id, c.order_id, o.order_number, "
                + "c.consultation_title, c.consultation_content, c.consultation_received_at, c.consultation_answer_content, c.consultation_answered_at, "
                + "c.handler_admin_id, a.admin_name AS handler_admin_name FROM consultation c "
                + "LEFT JOIN orders o ON o.order_id = c.order_id LEFT JOIN admin a ON a.admin_id = c.handler_admin_id" + where
                + " ORDER BY c.consultation_status_code = 'DONE', c.consultation_received_at, c.consultation_id LIMIT ? OFFSET ?", pageArgs.toArray());
        return page(total, p, rows);
    }

    /** 답변·상태 바꾸기. 완료는 답변이 있어야 함. 돌려주는 값은 회원번호(접속기록 대상, 없으면 null) */
    @Transactional
    public Long answerConsultation(long consultationId, Answer a, long workerId) {
        Rules.check(a != null && a.status() != null && STATUSES.contains(a.status()), "INVALID_STATUS", "상태를 골라 주세요");
        var l = jdbc.queryForList("SELECT member_id, consultation_answer_content FROM consultation WHERE consultation_id = ? FOR UPDATE", consultationId);
        if (l.isEmpty()) throw ApiException.notFound("CONSULTATION_NOT_FOUND", "상담을 찾을 수 없습니다");
        String answer = Rules.trimToNull(a.answer());
        if (answer != null) answer = text(answer, 2, 2000, "INVALID_ANSWER", "답변");
        else answer = (String) l.get(0).get("consultation_answer_content");
        Rules.check(!"DONE".equals(a.status()) || answer != null, "ANSWER_REQUIRED", "완료하려면 답변을 적어 주세요");
        LocalDateTime now = now();
        boolean newAnswer = Rules.trimToNull(a.answer()) != null;
        jdbc.update("UPDATE consultation SET consultation_status_code = ?, consultation_answer_content = ?, "
                + "consultation_answered_at = CASE WHEN ? THEN ? ELSE consultation_answered_at END, handler_admin_id = ?, updated_at = ?, updated_by = ? WHERE consultation_id = ?",
                a.status(), answer, newAnswer, now, workerId, now, workerId, consultationId);
        return l.get(0).get("member_id") instanceof Number m ? m.longValue() : null;
    }

    /** 관리자 상품 문의 목록: view가 WAITING이면 답변 전 것만. 답변 전 것을 먼저, 한 쪽씩 돌려줌 */
    @Transactional(readOnly = true)
    public Map<String, Object> adminInquiries(String view, int page) {
        int p = Math.max(1, page);
        String where = "WAITING".equals(view) ? " WHERE q.inquiry_answered_at IS NULL" : "";
        Rules.check(view == null || view.isBlank() || "WAITING".equals(view), "INVALID_VIEW", "보기 조건을 확인해 주세요");
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM product_inquiry q" + where, Integer.class);
        var rows = jdbc.queryForList("SELECT q.product_inquiry_id, q.product_id, pr.product_name, q.member_id, q.inquiry_content, q.is_inquiry_secret, q.inquiry_written_at, "
                + "q.inquiry_answer_content, q.inquiry_answered_at, a.admin_name AS answer_admin_name FROM product_inquiry q JOIN product pr ON pr.product_id = q.product_id "
                + "LEFT JOIN admin a ON a.admin_id = q.answer_admin_id" + where
                + " ORDER BY q.inquiry_answered_at IS NOT NULL, q.inquiry_written_at" + (where.isEmpty() ? " DESC" : "") + ", q.product_inquiry_id LIMIT ? OFFSET ?",
                PAGE_SIZE, (p - 1) * PAGE_SIZE);
        return page(total, p, rows);
    }

    /** 상품 문의 답변(고쳐 쓰기도 됨). 돌려주는 값은 회원번호 */
    @Transactional
    public long answerInquiry(long inquiryId, String answer, long workerId) {
        String t = text(answer, 2, 2000, "INVALID_ANSWER", "답변");
        var l = jdbc.queryForList("SELECT member_id FROM product_inquiry WHERE product_inquiry_id = ? FOR UPDATE", inquiryId);
        if (l.isEmpty()) throw ApiException.notFound("INQUIRY_NOT_FOUND", "문의를 찾을 수 없습니다");
        LocalDateTime now = now();
        jdbc.update("UPDATE product_inquiry SET inquiry_answer_content = ?, inquiry_answered_at = ?, answer_admin_id = ?, updated_at = ?, updated_by = ? WHERE product_inquiry_id = ?",
                t, now, workerId, now, workerId, inquiryId);
        return ((Number) l.get(0).get("member_id")).longValue();
    }
}
