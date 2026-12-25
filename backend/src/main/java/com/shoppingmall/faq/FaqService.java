package com.shoppingmall.faq;

import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/**
 * 자주 묻는 질문(FAQ, ◆ 2026-12-24 구현창 초안). 손님은 보이는 것만, 관리자(상담 메뉴)는 쓰기·고치기·숨기기.
 * 답 글의 {자리}는 보일 때 지금 정책 표 값으로 바꿈 → 배송비·반품 기한이 바뀌어도 FAQ 글을 고치지 않아도 됨.
 * FAQ가 바뀌면 FaqChanged 이벤트를 냄 → 유사 검색 색인(search 패키지)이 그 FAQ의 임베딩을 다시 만듦.
 */
@Service
@RequiredArgsConstructor
public class FaqService {

    public static final Map<String, String> CATEGORIES = new LinkedHashMap<>();
    static {
        CATEGORIES.put("ORDER", "주문/결제");   // 가운뎃점(·)은 쇼핑몰 글꼴에서 안 보여 빗금
        CATEGORIES.put("DELIVERY", "배송");
        CATEGORIES.put("RETURN", "취소/반품/교환");
        CATEGORIES.put("POINT", "적립금");
        CATEGORIES.put("MEMBER", "회원");
        CATEGORIES.put("PRODUCT", "상품");
    }
    private static final Pattern SLOT = Pattern.compile("\\{([a-z_]+)}");

    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    /** similarQuestions: 같은 뜻 다른 말(유사 검색에 함께 씀, V61) */
    public record Faq(long faqId, String categoryCode, String categoryName, String question, String answer, int displayOrder, boolean displayed,
                      List<String> similarQuestions) {
    }

    /** similarQuestions가 null이면 그대로 둠, 목록이면 그것으로 바꿈 */
    public record Edit(String categoryCode, String question, String answer, Integer displayOrder, Boolean displayed, List<String> similarQuestions) {
    }

    /** FAQ 하나가 생기거나 바뀌거나 숨겨짐(faqId) */
    public record FaqChanged(long faqId) {
    }

    // ───────── 손님 ─────────

    /** 보이는 FAQ(분류 없으면 전부). 답의 {자리}는 지금 정책 값으로 채움 */
    public List<Faq> shown(String categoryCode) {
        String c = Rules.trimToNull(categoryCode);
        if (c != null && !CATEGORIES.containsKey(c)) throw ApiException.badRequest("INVALID_FAQ_CATEGORY", "없는 분류입니다");
        Map<String, String> v = policyValues();
        return rows("WHERE is_faq_displayed" + (c == null ? "" : " AND faq_category_code = ?"), c == null ? new Object[0] : new Object[]{c})
                .stream().map(f -> fill(f, v)).toList();
    }

    /** 보이는 FAQ 하나(채운 것). 숨겼거나 없으면 null */
    public Faq shownOne(long faqId) {
        var l = rows("WHERE is_faq_displayed AND faq_id = ?", new Object[]{faqId});
        return l.isEmpty() ? null : fill(l.get(0), policyValues());
    }

    /**
     * 낱말 검색(임베딩이 꺼져 있을 때 대신 씀): 묻는 말을 낱말로 나누고 끝의 조사(은·는·이·가·을·를·요…)를 떼어
     * 질문+답에 들어간 낱말 수로 순위를 매김. 낱말의 절반 이상이 맞는 것만. "확정은 언제 돼요" → 확정·언제
     */
    public List<Faq> keywordSearch(String q, int limit) {
        String t = Rules.trimToNull(q);
        if (t == null) return List.of();
        List<String> words = Arrays.stream(t.replaceAll("[?？!.,~]", " ").trim().split("\\s+"))
                .map(w -> w.replaceAll("(은|는|이|가|을|를|요|에|도|로|으로|돼요|되나요|해요|하나요)$", ""))
                .filter(w -> w.codePointCount(0, w.length()) >= 2).distinct().toList();
        if (words.isEmpty()) return List.of();
        int need = Math.max(1, (words.size() + 1) / 2);
        // 점수: 질문에 든 낱말 3점, 같은 뜻 다른 말에만 든 낱말 2점, 답에만 든 낱말 1점
        // (FAQ 30개가 되자 답에 "적립금"이 든 비회원 FAQ가, 180개가 되자 다른 말에 "적립금"이 든 주문 FAQ가 적립금 FAQ보다 앞에 나온 일)
        record Scored(Faq f, int n, int score) {
        }
        return shown(null).stream().map(f -> {
            String question = f.question().replace(" ", "");
            String similar = String.join(" ", f.similarQuestions()).replace(" ", "");
            String body = f.answer().replace(" ", "");
            int n = 0, score = 0;
            for (String w : words) {
                if (question.contains(w)) { n++; score += 3; }
                else if (similar.contains(w)) { n++; score += 2; }
                else if (body.contains(w)) { n++; score += 1; }
            }
            return new Scored(f, n, score);
        }).filter(x -> x.n() >= need).sorted((a, b) -> b.score() - a.score()).limit(limit).map(Scored::f).toList();
    }

    // ───────── 관리자 ─────────

    /** 관리자용: 숨긴 것까지 모든 FAQ를 {자리}를 채우지 않은 그대로 돌려준다. */
    public List<Faq> all() {
        return rows("", new Object[0]);
    }

    /** FAQ를 새로 만든다. 입력을 확인해 저장하고 같은 뜻 다른 말도 넣은 뒤 FaqChanged 이벤트를 내고 새 ID를 돌려준다. */
    @Transactional
    public long create(Edit e, long adminId) {
        var x = valid(e);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        jdbc.update("INSERT INTO faq (faq_category_code, faq_question, faq_answer, faq_display_order, is_faq_displayed, created_at, created_by, updated_at, updated_by) "
                + "VALUES (?,?,?,?,?,?,?,?,?)", x.categoryCode(), x.question(), x.answer(), x.displayOrder(), x.displayed(), now, adminId, now, adminId);
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (x.similarQuestions() != null) saveSimilar(id, x.similarQuestions(), adminId, now);
        events.publishEvent(new FaqChanged(id));
        return id;
    }

    /** FAQ를 고친다. 없으면 404. 같은 뜻 다른 말이 오면 통째로 바꾸고 FaqChanged 이벤트를 낸다. */
    @Transactional
    public void update(long faqId, Edit e, long adminId) {
        var x = valid(e);
        int n = jdbc.update("UPDATE faq SET faq_category_code = ?, faq_question = ?, faq_answer = ?, faq_display_order = ?, is_faq_displayed = ?, updated_at = ?, updated_by = ? "
                + "WHERE faq_id = ?", x.categoryCode(), x.question(), x.answer(), x.displayOrder(), x.displayed(), LocalDateTime.now().withNano(0), adminId, faqId);
        if (n == 0) throw ApiException.notFound("FAQ_NOT_FOUND", "FAQ를 찾을 수 없습니다");
        if (x.similarQuestions() != null) saveSimilar(faqId, x.similarQuestions(), adminId, LocalDateTime.now().withNano(0));
        events.publishEvent(new FaqChanged(faqId));
    }

    /** 입력을 확인하고 다듬어(앞뒤 공백 빼기, 순서 기본 0, 보이기 기본 true) 새 Edit로 돌려준다. 틀리면 400. */
    private Edit valid(Edit e) {
        if (e == null) throw ApiException.badRequest("INVALID_FAQ", "내용이 없습니다");
        String c = Rules.trimToNull(e.categoryCode());
        Rules.check(c != null && CATEGORIES.containsKey(c), "INVALID_FAQ_CATEGORY", "분류를 골라 주세요");
        String q = text(e.question(), 2, 200, "질문"), a = text(e.answer(), 5, 2000, "답변");
        int order = e.displayOrder() == null ? 0 : e.displayOrder();
        Rules.check(order >= 0 && order <= 9999, "INVALID_FAQ_ORDER", "순서는 0~9999로 써 주세요");
        List<String> similar = null;
        if (e.similarQuestions() != null) {
            similar = e.similarQuestions().stream().map(Rules::trimToNull).filter(Objects::nonNull).distinct().toList();
            Rules.check(similar.size() <= 10, "INVALID_FAQ_SIMILAR", "같은 뜻 다른 말은 10개까지 적을 수 있습니다");
            for (String t : similar) text(t, 2, 100, "같은 뜻 다른 말");
        }
        return new Edit(c, q, a, order, e.displayed() == null || e.displayed(), similar);
    }

    /** 같은 뜻 다른 말을 통째로 바꿈(지우고 다시 넣음). 임베딩은 이벤트를 받은 검색 쪽이 맞춤 */
    private void saveSimilar(long faqId, List<String> list, long adminId, LocalDateTime now) {
        jdbc.update("DELETE FROM faq_similar_question WHERE faq_id = ?", faqId);
        for (String t : list)
            jdbc.update("INSERT INTO faq_similar_question (faq_id, similar_question_text, created_at, created_by, updated_at, updated_by) VALUES (?,?,?,?,?,?)",
                    faqId, t, now, adminId, now, adminId);
    }

    /** 글의 앞뒤 공백을 빼고 글자 수가 min~max인지 확인해 돌려준다. 아니면 400. */
    private static String text(String s, int min, int max, String what) {
        String c = Rules.trimToNull(s);
        int n = c == null ? 0 : c.codePointCount(0, c.length());
        Rules.check(n >= min && n <= max, "INVALID_FAQ_TEXT", what + "은(는) " + min + "~" + max + "자로 써 주세요");
        return c;
    }

    // ───────── 공통 ─────────

    /** FAQ 표에서 where 조건에 맞는 줄을 분류·순서대로 읽고, 같은 뜻 다른 말을 붙여 돌려준다. */
    private List<Faq> rows(String where, Object[] args) {
        Map<Long, List<String>> similar = new HashMap<>();
        jdbc.query("SELECT faq_id, similar_question_text FROM faq_similar_question ORDER BY faq_similar_question_id",
                r -> { similar.computeIfAbsent(r.getLong(1), k -> new ArrayList<>()).add(r.getString(2)); });
        return jdbc.query("SELECT faq_id, faq_category_code, faq_question, faq_answer, faq_display_order, is_faq_displayed FROM faq " + where
                        + " ORDER BY FIELD(faq_category_code,'ORDER','DELIVERY','RETURN','POINT','MEMBER','PRODUCT'), faq_display_order, faq_id",
                (r, i) -> new Faq(r.getLong(1), r.getString(2), CATEGORIES.get(r.getString(2)), r.getString(3), r.getString(4), r.getInt(5), r.getBoolean(6),
                        similar.getOrDefault(r.getLong(1), List.of())), args);
    }

    /** 답 글의 {자리}를 v의 값으로 바꾼 새 Faq를 돌려준다. 값이 없는 자리는 그대로 둔다. */
    private static Faq fill(Faq f, Map<String, String> v) {
        Matcher m = SLOT.matcher(f.answer());
        StringBuilder b = new StringBuilder();
        while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(v.getOrDefault(m.group(1), m.group())));
        m.appendTail(b);
        return new Faq(f.faqId(), f.categoryCode(), f.categoryName(), f.question(), b.toString(), f.displayOrder(), f.displayed(), f.similarQuestions());
    }

    /** 답 글에 쓸 수 있는 정책 자리와 지금 값. 정책 표는 시작일이 있는 이력이라 지금 시각에 맞는 줄을 씀 */
    public Map<String, String> policyValues() {
        LocalDateTime now = LocalDateTime.now();
        var v = new LinkedHashMap<String, String>();
        one("SELECT base_delivery_fee_amount a, free_delivery_standard_amount b FROM delivery_fee_policy WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", now)
                .ifPresent(r -> { v.put("base_delivery_fee", won(r.get("a"))); v.put("free_delivery_from", won(r.get("b"))); });
        one("SELECT change_of_mind_return_day_count a, return_delivery_fee_amount b, exchange_round_trip_delivery_fee_amount c FROM return_policy "
                + "WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", now)
                .ifPresent(r -> { v.put("return_days", String.valueOf(r.get("a"))); v.put("return_delivery_fee", won(r.get("b"))); v.put("exchange_delivery_fee", won(r.get("c"))); });
        one("SELECT auto_confirm_day_count a, guest_cart_keep_day_count b FROM order_policy WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", now)
                .ifPresent(r -> { v.put("auto_confirm_days", String.valueOf(r.get("a"))); v.put("guest_cart_days", String.valueOf(r.get("b"))); });
        one("SELECT base_point_rate a, point_expire_month_count b, max_use_point_rate c, min_use_point_amount d FROM point_policy WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", now)
                .ifPresent(r -> { v.put("point_rate", new java.math.BigDecimal(String.valueOf(r.get("a"))).stripTrailingZeros().toPlainString()); v.put("point_expire_months", String.valueOf(r.get("b")));
                    v.put("point_max_rate", new java.math.BigDecimal(String.valueOf(r.get("c"))).stripTrailingZeros().toPlainString());
                    v.put("point_min_use", String.format("%,d", ((Number) r.get("d")).intValue())); });
        one("SELECT deposit_limit_minute_count a FROM payment_policy WHERE payment_method_code = 'VIRTUAL_ACCOUNT' AND policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", now)
                .ifPresent(r -> v.put("deposit_limit_hours", String.valueOf(((Number) r.get("a")).intValue() / 60)));
        return v;
    }

    /** sql로 첫 줄 하나를 읽어 돌려준다. 없으면 빈 Optional. */
    private Optional<Map<String, Object>> one(String sql, Object... args) {
        var l = jdbc.queryForList(sql, args);
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    /** 숫자를 "1,000원"처럼 쉼표 붙은 원 글로 바꾼다. null이면 "?원". */
    private static String won(Object n) {
        return n == null ? "?원" : String.format("%,d원", ((Number) n).longValue());
    }
}
