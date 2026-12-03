"""주문 테이블 10개의 MySQL 8.4 SQL을 테이블당 파일 하나로 만든다(D133).
실행: python3 docs/generator/order_sql.py   → sql/테이블/주문/NN_테이블.sql (내용이 같은 파일은 그대로, 사람이 고친 파일은 덮어쓰지 않고 멈춤)
파일 안의 '-- 내용확인' 값이 본문과 다르면 사람이 고친 것으로 본다."""
import hashlib, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import order_tables as O
from table_builder import DOM
from table_summary import SUMMARY, split

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "sql", "테이블", "주문")
text = lambda *cs: " AND ".join(f"({c} IS NULL OR {c} REGEXP '[^[:space:]]')" for c in cs)
ge0 = lambda *cs: " AND ".join(f"{c} >= 0" for c in cs)
null = lambda *cs: " AND ".join(f"{c} IS NULL" for c in cs)
notnull = lambda *cs: " AND ".join(f"{c} IS NOT NULL" for c in cs)
PERSON = ("orderer_name", "orderer_mobile_phone_number", "orderer_mobile_phone_hash", "orderer_email")
RECV = ("recipient_name", "recipient_mobile_phone_number", "recipient_phone_number", "base_address", "detail_address")
# (조건 번호, 이름, 식). 이름은 DB 전체에서 하나여야 하므로 테이블 이름을 앞에 붙인다
CHECKS = {
 "cart": [("1", "owner", "(member_id IS NULL) <> (guest_token_hash IS NULL)"), ("3", "guest_expires", "(member_id IS NULL) = (expires_at IS NOT NULL)"),
          ("44", "token_text", text("guest_token_hash")), ("45", "expires", "expires_at IS NULL OR expires_at > created_at")],
 "cart_item": [("5", "quantity", "cart_quantity >= 1")],
 "orders": [("14", "member_password", "member_id IS NULL OR guest_password_hash IS NULL"),
  ("15", "guest_password", "member_id IS NOT NULL OR personal_data_removed_at IS NOT NULL OR guest_password_hash IS NOT NULL"),
  ("16", "orderer", f"(personal_data_removed_at IS NULL AND {notnull(*PERSON)}) OR (personal_data_removed_at IS NOT NULL AND {null(*PERSON, 'guest_password_hash')})"),
  ("17", "amounts", ge0("normal_total_amount", "product_discount_total_amount", "coupon_discount_total_amount", "delivery_fee_amount", "used_point_amount", "expected_payment_amount", "guest_lookup_failure_count", "extra_delivery_fee_amount")),
  ("18", "expected_payment", "expected_payment_amount = normal_total_amount - product_discount_total_amount - coupon_discount_total_amount - used_point_amount + delivery_fee_amount + extra_delivery_fee_amount"),
  ("19", "payment_expires", "payment_expires_at IS NULL OR payment_expires_at > ordered_at"), ("27", "number_text", text("order_number", "order_request_key")),
  ("48", "payment_deadline", "(expected_payment_amount > 0) = (payment_expires_at IS NOT NULL)"), ("49", "removed_at", "personal_data_removed_at IS NULL OR personal_data_removed_at > ordered_at"),
  ("50", "orderer_text", text("guest_password_hash", *PERSON)), ("51", "guest_lookup", "member_id IS NULL OR (guest_lookup_failure_count = 0 AND guest_lookup_locked_until_at IS NULL)"),
  ("219", "linked_member", "member_linked_at IS NULL OR member_id IS NOT NULL"), ("220", "linked_at", "member_linked_at IS NULL OR member_linked_at > ordered_at"),
  ("221", "linked_before_removed", "member_linked_at IS NULL OR personal_data_removed_at IS NULL OR member_linked_at < personal_data_removed_at"),
  ("52", "point_limit", "used_point_amount <= normal_total_amount - product_discount_total_amount - coupon_discount_total_amount AND (member_id IS NOT NULL OR (used_point_amount = 0 AND coupon_discount_total_amount = 0))")],
 "order_item": [("20", "amounts", "order_quantity >= 1 AND " + ge0("normal_unit_price", "sale_unit_price", "product_discount_amount", "coupon_discount_amount", "point_discount_amount", "order_item_payment_amount", "expected_product_point_amount", "expected_member_point_amount", "expected_coupon_point_amount")),
  ("21", "sale_price", "sale_unit_price <= normal_unit_price"), ("22", "product_discount", "product_discount_amount = (normal_unit_price - sale_unit_price) * order_quantity"),
  ("23", "payment", "order_item_payment_amount = sale_unit_price * order_quantity - coupon_discount_amount - point_discount_amount"), ("27", "text", text("product_name", "color_name", "size_name", "product_variant_code"))],
 "order_item_status_history": [("24", "status", "previous_status_code IS NULL OR previous_status_code <> changed_status_code"), ("27", "reason_text", text("change_reason_content")),
  ("61", "worker", "(change_actor_code = 'ADMIN') = (worker_id IS NOT NULL)"), ("62", "cancel_reason", "changed_status_code <> 'CANCELED' OR change_reason_code IS NOT NULL"),
  ("63", "etc_reason", "change_reason_code IS NULL OR change_reason_code <> 'ETC' OR change_reason_content IS NOT NULL")],
 "order_address": [("26", "postal_code", "postal_code REGEXP '^[0-9]{5}$'"), ("66", "text", text(*RECV, "delivery_message"))],
 "order_terms_agreement": [("84", "revoked_at", "revoked_at IS NULL OR revoked_at > agreed_at")],
 "order_memo": [("27", "content_text", text("memo_content"))],
 "order_archive": [("26", "postal_code", "postal_code REGEXP '^[0-9]{5}$'"), ("77", "retention", "retention_until_date > DATE(archived_at)"),
  ("78", "text", text(*PERSON, *RECV))],
 "order_policy": [("25", "days", "auto_confirm_day_count >= 1 AND guest_cart_keep_day_count >= 1 AND unpaid_order_keep_day_count >= 1"), ("81", "start", "policy_start_at > created_at")],
}
UK_NO = {"uk_cart_member": "2", "uk_cart_guest": "2", "uk_cart_item_variant": "4", "uk_orders_number": "12", "uk_orders_request": "13", "uk_order_item_variant": "56", "uk_order_policy_start": "25"}
FK_NO = {("cart_item", "cart_id"): "11", ("cart_item", "product_variant_id"): "46", ("orders", "member_id"): "60", ("order_item", "product_variant_id"): "60", ("order_terms_agreement", "terms_id"): "72"}
CASCADE = {("cart_item", "cart_id")}
q = lambda x: "'" + x.replace("\\", "\\\\").replace("'", "''").replace("\n", " ") + "'"


def sql(t):
    n, cols = t["name"], t["cols"]
    kind, sub, detail = split(t)
    L = []
    for lg, ph, k, nn, dm, df, ref, ds in cols:
        x = f"  {ph} {DOM[dm].upper()} " + ("NOT NULL" if nn else "NULL")
        if "AUTO" in df: x += " AUTO_INCREMENT"
        elif df: x += " DEFAULT " + df.replace("now(6)", "CURRENT_TIMESTAMP(6)").replace("now()", "CURRENT_TIMESTAMP")
        L.append(x + f" COMMENT {q(lg + ': ' + ds)}")
    L.append("  PRIMARY KEY (" + ", ".join(c[1] for c in cols if "PK" in c[2]) + ")")
    for nm, cl, _ in t["idx"]:
        if nm == "uk_order_item_variant": cl = "order_id, (CASE WHEN origin_order_item_id IS NULL THEN product_variant_id END)"
        L.append(f"  {'UNIQUE KEY' if nm.startswith('uk') else 'KEY'} {nm} ({cl})")
    for c in cols:
        if "FK" in c[2]:
            a, b = c[6].split(".")
            L.append(f"  CONSTRAINT fk_{n}_{c[1]} FOREIGN KEY ({c[1]}) REFERENCES {a} ({b}) ON DELETE {'CASCADE' if (n, c[1]) in CASCADE else 'RESTRICT'} ON UPDATE RESTRICT")
    for no, nm, ex in CHECKS.get(n, []):
        L.append(f"  CONSTRAINT ck_{n}_{nm} CHECK ({ex}) /* 조건 {no} */")
    for c in L:  # 이름 길이 제한
        for w in c.split():
            assert not w.startswith(("ck_", "fk_", "uk_", "idx_")) or len(w) <= 64, w
    refs = sorted({c[6].split(".")[0] for c in cols if "FK" in c[2]} - {n})
    app = [f"--   [{g}] {tg}: {r}" for g, tg, r in t["checks"] if g in ("규칙", "삭제")]
    head = [f"-- {n} {t['kor']} ({kind} · {sub})", *("--   " + d for d in detail.split("\n")), "--", "-- MySQL 8.4 / 먼저 있어야 하는 테이블: " + (", ".join(refs) or "없음")]
    if app: head += ["--", "-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):", *app]
    return "\n".join(head) + f"\n\nCREATE TABLE {n} (\n" + ",\n".join(L) + f"\n) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT={q(t['kor'] + ': ' + SUMMARY[n])};\n"


def main():
    sha = lambda b: hashlib.sha256(b.encode()).hexdigest()[:16]
    new = {}
    for i, t in enumerate(O.T, 1):
        p = os.path.join(OUT, f"{i:02d}_{t['name']}.sql")
        if os.path.exists(p):
            first, body = open(p).read().split("\n", 1)
            if first != f"-- 내용확인 {sha(body)}" and "--force" not in sys.argv: sys.exit(f"사람이 고친 파일이라 멈췄습니다: {p} (확인 뒤 --force)")
        b = sql(t); new[p] = f"-- 내용확인 {sha(b)}\n{b}"
    os.makedirs(OUT, exist_ok=True)
    for p, b in new.items(): open(p, "w").write(b)
    print(len(new), "files")


if __name__ == "__main__":
    main()
