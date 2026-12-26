import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 회원 5만 명 규모 예시 데이터 생성기(3년치, 기존 데이터는 그대로 두고 더함).
 * 비율(◆ 추정, 출처는 대화 기록): 구매 회원 50%, 그중 재구매 30%(평균 3.5회), 주문당 상품 1.76개,
 * 후기 주문의 10%, 반품 주문의 20%. 쓰는 법: java Gen.java <자료폴더> <출력.sql>
 * 암호화 키는 환경변수 CRYPTO_AES_KEY, CRYPTO_HMAC_KEY에서 읽음(앱의 CryptoService와 같은 형식).
 */
public class Gen {
    static final LocalDateTime START = LocalDateTime.of(2023, 12, 26, 0, 0);
    static final LocalDateTime END = LocalDateTime.of(2026, 12, 25, 23, 0);
    static final int NEW_MEMBERS = 49_980;
    static final DateTimeFormatter F = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    static final Random R = new Random(20261226L);
    static final SecureRandom IVR = new SecureRandom();
    static SecretKeySpec AES, HMAC;

    // ---------- 출력 ----------
    static Writer out;
    static final Map<String, Tbl> T = new LinkedHashMap<>();
    static final class Tbl {
        final String name, cols; final List<String> rows = new ArrayList<>();
        Tbl(String n, String c) { name = n; cols = c; }
        void add(Object... v) {
            StringBuilder b = new StringBuilder("(");
            for (int i = 0; i < v.length; i++) { if (i > 0) b.append(','); b.append(lit(v[i])); }
            rows.add(b.append(')').toString());
        }
        void flush() throws IOException {
            for (int i = 0; i < rows.size(); i += 500) {
                out.write("INSERT INTO " + name + " (" + cols + ") VALUES\n");
                out.write(String.join(",\n", rows.subList(i, Math.min(rows.size(), i + 500))));
                out.write(";\n");
            }
            System.err.printf("%-32s %,d%n", name, rows.size());
        }
    }
    static Tbl t(String key, String table, String cols) { return T.computeIfAbsent(key, k -> new Tbl(table, cols)); }
    static String lit(Object o) {
        if (o == null) return "NULL";
        if (o instanceof Number || o instanceof Boolean) return o instanceof Boolean b ? (b ? "1" : "0") : o.toString();
        if (o instanceof LocalDateTime d) return "'" + F.format(d) + "'";
        if (o instanceof LocalDate d) return "'" + d + "'";
        return "'" + o.toString().replace("\\", "\\\\").replace("'", "''") + "'";
    }

    // ---------- 암호화(CryptoService와 같은 형식) ----------
    static String enc(String plain) {
        if (plain == null) return null;
        try {
            byte[] iv = new byte[12]; IVR.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, AES, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[12 + ct.length];
            System.arraycopy(iv, 0, all, 0, 12); System.arraycopy(ct, 0, all, 12, ct.length);
            return "v1:" + Base64.getEncoder().encodeToString(all);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    static String hmac(String plain) {
        try { Mac m = Mac.getInstance("HmacSHA256"); m.init(HMAC); return HexFormat.of().formatHex(m.doFinal(plain.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    static SecretKeySpec key(String env, String alg) {
        String v = System.getenv(env);
        if (v == null) throw new IllegalStateException(env + " 없음");
        byte[] k = Base64.getDecoder().decode(v.trim());
        if (k.length != 32) throw new IllegalStateException(env + " 길이");
        return new SecretKeySpec(k, alg);
    }

    // ---------- 도우미 ----------
    static int ri(int a, int b) { return a + R.nextInt(b - a + 1); }
    static boolean p(double x) { return R.nextDouble() < x; }
    static <X> X pick(X[] a) { return a[R.nextInt(a.length)]; }
    static LocalDateTime between(LocalDateTime a, LocalDateTime b) {
        long s = Duration.between(a, b).getSeconds();
        return s <= 0 ? a : a.plusSeconds((long) (R.nextDouble() * s));
    }
    static LocalDateTime mins(LocalDateTime d, int a, int b) { return d.plusMinutes(ri(a, b)); }
    static String weighted(String spec) { // "A:55,B:30"
        String[] parts = spec.split(","); int tot = 0;
        for (String s : parts) tot += Integer.parseInt(s.split(":")[1]);
        int x = R.nextInt(tot);
        for (String s : parts) { String[] kv = s.split(":"); x -= Integer.parseInt(kv[1]); if (x < 0) return kv[0]; }
        throw new IllegalStateException();
    }

    static final String[] SUR = "김,이,박,최,정,강,조,윤,장,임,한,오,서,신,권,황,안,송,류,홍".split(",");
    static final String[] GIV = "민,서,지,현,수,윤,하,은,준,도,연,우,예,진,유,채,다,시,재,아,원,호,빈,린,율,경,나,혜,성,희".split(",");
    static String name() { return pick(SUR) + pick(GIV) + pick(GIV); }
    static final String[][] ADDR = {
        {"06236", "서울특별시 강남구 테헤란로 152"}, {"04524", "서울특별시 중구 세종대로 110"}, {"03925", "서울특별시 마포구 월드컵북로 400"},
        {"07326", "서울특별시 영등포구 여의대로 108"}, {"05551", "서울특별시 송파구 올림픽로 300"}, {"13494", "경기도 성남시 분당구 판교역로 235"},
        {"16677", "경기도 수원시 영통구 광교로 156"}, {"10391", "경기도 고양시 일산동구 중앙로 1275"}, {"21999", "인천광역시 연수구 송도과학로 32"},
        {"48058", "부산광역시 해운대구 센텀중앙로 79"}, {"41585", "대구광역시 북구 대학로 80"}, {"61452", "광주광역시 동구 금남로 245"},
        {"34126", "대전광역시 유성구 대학로 99"}, {"44677", "울산광역시 남구 삼산로 274"}, {"63122", "제주특별자치도 제주시 문연로 6"}};
    static final String[] MSG = {"문 앞에 놓아 주세요", "부재 시 경비실에 맡겨 주세요", "배송 전 연락 부탁드립니다", "파손 주의 부탁드려요", "택배함에 넣어 주세요"};
    static final String[] UA = {
        "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1",
        "Mozilla/5.0 (Linux; Android 15; SM-S928N) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15 Version/18.1 Safari/605.1.15",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0 Safari/537.36"};
    static final String[] REVIEW = {
        "사이즈가 딱 맞고 핏이 예뻐서 자주 입게 됩니다.", "생각보다 두께감이 있어서 지금 날씨에 입기 좋아요.", "색감이 사진이랑 거의 같아서 만족합니다.",
        "배송이 빨랐고 포장도 꼼꼼했어요.", "원단이 부드럽고 마감이 깔끔합니다.", "평소 사이즈로 샀는데 살짝 넉넉한 편이에요.",
        "가격이 있는 편이지만 품질을 보면 납득이 됩니다.", "출근할 때 입기 좋아서 다른 색도 살까 고민 중이에요.", "세탁 후에도 모양이 크게 변하지 않았어요.",
        "기장이 생각보다 길어서 한 사이즈 작게 살 걸 그랬어요.", "무난하게 잘 어울려서 데일리로 입고 있습니다.", "소재가 조금 까슬해서 안에 받쳐 입어요.",
        "실물이 훨씬 예뻐요. 주변에서 어디서 샀냐고 물어봐요.", "어깨선이 자연스럽고 활동하기 편합니다.", "색이 화면보다 약간 어둡게 느껴졌어요.",
        "두 번째 구매인데 여전히 만족스럽습니다.", "봉제가 튼튼해 보이고 오래 입을 수 있을 것 같아요.", "생각했던 핏과 달라서 아쉽지만 품질은 좋아요.",
        "선물용으로 샀는데 받는 사람이 좋아했어요.", "가볍고 따뜻해서 손이 자주 갑니다."};
    static final String[] CARD_CO = "3K,46,71,31,51,41,61,11,91,36".split(",");
    static final String[] BANKS = "04,88,20,81,11,03,23,90,89,92".split(",");

    // ---------- 참조 자료 ----------
    record Variant(long id, long productId, String product, String color, String size, String code) {}
    record Price(long productId, int normal, Integer discount, LocalDateTime start, LocalDateTime end) {}
    static List<Variant> variants = new ArrayList<>();
    static Map<Long, List<Price>> prices = new HashMap<>();
    static Map<String, Long> ids = new HashMap<>();
    static long next(String table) { long v = ids.get(table); ids.put(table, v + 1); return v; }
    static LocalDateTime dt(String s) { return s.isEmpty() ? null : LocalDateTime.parse(s.substring(0, 19).replace(' ', 'T')); }

    static int[] priceAt(long productId, LocalDateTime d) { // [정상가, 판매가]
        List<Price> ps = prices.get(productId); Price hit = null;
        for (Price x : ps) if (!x.start.isAfter(d) && (x.end == null || x.end.isAfter(d))) hit = x;
        if (hit == null) hit = ps.get(0);
        int sale = hit.discount != null && hit.discount < hit.normal ? hit.discount : hit.normal;
        return new int[]{hit.normal, sale};
    }
    static int deliveryFee(LocalDateTime d) { return d.isBefore(LocalDateTime.of(2024, 1, 1, 0, 0)) ? 2800 : 3000; }
    static int returnFee(LocalDateTime d) { return d.isBefore(LocalDateTime.of(2024, 1, 1, 0, 0)) ? 2800 : 3000; }
    static long merchant(LocalDateTime d) {
        if (d.isBefore(LocalDateTime.of(2025, 1, 1, 0, 0))) return 7;
        if (d.isBefore(LocalDateTime.of(2026, 1, 1, 0, 0))) return 8;
        if (d.isBefore(LocalDateTime.of(2026, 11, 1, 0, 0))) return 9;
        if (d.isBefore(LocalDateTime.of(2026, 12, 14, 13, 39))) return 10;
        return 11;
    }
    static int depositLimit(LocalDateTime d) { return d.isBefore(LocalDateTime.of(2026, 11, 20, 0, 0)) ? 30 : 1440; }
    static final int[] GRADE_MIN = {0, 0, 300_000, 1_000_000, 3_000_000, 5_000_000};
    static final double[] GRADE_RATE = {0, 0, 0.5, 1.0, 2.0, 3.0};

    // ---------- 회원 상태 ----------
    static final class Member {
        long id; int n; String name, phone, postal, base, detail; LocalDateTime joined;
        List<LocalDateTime[]> confirms = new ArrayList<>(); List<Long> confirmAmt = new ArrayList<>();
        List<Object[]> earns = new ArrayList<>(); // {time, orderId, itemId, amount}
        List<LocalDateTime> logins = new ArrayList<>();
        int gradeAt(LocalDateTime t) {
            long sum = 0;
            for (int i = 0; i < confirms.size(); i++) if (confirms.get(i)[0].isBefore(t)) sum += confirmAmt.get(i);
            int g = 1; for (int k = 2; k <= 5; k++) if (sum >= GRADE_MIN[k]) g = k; return g;
        }
    }
    static final Map<Long, Integer> stockOut = new HashMap<>(), stockBack = new HashMap<>(), reserved = new HashMap<>();
    static int orderNo = 0;
    static final Set<String> orderNumbers = new HashSet<>();
    static String orderNumber(LocalDateTime d) {
        String abc = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
        while (true) {
            StringBuilder b = new StringBuilder(d.format(DateTimeFormatter.BASIC_ISO_DATE)).append('-');
            for (int i = 0; i < 6; i++) b.append(abc.charAt(R.nextInt(abc.length())));
            if (orderNumbers.add(b.toString())) return b.toString();
        }
    }
    static String ip() { return pick(new String[]{"211", "121", "175", "59", "112", "223"}) + "." + ri(0, 255) + "." + ri(0, 255) + "." + ri(1, 254); }

    public static void main(String[] a) throws Exception {
        Path dir = Path.of(a[0]);
        AES = key("CRYPTO_AES_KEY", "AES"); HMAC = key("CRYPTO_HMAC_KEY", "HmacSHA256");
        for (String l : Files.readAllLines(dir.resolve("ids.tsv"))) { String[] x = l.split("\t"); ids.put(x[0], Long.parseLong(x[1])); }
        for (String l : Files.readAllLines(dir.resolve("variants.tsv"))) { String[] x = l.split("\t"); variants.add(new Variant(Long.parseLong(x[0]), Long.parseLong(x[1]), x[2], x[3], x[4], x[5])); }
        for (String l : Files.readAllLines(dir.resolve("prices.tsv"))) {
            String[] x = l.split("\t", -1); long pid = Long.parseLong(x[0]);
            prices.computeIfAbsent(pid, k -> new ArrayList<>()).add(new Price(pid, Integer.parseInt(x[1]), x[2].isEmpty() ? null : Integer.parseInt(x[2]), dt(x[3]), dt(x[4])));
        }
        variants.removeIf(v -> !prices.containsKey(v.productId));
        String pw = Files.readString(dir.resolve("pwhash.txt")).trim();

        Tbl mem = t("member", "member", "member_id,member_name,mobile_phone_number,mobile_phone_hash,mobile_phone_verified_at,email,email_hash,birth_date,gender_code,member_status_code,member_grade_id,point_balance_amount,joined_at,last_login_at,created_at,updated_at");
        Tbl login = t("member_login", "member_login", "member_login_id,member_id,login_method_code,login_identifier,linked_at,created_at,updated_at");
        Tbl pwd = t("member_password", "member_password", "member_id,password_hash,password_changed_at,created_at,updated_at");
        Tbl addr = t("member_address", "member_address", "member_address_id,member_id,address_name,recipient_name,recipient_mobile_phone_number,postal_code,base_address,detail_address,is_default,created_at,updated_at");
        Tbl terms = t("member_terms_agreement", "member_terms_agreement", "member_terms_agreement_id,member_id,terms_id,is_agreed,agreement_changed_at,result_notified_at,created_at,updated_at");
        Tbl grade = t("member_grade_history", "member_grade_history", "member_id,grade_start_at,grade_end_at,member_grade_id,grade_change_reason_code,created_at,updated_at");
        t("orders", "orders", "order_id,order_number,order_request_key,ordered_at,order_channel_code,order_source_code,payment_expires_at,member_id,normal_total_amount,product_discount_total_amount,delivery_fee_amount,expected_payment_amount,created_at,updated_at");
        t("order_address", "order_address", "order_id,recipient_name,recipient_mobile_phone_number,postal_code,base_address,detail_address,delivery_message,created_at,updated_at");
        t("order_item", "order_item", "order_item_id,order_id,product_variant_id,product_name,color_name,size_name,product_variant_code,order_quantity,normal_unit_price,sale_unit_price,product_discount_amount,order_item_payment_amount,expected_product_point_amount,expected_member_point_amount,order_item_status_code,created_at,updated_at");
        t("oish", "order_item_status_history", "order_item_status_history_id,order_item_id,previous_status_code,changed_status_code,status_changed_at,change_actor_code,change_reason_code,created_at,updated_at");
        t("payment_collection", "payment_collection", "payment_collection_id,order_id,collection_reason_code,collection_amount,collection_status_code,collection_completed_at,created_at,updated_at");
        t("payment", "payment", "payment_id,payment_collection_id,payment_request_key,payment_provider_merchant_id,provider_payment_key,payment_method_code,payment_status_code,requested_payment_amount,approved_payment_amount,canceled_total_amount,is_partial_cancelable,payment_bank_code,payment_requested_at,payment_approved_at,payment_failed_at,payment_expired_at,payment_failure_code,payment_failure_content,payment_ip_address,created_at,updated_at");
        t("payment_card", "payment_card", "payment_id,card_company_code,card_type_code,card_paid_amount,masked_card_number,installment_month_count,is_interest_free,card_approval_number,created_at,updated_at");
        t("payment_easy", "payment_easy", "payment_id,easy_payment_paid_amount,created_at,updated_at");
        t("payment_va", "payment_virtual_account", "payment_id,virtual_account_bank_code,virtual_account_number,depositor_name,deposit_expires_at,deposited_at,created_at,updated_at");
        t("delivery", "delivery", "delivery_id,order_id,carrier_id,tracking_number,delivery_reason_code,return_request_id,recipient_name,recipient_mobile_phone_number,postal_code,base_address,detail_address,delivery_message,delivery_status_code,tracking_printed_at,carrier_handover_at,delivery_completed_at,delivery_completed_actor_code,created_at,updated_at");
        t("delivery_item", "delivery_item", "delivery_id,order_item_id,sent_product_variant_id,delivery_quantity,created_at,updated_at");
        t("return_request", "return_request", "return_request_id,order_id,return_request_type_code,return_reason_code,responsibility_code,request_actor_code,return_requested_at,return_request_status_code,return_arrived_at,return_completed_at,return_delivery_fee_amount,pickup_recipient_name,pickup_recipient_mobile_phone_number,pickup_postal_code,pickup_base_address,pickup_detail_address,created_at,updated_at");
        t("return_item", "return_item", "return_request_id,order_item_id,return_request_quantity,inspection_result_code,inspection_pass_quantity,inspected_at,inspection_worker_id,created_at,updated_at");
        t("rrsh", "return_request_status_history", "return_request_status_history_id,return_request_id,previous_status_code,changed_status_code,status_changed_at,change_actor_code,worker_id,created_at,updated_at");
        t("pickup", "delivery", "delivery_id,order_id,carrier_id,tracking_number,delivery_reason_code,return_request_id,recipient_name,recipient_mobile_phone_number,postal_code,base_address,detail_address,delivery_status_code,tracking_printed_at,carrier_handover_at,delivery_completed_at,delivery_completed_actor_code,worker_id,created_at,updated_at");
        t("pickup_item", "delivery_item", "delivery_id,order_item_id,sent_product_variant_id,delivery_quantity,created_at,updated_at");
        t("refund", "refund", "refund_id,order_id,return_request_id,refund_reason_code,refund_item_total_amount,delivery_fee_refund_amount,return_delivery_fee_deduction_amount,initial_delivery_fee_deduction_amount,refund_amount,refund_due_at,refund_status_code,refund_bank_code,refund_account_number,refund_account_holder_name,refund_requested_at,refund_completed_at,created_at,updated_at");
        t("refund_item", "refund_item", "refund_id,order_item_id,refund_quantity,refund_item_amount,created_at,updated_at");
        t("payment_cancel", "payment_cancel", "payment_cancel_id,payment_id,refund_id,cancel_request_key,provider_cancel_key,cancel_amount,remaining_amount,canceled_instant_discount_amount,canceled_easy_payment_discount_amount,cancel_status_code,cancel_reason_code,cancel_actor_code,cancel_requested_at,cancel_completed_at,cancel_attempt_count,created_at,updated_at");
        Tbl stock = t("stock", "stock_change_history", "stock_change_id,product_variant_id,stock_change_quantity,held_change_quantity,stock_change_reason_code,stock_changed_at,order_id,worker_id,created_at,updated_at");
        t("product_review", "product_review", "product_review_id,order_item_id,product_id,member_id,review_rating,review_content,review_written_at,created_at,updated_at");
        Tbl point = t("point_history", "point_history", "point_history_id,member_id,point_change_type_code,point_change_amount,point_balance_after_amount,point_changed_at,order_id,order_item_id,created_at,updated_at");
        Tbl lh = t("login_history", "login_history", "login_history_id,member_id,login_method_code,login_at,is_success,ip_address,user_agent,created_at,updated_at");

        List<Member> members = new ArrayList<>();
        for (int n = 1; n <= NEW_MEMBERS; n++) {
            Member m = new Member(); m.n = n; m.id = next("member");
            m.joined = START.plusSeconds((long) (Math.pow(R.nextDouble(), 0.85) * Duration.between(START, END.minusDays(1)).getSeconds()));
            m.name = name(); m.phone = String.format("01077%06d", n);
            String[] ad = pick(ADDR); m.postal = ad[0]; m.base = ad[1]; m.detail = ri(101, 120) + "동 " + ri(1, 25) + String.format("%02d", ri(1, 8)) + "호";
            m.logins.add(m.joined.plusMinutes(1));
            members.add(m);
            boolean buyer = p(0.50);
            if (buyer) {
                int count = p(0.70) ? 1 : Integer.parseInt(weighted("2:30,3:30,4:20,5:10,6:7,8:3"));
                List<LocalDateTime> times = new ArrayList<>();
                LocalDateTime first = m.joined.plusMinutes((long) (-Math.log(1 - R.nextDouble()) * 20 * 24 * 60));
                if (first.isAfter(END)) first = between(m.joined, END);
                times.add(first);
                for (int i = 1; i < count; i++) times.add(between(first, END));
                Collections.sort(times);
                for (LocalDateTime ot : times) order(m, ot);
            }
        }
        // 회원 줄(구매 결과를 다 계산한 뒤)
        for (Member m : members) {
            // 등급 이력
            List<Integer> idx = new ArrayList<>(); for (int i = 0; i < m.confirms.size(); i++) idx.add(i);
            idx.sort(Comparator.comparing(i -> m.confirms.get(i)[0]));
            long sum = 0; int g = 1; LocalDateTime segStart = m.joined;
            List<Object[]> segs = new ArrayList<>();
            for (int i : idx) {
                LocalDateTime ct = m.confirms.get(i)[0]; if (ct.isAfter(END)) continue;
                sum += m.confirmAmt.get(i);
                int ng = g; for (int k = 2; k <= 5; k++) if (sum >= GRADE_MIN[k]) ng = k;
                if (ng != g && ct.isAfter(segStart)) { segs.add(new Object[]{segStart, ct, g}); segStart = ct; g = ng; }
            }
            segs.add(new Object[]{segStart, null, g});
            for (int si = 0; si < segs.size(); si++) { Object[] s = segs.get(si); grade.add(m.id, s[0], s[1], s[2], si == 0 ? "JOIN" : "REGULAR", s[0], s[0]); }
            // 적립금
            m.earns.sort(Comparator.comparing(e -> (LocalDateTime) e[0]));
            long bal = 0;
            for (Object[] e : m.earns) {
                long amt = (Long) e[3]; bal += amt;
                point.add(next("point_history"), m.id, "EARN", amt, bal, e[0], e[1], e[2], e[0], e[0]);
            }
            // 로그인
            int extra = ri(0, 8);
            for (int i = 0; i < extra; i++) m.logins.add(between(m.joined, END));
            Collections.sort(m.logins);
            String ua = pick(UA); LocalDateTime last = null;
            for (LocalDateTime l : m.logins) {
                if (l.isAfter(END)) continue;
                if (p(0.03)) lh.add(next("login_history"), m.id, "ID", l.minusMinutes(1), false, ip(), ua, l.minusMinutes(1), l.minusMinutes(1));
                lh.add(next("login_history"), m.id, "ID", l, true, ip(), ua, l, l);
                last = l;
            }
            String email = String.format("gm%05d@example.com", m.n);
            LocalDate birth = LocalDate.of(ri(1970, 2006), ri(1, 12), ri(1, 28));
            String gender = weighted("F:60,M:35,N:5");
            mem.add(m.id, enc(m.name), enc(m.phone), hmac("tel:" + m.phone), m.joined, enc(email), hmac("mail:" + email), birth,
                    gender.equals("N") ? null : gender, "ACTIVE", g, bal, m.joined, last, m.joined, last == null ? m.joined : last);
            login.add(next("member_login"), m.id, "ID", String.format("gm%05d", m.n), m.joined, m.joined, m.joined);
            pwd.add(m.id, pw, m.joined, m.joined, m.joined);
            addr.add(next("member_address"), m.id, "기본 배송지", enc(m.name), enc(m.phone), m.postal, enc(m.base), enc(m.detail), true, m.joined, m.joined);
            boolean v2 = !m.joined.isBefore(LocalDateTime.of(2024, 1, 1, 0, 0));
            long[] req = v2 ? new long[]{1, 10, 3} : new long[]{4, 7, 6};
            for (long tid : req) terms.add(next("member_terms_agreement"), m.id, tid, true, m.joined, null, m.joined, m.joined);
            if (p(0.4)) terms.add(next("member_terms_agreement"), m.id, 8L, true, m.joined, m.joined.plusHours(1), m.joined, m.joined);
        }
        // 기간 초 입고(생성한 출고 수량만큼, 순변동 0)
        LocalDateTime inAt = LocalDateTime.of(2023, 12, 26, 9, 0);
        for (var e : new TreeMap<>(stockOut).entrySet())
            stock.add(next("stock_change_history"), e.getKey(), e.getValue(), 0, "IN", inAt, null, 3L, inAt, inAt);
        // 이력 표는 시간 순이 아니어도 됨. 입고는 맨 앞에 오도록 순서를 바꿔 씀
        Collections.rotate(stock.rows, stockOut.size());

        out = Files.newBufferedWriter(Path.of(a[1]));
        out.write("SET NAMES utf8mb4;\nSET autocommit=0;\nSET unique_checks=1;\n");
        for (String k : List.of("member", "member_login", "member_password", "member_address", "member_terms_agreement", "member_grade_history",
                "orders", "order_address", "order_item", "oish", "payment_collection", "payment", "payment_card", "payment_easy", "payment_va",
                "delivery", "delivery_item", "return_request", "return_item", "rrsh", "pickup", "pickup_item", "refund", "refund_item",
                "payment_cancel", "stock", "product_review", "point_history", "login_history")) T.get(k).flush();
        for (var e : stockBack.entrySet()) out.write("UPDATE product_variant SET stock_quantity=stock_quantity+" + e.getValue() + " WHERE product_variant_id=" + e.getKey() + ";\n");
        for (var e : reserved.entrySet()) out.write("UPDATE product_variant SET reserved_quantity=reserved_quantity+" + e.getValue() + " WHERE product_variant_id=" + e.getKey() + ";\n");
        out.write("COMMIT;\n");
        out.close();
        System.err.println("orders=" + orderNo);
    }

    static final class Item { long id; Variant v; int qty, normal, sale; long earnBase, earnGrade; String status; }

    static void order(Member m, LocalDateTime ot) {
        if (ot.isAfter(END.minusMinutes(30))) return;
        orderNo++;
        long oid = next("orders");
        int gradeNow = m.gradeAt(ot);
        int nItems = Integer.parseInt(weighted("1:45,2:35,3:20"));
        List<Item> items = new ArrayList<>(); Set<Long> used = new HashSet<>();
        while (items.size() < nItems) {
            Variant v = variants.get(R.nextInt(variants.size()));
            if (!used.add(v.id)) continue;
            Item it = new Item(); it.v = v; it.qty = p(0.9) ? 1 : 2; int[] pr = priceAt(v.productId, ot); it.normal = pr[0]; it.sale = pr[1];
            it.id = next("order_item"); items.add(it);
        }
        long normalTotal = 0, discTotal = 0, saleTotal = 0;
        for (Item it : items) { normalTotal += (long) it.normal * it.qty; discTotal += (long) (it.normal - it.sale) * it.qty; saleTotal += (long) it.sale * it.qty; }
        int fee = saleTotal >= 50_000 ? 0 : deliveryFee(ot);
        long expected = normalTotal - discTotal + fee;
        String method = weighted("CARD:55,KAKAOPAY:15,NAVERPAY:12,TOSSPAY:8,VIRTUAL_ACCOUNT:7,TRANSFER:3");
        boolean va = method.equals("VIRTUAL_ACCOUNT");
        LocalDateTime payDue = ot.plusMinutes(va ? depositLimit(ot) : 30);
        String recipient = p(0.85) ? m.name : name();
        String msg = p(0.5) ? pick(MSG) : null;
        t("orders", "", "").add(oid, orderNumber(ot), "gen-" + oid, ot, weighted("MOBILE:65,PC:30,APP:5"), weighted("CART:60,DIRECT:40"), payDue, m.id, normalTotal, discTotal, fee, expected, ot, ot);
        t("order_address", "", "").add(oid, enc(recipient), enc(m.phone), m.postal, enc(m.base), enc(m.detail), msg == null ? null : enc(msg), ot, ot);
        { LocalDateTime lt = ot.minusMinutes(ri(2, 15)); m.logins.add(lt.isBefore(m.joined.plusMinutes(1)) ? m.joined.plusMinutes(1) : lt); }
        double rate = 1.0, gradeRate = GRADE_RATE[gradeNow];
        for (Item it : items) { long pay = (long) it.sale * it.qty; it.earnBase = (long) Math.floor(pay * rate / 100); it.earnGrade = (long) Math.floor(pay * gradeRate / 100); }

        // 결과 정하기
        boolean unpaid = p(0.03) && ot.isBefore(END.minusDays(1));
        LocalDateTime paidAt = va ? mins(ot, 3, Math.min(25, depositLimit(ot) - 2)) : mins(ot, 1, 4);
        LocalDateTime cancelAt = paidAt.plusMinutes(ri(30, 600));
        boolean canceled = !unpaid && p(0.04) && cancelAt.isBefore(END);
        LocalDateTime printed = paidAt.plusMinutes(ri(12 * 60, 36 * 60)), handover = printed.plusMinutes(ri(120, 360)), delivered = handover.plusMinutes(ri(18 * 60, 50 * 60));
        LocalDateTime confirm = delivered.plusDays(7);
        String phase; // PREPARING, SHIPPING, DELIVERED, CONFIRMED
        if (unpaid || canceled) phase = "X";
        else if (printed.isAfter(END)) phase = "PREPARING";
        else if (delivered.isAfter(END)) phase = "SHIPPING";
        else if (confirm.isAfter(END)) phase = "DELIVERED";
        else phase = "CONFIRMED";
        LocalDateTime retReq = delivered.plusMinutes(ri(24 * 60, 6 * 24 * 60));
        Item returned = null;
        if ((phase.equals("DELIVERED") || phase.equals("CONFIRMED")) && retReq.plusDays(6).isBefore(END) && p(0.22)) returned = items.get(R.nextInt(items.size()));

        // 결제수납 · 결제
        long pcid = next("payment_collection"), pid = next("payment");
        String ipAddr = ip();
        Tbl oish = t("oish", "", "");
        for (Item it : items) oish.add(next("order_item_status_history"), it.id, null, "PENDING", ot, "CUSTOMER", null, ot, ot);
        if (unpaid) {
            LocalDateTime exp = payDue;
            t("payment_collection", "", "").add(pcid, oid, "ORDER", expected, "EXPIRED", null, ot, exp);
            boolean failed = !va && p(0.5);
            if (failed) {
                LocalDateTime fa = mins(ot, 1, 3);
                t("payment", "", "").add(pid, pcid, "gpay-" + pid, merchant(ot), null, method, "FAILED", expected, null, 0, null, method.equals("TRANSFER") ? pick(BANKS) : null, ot, null, fa, null, "REJECT_CARD_COMPANY", "카드사에서 승인을 거절했습니다", ipAddr, ot, fa);
            } else {
                t("payment", "", "").add(pid, pcid, "gpay-" + pid, merchant(ot), va ? "gtpk_" + pid : null, method, "EXPIRED", expected, null, 0, null, method.equals("TRANSFER") ? pick(BANKS) : null, ot, null, null, exp, null, null, ipAddr, ot, exp);
                if (va) t("payment_va", "", "").add(pid, pick(BANKS), enc("9" + String.format("%013d", pid)), null, exp, null, ot, ot);
            }
            for (Item it : items) { it.status = "CANCELED"; oish.add(next("order_item_status_history"), it.id, "PENDING", "CANCELED", exp, "SYSTEM", "PAYMENT_EXPIRED", exp, exp); }
            writeItems(oid, items, ot, exp);
            return;
        }
        t("payment_collection", "", "").add(pcid, oid, "ORDER", expected, "PAID", paidAt, ot, paidAt);
        for (Item it : items) oish.add(next("order_item_status_history"), it.id, "PENDING", "PREPARING", paidAt, "SYSTEM", null, paidAt, paidAt);
        long canceledTotal = 0; LocalDateTime payUpdated = paidAt;
        List<Object[]> cancels = new ArrayList<>(); // {refundId, amount, at, reason, actor}
        String refundBank = va ? pick(BANKS) : null;

        if (canceled) {
            long rid = next("refund");
            long itemTotal = 0;
            for (Item it : items) { long pay = (long) it.sale * it.qty; itemTotal += pay; t("refund_item", "", "").add(rid, it.id, it.qty, pay, cancelAt, cancelAt); }
            long amt = itemTotal + fee;
            LocalDateTime done = cancelAt.plusMinutes(1);
            t("refund", "", "").add(rid, oid, null, "CUSTOMER", itemTotal, fee, 0, 0, amt, cancelAt.plusDays(3), "DONE",
                    refundBank, va ? enc("1002" + String.format("%09d", m.n)) : null, va ? enc(m.name) : null, cancelAt, done, cancelAt, done);
            cancels.add(new Object[]{rid, amt, cancelAt, "CUSTOMER", "CUSTOMER"});
            for (Item it : items) { it.status = "CANCELED"; oish.add(next("order_item_status_history"), it.id, "PREPARING", "CANCELED", cancelAt, "CUSTOMER", "CHANGE_OF_MIND", cancelAt, cancelAt); }
        } else if (phase.equals("PREPARING")) {
            for (Item it : items) { it.status = "PREPARING"; reserved.merge(it.v.id, it.qty, Integer::sum); }
        } else {
            // 첫 배송
            long did = next("delivery"); long carrier = Long.parseLong(weighted("1:50,2:30,3:20"));
            boolean done = !phase.equals("SHIPPING");
            t("delivery", "", "").add(did, oid, carrier, "6" + String.format("%011d", did), "FIRST", null, enc(recipient), enc(m.phone), m.postal, enc(m.base), enc(m.detail), msg == null ? null : enc(msg),
                    done ? "DELIVERED" : "IN_TRANSIT", printed, handover, done ? delivered : null, done ? "SYSTEM" : null, printed, done ? delivered : handover);
            for (Item it : items) {
                t("delivery_item", "", "").add(did, it.id, it.v.id, it.qty, printed, printed);
                t("stock", "", "").add(next("stock_change_history"), it.v.id, -it.qty, 0, "OUT", printed, oid, null, printed, printed);
                stockOut.merge(it.v.id, it.qty, Integer::sum);
                oish.add(next("order_item_status_history"), it.id, "PREPARING", "SHIPPING", handover, "SYSTEM", null, handover, handover);
                it.status = "SHIPPING";
                if (done) { oish.add(next("order_item_status_history"), it.id, "SHIPPING", "DELIVERED", delivered, "SYSTEM", null, delivered, delivered); it.status = "DELIVERED"; }
            }
            if (returned != null) {
                Item it = returned;
                long rr = next("return_request");
                String reason = weighted("SIZE_COLOR:40,CHANGE_OF_MIND:35,DEFECT:12,NOT_AS_DESCRIBED:8,DAMAGED:5");
                boolean customer = reason.equals("SIZE_COLOR") || reason.equals("CHANGE_OF_MIND");
                int rfee = customer ? returnFee(retReq) : 0;
                LocalDateTime pickPrinted = retReq.plusHours(ri(6, 20)), pickHand = pickPrinted.plusHours(ri(3, 8)), arrived = pickHand.plusHours(ri(20, 48)),
                        inspected = arrived.plusHours(ri(2, 8)), completed = inspected.plusHours(ri(1, 6));
                long worker = Long.parseLong(weighted("5:50,6:50"));
                t("return_request", "", "").add(rr, oid, "RETURN", reason, customer ? "CUSTOMER" : "SELLER", "CUSTOMER", retReq, "COMPLETED", arrived, completed, rfee,
                        enc(recipient), enc(m.phone), m.postal, enc(m.base), enc(m.detail), retReq, completed);
                t("return_item", "", "").add(rr, it.id, it.qty, "PASS", it.qty, inspected, worker, retReq, inspected);
                Tbl rh = t("rrsh", "", "");
                rh.add(next("return_request_status_history"), rr, null, "REQUESTED", retReq, "CUSTOMER", null, retReq, retReq);
                rh.add(next("return_request_status_history"), rr, "REQUESTED", "PICKING_UP", pickPrinted, "ADMIN", worker, pickPrinted, pickPrinted);
                rh.add(next("return_request_status_history"), rr, "PICKING_UP", "ARRIVED", arrived, "SYSTEM", null, arrived, arrived);
                rh.add(next("return_request_status_history"), rr, "ARRIVED", "INSPECTED", inspected, "ADMIN", worker, inspected, inspected);
                rh.add(next("return_request_status_history"), rr, "INSPECTED", "COMPLETED", completed, "SYSTEM", null, completed, completed);
                long pd = next("delivery");
                t("pickup", "", "").add(pd, oid, carrier, "6" + String.format("%011d", pd), "PICKUP", rr, enc(recipient), enc(m.phone), m.postal, enc(m.base), enc(m.detail),
                        "DELIVERED", pickPrinted, pickHand, arrived, "SYSTEM", worker, pickPrinted, arrived);
                t("pickup_item", "", "").add(pd, it.id, it.v.id, it.qty, pickPrinted, pickPrinted);
                t("stock", "", "").add(next("stock_change_history"), it.v.id, it.qty, it.qty, "RTN", arrived, oid, worker, arrived, arrived);
                t("stock", "", "").add(next("stock_change_history"), it.v.id, 0, -it.qty, "RTN_OK", inspected, oid, worker, inspected, inspected);
                stockBack.merge(it.v.id, it.qty, Integer::sum);
                long pay = (long) it.sale * it.qty;
                long initDed = (customer && fee == 0 && saleTotal - pay < 50_000) ? deliveryFee(ot) : 0;
                long amt = Math.max(0, pay - rfee - initDed);
                if (pay - rfee - initDed < 0) initDed = Math.max(0, pay - rfee);
                long rid = next("refund");
                t("refund_item", "", "").add(rid, it.id, it.qty, pay, inspected, inspected);
                t("refund", "", "").add(rid, oid, rr, "RETURN", pay, 0, rfee, initDed, pay - rfee - initDed, arrived.plusDays(3), "DONE",
                        refundBank, va ? enc("1002" + String.format("%09d", m.n)) : null, va ? enc(m.name) : null, inspected, completed, inspected, completed);
                if (amt > 0) cancels.add(new Object[]{rid, amt, completed.minusMinutes(1), "RETURN", "SYSTEM"});
                oish.add(next("order_item_status_history"), it.id, "DELIVERED", "RETURNED", completed, "SYSTEM", null, completed, completed);
                it.status = "RETURNED";
            }
            if (phase.equals("CONFIRMED")) {
                long conf = 0;
                for (Item it : items) {
                    if (!it.status.equals("DELIVERED")) continue;
                    oish.add(next("order_item_status_history"), it.id, "DELIVERED", "CONFIRMED", confirm, "SYSTEM", null, confirm, confirm);
                    it.status = "CONFIRMED"; conf += (long) it.sale * it.qty;
                    long earn = it.earnBase + it.earnGrade;
                    if (earn > 0) m.earns.add(new Object[]{confirm, oid, it.id, earn});
                }
                if (conf > 0) { m.confirms.add(new LocalDateTime[]{confirm}); m.confirmAmt.add(conf); }
                // 후기
                List<Item> ok = items.stream().filter(i -> i.status.equals("CONFIRMED")).toList();
                if (!ok.isEmpty() && p(0.127)) {
                    Item it = ok.get(R.nextInt(ok.size()));
                    long room = Math.min(5L * 24 * 60, Duration.between(confirm, END).toMinutes());
                    LocalDateTime w = confirm.plusMinutes(room <= 0 ? 0 : (long) (R.nextDouble() * room));
                    int rating = Integer.parseInt(weighted("5:55,4:28,3:10,2:4,1:3"));
                    t("product_review", "", "").add(next("product_review"), it.id, it.v.productId, m.id, rating, pick(REVIEW), w, w, w);
                }
            }
        }
        // 결제 줄
        long approved = expected;
        for (Object[] c : cancels) canceledTotal += (Long) c[1];
        String status = canceledTotal == 0 ? "PAID" : canceledTotal >= approved ? "CANCELED" : "PARTIAL_CANCELED";
        for (Object[] c : cancels) if (((LocalDateTime) c[2]).isAfter(payUpdated)) payUpdated = ((LocalDateTime) c[2]).plusMinutes(1);
        t("payment", "", "").add(pid, pcid, "gpay-" + pid, merchant(ot), "gtpk_" + pid, method, status, expected, approved, canceledTotal, true,
                method.equals("TRANSFER") ? pick(BANKS) : null, ot, paidAt, null, null, null, null, ipAddr, ot, payUpdated);
        switch (method) {
            case "CARD" -> {
                boolean credit = p(0.7); int inst = credit && approved >= 50_000 && p(0.2) ? ri(2, 6) : 0;
                t("payment_card", "", "").add(pid, pick(CARD_CO), credit ? "CREDIT" : "DEBIT", approved, ri(4000, 5999) + "-****-****-" + ri(1000, 9999), inst, inst > 0 && p(0.6), String.format("%08d", ri(0, 99_999_999)), paidAt, paidAt);
            }
            case "VIRTUAL_ACCOUNT" -> t("payment_va", "", "").add(pid, pick(BANKS), enc("9" + String.format("%013d", pid)), enc(m.name), payDue, paidAt, ot, paidAt);
            case "TRANSFER" -> {}
            default -> t("payment_easy", "", "").add(pid, approved, paidAt, paidAt);
        }
        long remaining = approved;
        for (Object[] c : cancels) {
            long amt = (Long) c[1]; remaining -= amt; long cid = next("payment_cancel"); LocalDateTime at = (LocalDateTime) c[2];
            t("payment_cancel", "", "").add(cid, pid, c[0], "gcnl-" + cid, "gtck_" + cid, amt, remaining, 0, 0, "DONE", c[3], c[4], at, at.plusMinutes(1), 1, at, at.plusMinutes(1));
        }
        writeItems(oid, items, ot, payUpdated);
    }

    static void writeItems(long oid, List<Item> items, LocalDateTime ot, LocalDateTime upd) {
        for (Item it : items) {
            long pay = (long) it.sale * it.qty;
            t("order_item", "", "").add(it.id, oid, it.v.id, it.v.product, it.v.color, it.v.size, it.v.code, it.qty, it.normal, it.sale, (long) (it.normal - it.sale) * it.qty, pay,
                    it.earnBase, it.earnGrade, it.status, ot, upd.isBefore(ot) ? ot : upd);
        }
    }
}
