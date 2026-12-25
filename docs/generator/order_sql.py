"""주문 테이블 11개(guest_order는 D227로 11번)의 MySQL 8.4 SQL을 테이블당 파일 하나로 만든다(D133).
실행: python3 docs/generator/order_sql.py   → sql/테이블/주문/NN_테이블.sql (내용이 같은 파일은 그대로, 사람이 고친 파일은 덮어쓰지 않고 멈춤)
파일 안의 '-- 내용확인' 값이 본문과 다르면 사람이 고친 것으로 본다."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import order_tables as O
from table_sql import write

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
 "orders": [("17", "amounts", ge0("normal_total_amount", "product_discount_total_amount", "coupon_discount_total_amount", "delivery_fee_amount", "used_point_amount", "expected_payment_amount", "extra_delivery_fee_amount")),
  ("18", "expected_payment", "expected_payment_amount = normal_total_amount - product_discount_total_amount - coupon_discount_total_amount - used_point_amount + delivery_fee_amount + extra_delivery_fee_amount"),
  ("19", "payment_expires", "payment_expires_at IS NULL OR payment_expires_at > ordered_at"), ("27", "number_text", text("order_number", "order_request_key")),
  ("48", "payment_deadline", "(expected_payment_amount > 0) = (payment_expires_at IS NOT NULL)"), ("49", "removed_at", "personal_data_removed_at IS NULL OR personal_data_removed_at > ordered_at"),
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
 "guest_order": [("223", "failure_count", "guest_lookup_failure_count >= 0"), ("224", "text", text(*PERSON, "guest_password_hash"))],
 "order_policy": [("25", "days", "auto_confirm_day_count >= 1 AND guest_cart_keep_day_count >= 1 AND unpaid_order_keep_day_count >= 1"), ("81", "start", "policy_start_at > created_at")],
}
UK_NO = {"uk_cart_member": "2", "uk_cart_guest": "2", "uk_cart_item_variant": "4", "uk_orders_number": "12", "uk_orders_request": "13", "uk_order_item_variant": "56", "uk_order_policy_start": "25"}
FK_NO = {("cart_item", "cart_id"): "11", ("cart_item", "product_variant_id"): "46", ("orders", "member_id"): "60", ("order_item", "product_variant_id"): "60", ("order_terms_agreement", "terms_id"): "72"}
CASCADE = {("cart_item", "cart_id")}
def main():
    """주문 테이블마다 SQL 파일을 쓰고 쓴 파일 수를 출력한다."""
    print(write("주문", O.T, CHECKS, CASCADE), "files")


if __name__ == "__main__":
    main()
