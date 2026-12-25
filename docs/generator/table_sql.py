"""공통·고객·상품·결제·배송·관리자 테이블의 MySQL 8.4 SQL을 테이블당 파일 하나로 만든다(안내 7번, D116, D268).
주문 영역은 order_sql.py(같은 sql()·write()를 씀).
실행: python3 docs/generator/table_sql.py   → sql/테이블/<영역>/NN_테이블.sql
- CHECK 식은 아래 CHECKS. 설계 표의 CHECK 글(조건 번호)을 그대로 식으로 옮긴 것.
- 다른 표를 봐야 하는 CHECK(MySQL CHECK는 다른 표·하위 질의를 못 씀)는 APP_ONLY에 적고 파일 머리에 '앱에서 검사'로 남긴다.
- MySQL은 CHECK 식이 NULL이면 통과로 본다(FALSE일 때만 거부). 그래서 빈칸이 될 수 있는 칸은 IS NULL·COALESCE로 막는다.
- 파일 안의 '-- 내용확인' 값이 본문과 다르면 사람이 고친 것으로 보고 멈춘다(--force로 덮어씀)."""
import hashlib, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from table_builder import DOM
from table_summary import SUMMARY, split

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "sql", "테이블")
text = lambda *cs: " AND ".join(f"({c} IS NULL OR {c} REGEXP '[^[:space:]]')" for c in cs)
ge0 = lambda *cs: " AND ".join(f"{c} >= 0" for c in cs)
null = lambda *cs: " AND ".join(f"{c} IS NULL" for c in cs)
notnull = lambda *cs: " AND ".join(f"{c} IS NOT NULL" for c in cs)
after = lambda a, b, op=">=": f"({a} IS NULL OR {a} {op} {b})"   # a가 빈칸이거나 b 이후
both = lambda a, b: f"({a} IS NULL) = ({b} IS NULL)"               # 함께 있거나 함께 빈칸
only = lambda cond, col: f"({cond}) = ({col} IS NOT NULL)"          # 조건일 때만 값이 있음
POST = lambda c: f"({c} IS NULL OR {c} REGEXP '^[0-9]{{5}}$')"
q = lambda x: "'" + x.replace("\\", "\\\\").replace("'", "''").replace("\n", " ") + "'"

PAID3 = "payment_status_code IN ('PAID','PARTIAL_CANCELED','CANCELED')"
RECV = ("recipient_name", "recipient_mobile_phone_number", "recipient_phone_number", "base_address", "detail_address")

# 표 이름: [(조건 번호나 칸 이름, 제약 이름, 식)]. 제약 이름 앞에 ck_표이름_ 이 붙는다
CHECKS = {
 # 공통
 "holiday": [("201", "name_text", text("holiday_name"))],
 # 관리자
 "admin": [
  ("248", "text", "REGEXP_LIKE(admin_login_identifier, '^[a-z0-9]{4,16}$', 'c') AND " + text("admin_login_identifier", "admin_name")),
  ("249", "failure_count", "login_failure_count >= 0"),
  ("250", "two_factor", both("two_factor_secret", "two_factor_created_at") + " AND (two_factor_last_used_step IS NULL OR (two_factor_secret IS NOT NULL AND two_factor_last_used_step >= 0))"),
  ("266", "suspended_at", "(admin_status_code = 'SUSPENDED') = (admin_suspended_at IS NOT NULL)"),
  ("251", "removed", "personal_data_removed_at IS NULL OR (admin_status_code = 'SUSPENDED' AND admin_name = '퇴사자' AND " + null("two_factor_secret", "two_factor_created_at", "two_factor_last_used_step") + ")")],
 "admin_role": [("254", "code", "REGEXP_LIKE(admin_role_code, '^[A-Z_]+$', 'c')"), ("254", "name_text", text("admin_role_name"))],
 "admin_permission": [("256", "task", "admin_task_code IN ('VIEW','EDIT','DELETE','DOWNLOAD')")],
 "admin_permission_change_history": [
  ("258", "type_fields",
   "(permission_change_type_code NOT IN ('ACCOUNT_CREATE','ROLE_ADD','ROLE_REMOVE') OR (" + notnull("target_admin_id", "target_admin_role_id") + " AND admin_permission_id IS NULL))"
   " AND (permission_change_type_code NOT IN ('SUSPEND','REACTIVATE') OR (target_admin_id IS NOT NULL AND " + null("target_admin_role_id", "admin_permission_id") + "))"
   " AND (permission_change_type_code NOT IN ('PERMISSION_ADD','PERMISSION_REMOVE') OR (" + notnull("target_admin_role_id", "admin_permission_id") + " AND target_admin_id IS NULL))"),
  ("258", "reason_text", text("permission_change_reason"))],
 "admin_access_log": [
  ("260", "fail_only", "admin_id IS NOT NULL OR admin_task_code = 'LOGIN_FAIL'"),
  ("269", "denied", "NOT is_access_denied OR (admin_task_code IN ('VIEW','EDIT','DELETE','DOWNLOAD') AND admin_menu_code IS NOT NULL)"),
  ("261", "subject", both("data_subject_type_code", "data_subject_id") + " AND (target_quantity IS NULL OR target_quantity >= 0)"),
  ("262", "view_reason", "(COALESCE(data_subject_type_code, '') <> 'ARCHIVE' OR view_reason IS NOT NULL) AND " + text("view_reason")),
  ("248", "text", text("entered_login_identifier", "lookup_condition_content"))],
 # 고객
 "member": [
  ("member_status_code·withdrawn_at", "withdrawn", "(member_status_code = 'WITHDRAWN') = (withdrawn_at IS NOT NULL) AND (member_status_code = 'WITHDRAWN' OR withdrawn_phone_hash IS NULL)"),
  ("탈퇴 익명화", "anonymized", "personal_data_removed_at IS NULL OR (" + null("member_name", "mobile_phone_number", "mobile_phone_hash", "mobile_phone_verified_at", "email", "email_hash", "birth_date", "gender_code") + ")"),
  ("personal_data_removed_at", "removed_at", "personal_data_removed_at IS NULL OR (member_status_code = 'WITHDRAWN' AND personal_data_removed_at >= withdrawn_at)"),
  ("휴대전화", "phone", "member_status_code = 'WITHDRAWN' OR (" + notnull("mobile_phone_number", "mobile_phone_hash", "mobile_phone_verified_at") + ")"),
  ("이메일", "email", both("email", "email_hash")),
  ("282", "point_balance", "point_balance_amount >= 0")],
 "point_history": [
  ("283", "type", "point_change_type_code IN ('EARN','USE','USE_CNCL','EARN_CNCL','EXPIRE','ADJ')"),
  ("284", "sign", "point_change_amount <> 0 AND (point_change_type_code NOT IN ('EARN','USE_CNCL') OR point_change_amount > 0)"
   " AND (point_change_type_code NOT IN ('USE','EARN_CNCL','EXPIRE') OR point_change_amount < 0)"),
  ("285", "balance", "point_balance_after_amount >= 0"),
  ("286", "order", "point_change_type_code IN ('ADJ','EXPIRE') OR order_id IS NOT NULL"),
  ("287", "item", only("point_change_type_code IN ('EARN','EARN_CNCL')", "order_item_id")),
  ("289", "adjust", "(point_change_type_code <> 'ADJ' OR (" + notnull("point_change_reason_content", "worker_id") + ")) AND " + text("point_change_reason_content"))],
 "point_policy": [("295", "start", "policy_start_at > created_at"),
  ("296", "values", "base_point_rate BETWEEN 0 AND 100 AND max_use_point_rate BETWEEN 0 AND 100 AND min_use_point_amount >= 0 AND point_expire_month_count >= 1")],
 "member_login": [("login_identifier", "identifier", "(login_method_code <> 'ID' OR REGEXP_LIKE(login_identifier, '^[a-z0-9]{4,16}$', 'c')) AND " + text("login_identifier"))],
 "member_password": [("login_failure_count", "failure_count", "login_failure_count >= 0")],
 "member_verification": [("expires_at", "expires", "expires_at > created_at"), ("verified_at", "verified", after("verified_at", "expires_at", "<=")),
  ("attempt_count", "attempt_count", "attempt_count >= 0")],
 "member_address": [("postal_code", "postal_code", POST("postal_code")), ("address_name", "name_text", text("address_name"))],
 "member_grade": [("minimum_purchase_amount", "minimum", "minimum_purchase_amount >= 0"), ("calculation_month_count", "months", "calculation_month_count IS NULL OR calculation_month_count >= 1"),
  ("extra_point_rate", "rate", "extra_point_rate BETWEEN 0 AND 100"), ("member_grade_name", "name_text", text("member_grade_name"))],
 "member_grade_history": [("grade_end_at", "period", after("grade_end_at", "grade_start_at", ">"))],
 "member_status_history": [("changed_status_code", "status", "previous_status_code IS NULL OR previous_status_code <> changed_status_code"),
  ("status_change_reason", "reason", "(changed_status_code <> 'SUSPENDED' OR status_change_reason IS NOT NULL) AND " + text("status_change_reason")),
  ("previous_status_code", "no_return", "previous_status_code IS NULL OR previous_status_code <> 'WITHDRAWN'")],
 "terms": [("terms_version", "version", "terms_version >= 1"), ("is_required", "optional", "terms_type_code NOT IN ('SMS','EMAIL') OR is_required = FALSE"),
  ("terms_title, terms_content", "text", text("terms_title", "terms_content"))],
 "member_terms_agreement": [("result_notified_at, reconfirmed_at", "dates", after("result_notified_at", "agreement_changed_at") + " AND " + after("reconfirmed_at", "agreement_changed_at"))],
 "member_change_history": [("previous_value, changed_value", "password", "changed_item_code <> 'PASSWORD' OR (" + null("previous_value", "changed_value") + ")")],
 "login_history": [("is_success", "success_member", "NOT is_success OR member_id IS NOT NULL")],
 "restock_alert": [("notified_at, canceled_at", "end", "(notified_at IS NULL OR canceled_at IS NULL) AND " + after("notified_at", "requested_at") + " AND " + after("canceled_at", "requested_at"))],
 # 상품·전시
 "product": [
  ("manufacture_year_month", "year_month", "manufacture_year_month IS NULL OR manufacture_year_month REGEXP '^[0-9]{4}(0[1-9]|1[0-2])$'"),
  ("sale_start_at", "sale_start", "sale_status_code = 'READY' OR sale_start_at IS NOT NULL"),
  ("sale_end_at", "sale_end", "sale_end_at IS NULL OR (sale_start_at IS NOT NULL AND sale_end_at > sale_start_at)"),
  ("product_code", "code", "REGEXP_LIKE(product_code, '^[A-Z0-9]+$', 'c')"),
  ("필수 문자 컬럼", "text", text("product_code", "product_name", "manufacture_company_name", "importer_name", "washing_method_content")),
  ("max_purchase_quantity", "max_purchase", "max_purchase_quantity IS NULL OR max_purchase_quantity >= 1"),
  ("상품정보고시", "notice", "sale_status_code = 'READY' OR (" + notnull("notice_type_code", "manufacture_company_name", "manufacture_country_code")
   + " AND (notice_type_code = 'ETC' OR washing_method_content IS NOT NULL) AND (notice_type_code <> 'CLOTHING' OR manufacture_year_month IS NOT NULL))"),
  ("importer_name", "importer", "(manufacture_country_code IS NOT NULL AND manufacture_country_code <> 'KR') = (importer_name IS NOT NULL)")],
 "product_variant": [("239", "stock", ge0("stock_quantity", "reserved_quantity", "held_quantity") + " AND (stock_alert_quantity IS NULL OR stock_alert_quantity >= 0) AND held_quantity <= stock_quantity")],
 "product_image": [("image_sequence", "sequence", "image_sequence >= 1")],
 "product_measurement": [("measurement_length", "length", "measurement_length > 0")],
 "product_material": [("material_rate", "rate", "material_rate BETWEEN 1 AND 100")],
 "product_price_history": [("normal_price", "normal_price", "normal_price > 0"),
  ("discount_method_code·discount_rate·discount_price", "discount",
   "(discount_method_code = 'NONE' AND discount_rate IS NULL AND discount_price IS NULL)"
   " OR (discount_method_code = 'RATE' AND discount_rate IS NOT NULL AND discount_rate BETWEEN 1 AND 99 AND discount_price IS NULL)"
   " OR (discount_method_code = 'PRICE' AND discount_price IS NOT NULL AND discount_price < normal_price AND discount_rate IS NULL)"),
  ("price_end_at", "period", after("price_end_at", "price_start_at", ">"))],
 "sale_status_history": [("changed_sale_status_code", "status", "previous_sale_status_code IS NULL OR previous_sale_status_code <> changed_sale_status_code")],
 # 242: 창고(s)·묶인(h) 부호. RTN_OK 검수합격은 묶인 −, DFCT 불량은 묶인 +(칸 설명, D253)
 "stock_change_history": [("242", "sign", "NOT (stock_change_quantity = 0 AND held_change_quantity = 0) AND CASE stock_change_reason_code"
   " WHEN 'IN' THEN stock_change_quantity > 0 AND held_change_quantity = 0"
   " WHEN 'OUT_CNCL' THEN stock_change_quantity > 0 AND held_change_quantity = 0"
   " WHEN 'DLV_BACK' THEN stock_change_quantity > 0 AND held_change_quantity = 0"
   " WHEN 'OUT' THEN stock_change_quantity < 0 AND held_change_quantity = 0"
   " WHEN 'RTN' THEN stock_change_quantity > 0 AND held_change_quantity = stock_change_quantity"
   " WHEN 'RTN_OK' THEN stock_change_quantity = 0 AND held_change_quantity < 0"
   " WHEN 'DFCT' THEN stock_change_quantity = 0 AND held_change_quantity > 0"
   " WHEN 'RTN_BACK' THEN stock_change_quantity < 0 AND held_change_quantity = stock_change_quantity"
   " WHEN 'DISP' THEN stock_change_quantity < 0 AND held_change_quantity = stock_change_quantity"
   " ELSE TRUE END")],
 "display_group": [("display_end_at", "period", after("display_end_at", "display_start_at", ">")),
  ("display_type_code·기간", "category_period", "display_type_code <> 'CAT' OR (" + null("display_start_at", "display_end_at") + ")")],
 "product_link": [("246", "not_self", "product_id <> linked_product_id")],
 "product_notice": [("notice_content", "content_text", text("notice_content"))],
 "common_notice": [("common_notice_id", "one_row", "common_notice_id = 1")],
 # 결제
 "payment_collection": [("211", "amount", "collection_amount >= 1"),
  ("212", "reason", only("collection_reason_code = 'EXCHANGE_DELIVERY'", "return_request_id") + " AND (collection_reason_code = 'ORDER') = (collection_due_at IS NULL) AND " + after("collection_due_at", "created_at", ">")),
  ("230", "status_dates", only("collection_status_code = 'PAID'", "collection_completed_at") + " AND " + only("collection_status_code = 'CANCELED'", "collection_canceled_at")
   + " AND " + after("collection_completed_at", "created_at") + " AND " + after("collection_canceled_at", "created_at"))],
 "payment": [
  ("88", "amounts", "requested_payment_amount >= 1 AND (approved_payment_amount IS NULL OR approved_payment_amount >= 1) AND " + ge0("instant_discount_amount", "canceled_total_amount")
   + " AND instant_discount_amount <= COALESCE(approved_payment_amount, 0)"),
  ("89", "approved", only(PAID3, "approved_payment_amount") + " AND " + only(PAID3, "payment_approved_at")
   + " AND (payment_status_code NOT IN ('PAID','PARTIAL_CANCELED','CANCELED','WAITING_DEPOSIT','VOIDED') OR provider_payment_key IS NOT NULL)"),
  ("90", "canceled_total", "canceled_total_amount <= COALESCE(approved_payment_amount, 0)"),
  ("91", "status_amount", "(payment_status_code <> 'PAID' OR canceled_total_amount = 0)"
   " AND (payment_status_code <> 'PARTIAL_CANCELED' OR (canceled_total_amount > 0 AND canceled_total_amount < approved_payment_amount))"
   " AND (payment_status_code <> 'CANCELED' OR canceled_total_amount = approved_payment_amount)"
   " AND (payment_status_code NOT IN ('WAITING_DEPOSIT','VOIDED') OR payment_method_code = 'VIRTUAL_ACCOUNT')"),
  ("92", "bank", "payment_bank_code IS NULL OR payment_method_code = 'TRANSFER'"),
  ("93", "escrow_method", "NOT is_escrow OR payment_method_code IN ('TRANSFER','VIRTUAL_ACCOUNT')"),
  ("141", "partial_cancelable", both("approved_payment_amount", "is_partial_cancelable") + " AND (payment_status_code <> 'PARTIAL_CANCELED' OR is_partial_cancelable)"),
  ("139", "escrow", "(is_escrow OR (" + null("provider_escrow_key", "escrow_status_code", "escrow_confirmed_at") + ")) AND " + both("provider_escrow_key", "escrow_status_code")
   + " AND (COALESCE(escrow_status_code, '') = 'CONFIRMED') = (escrow_confirmed_at IS NOT NULL) AND " + after("escrow_confirmed_at", "payment_approved_at")),
  ("138", "failed_expired", only("payment_status_code = 'FAILED'", "payment_failed_at") + " AND " + only("payment_status_code = 'EXPIRED'", "payment_expired_at")
   + " AND " + after("payment_failed_at", "payment_requested_at") + " AND " + after("payment_expired_at", "payment_requested_at")),
  ("94", "approved_at_failure", after("payment_approved_at", "payment_requested_at") + " AND (payment_status_code = 'FAILED') = (payment_failure_code IS NOT NULL OR payment_failure_content IS NOT NULL)"),
  ("130", "text", text("payment_request_key", "provider_payment_key", "provider_escrow_key", "payment_failure_code", "payment_failure_content", "sales_slip_url", "payment_ip_address"))],
 "payment_policy": [("102", "limits", "payment_limit_minute_count >= 1 AND policy_start_at > created_at AND " + only("payment_method_code = 'VIRTUAL_ACCOUNT'", "deposit_limit_minute_count")
   + " AND (deposit_limit_minute_count IS NULL OR deposit_limit_minute_count BETWEEN 1 AND 129600)")],
 "payment_provider_merchant": [("235", "period", after("merchant_end_at", "merchant_start_at", ">")), ("130", "text", text("provider_merchant_code"))],
 "payment_card": [("104", "card", "card_paid_amount >= 0 AND (installment_month_count = 0 OR installment_month_count >= 2)"
   " AND (COALESCE(card_type_code, '') NOT IN ('DEBIT','GIFT') OR installment_month_count = 0) AND (NOT is_interest_free OR installment_month_count >= 2)"
   " AND masked_card_number LIKE '%*%' AND CHAR_LENGTH(REGEXP_REPLACE(masked_card_number, '[^0-9]', '')) <= 12"),
  ("130", "text", text("masked_card_number", "card_approval_number"))],
 "payment_virtual_account": [("105", "expires", "deposit_expires_at > created_at"), ("130", "text", text("virtual_account_number", "depositor_name"))],
 "payment_easy": [("107", "amounts", ge0("easy_payment_paid_amount", "easy_payment_discount_amount"))],
 "refund": [("147", "amounts", ge0("refund_item_total_amount", "delivery_fee_refund_amount", "return_delivery_fee_deduction_amount", "initial_delivery_fee_deduction_amount", "delay_compensation_amount", "refund_amount")
   + " AND refund_amount = refund_item_total_amount + delivery_fee_refund_amount - return_delivery_fee_deduction_amount - initial_delivery_fee_deduction_amount + delay_compensation_amount"),
  ("148", "account", both("refund_bank_code", "refund_account_number") + " AND " + both("refund_account_number", "refund_account_holder_name")),
  ("149", "completed", only("refund_status_code = 'DONE'", "refund_completed_at") + " AND " + after("refund_completed_at", "refund_requested_at"))],
 "refund_item": [("152", "amounts", "refund_quantity >= 1 AND refund_item_amount >= 0")],
 "payment_cancel": [("113", "amount_attempt", "cancel_amount >= 1 AND cancel_attempt_count >= 0 AND (cancel_actor_code = 'PROVIDER') = (cancel_attempt_count = 0)"),
  ("114", "status", " AND ".join(only("cancel_status_code = 'DONE'", c) for c in ("cancel_completed_at", "remaining_amount", "canceled_instant_discount_amount", "canceled_easy_payment_discount_amount"))
   + " AND (cancel_status_code <> 'FAILED' OR cancel_failure_code IS NOT NULL OR cancel_failure_content IS NOT NULL)"),
  ("115", "actor", "(cancel_actor_code = 'PROVIDER') = (cancel_request_key IS NULL) AND " + only("cancel_actor_code = 'ADMIN'", "worker_id")),
  ("142", "discounts", "(canceled_instant_discount_amount IS NULL OR canceled_instant_discount_amount >= 0) AND (canceled_easy_payment_discount_amount IS NULL OR canceled_easy_payment_discount_amount >= 0)"),
  ("116", "reason_dates", "(cancel_reason_code <> 'ETC' OR cancel_reason_content IS NOT NULL) AND " + after("cancel_completed_at", "cancel_requested_at")),
  ("130", "text", text("cancel_request_key", "provider_cancel_key", "cancel_reason_content", "cancel_failure_code", "cancel_failure_content"))],
 "payment_hold": [("119", "release", both("hold_released_at", "release_reason_content") + " AND (hold_released_at IS NOT NULL OR release_worker_id IS NULL) AND " + after("hold_released_at", "held_at")),
  ("130", "text", text("hold_reason_content", "release_reason_content"))],
 "payment_provider_notification": [("122", "process", "notification_received_count >= 1 AND (notification_status_code <> 'DONE' OR (" + notnull("notification_processed_at", "payment_id") + "))"
   " AND (notification_status_code <> 'FAILED' OR process_failure_content IS NOT NULL) AND raw_text_destroy_due_at > notification_received_at"),
  ("130", "text", text("notification_key", "notification_raw_text", "process_failure_content"))],
 "payment_provider_request": [("231", "cancel", only("provider_request_type_code = 'CANCEL'", "payment_cancel_id")),
  ("232", "response", "(provider_request_result_code = 'NO_RESPONSE') = (provider_responded_at IS NULL) AND (provider_request_result_code <> 'NO_RESPONSE' OR ("
   + null("provider_response_raw_text", "provider_response_code") + ")) AND " + after("provider_responded_at", "provider_requested_at") + " AND raw_text_destroy_due_at > provider_requested_at"),
  ("130", "text", text("provider_request_raw_text", "provider_response_raw_text", "provider_response_code"))],
 "cash_receipt": [("125", "amount_origin", "cash_receipt_amount >= 1 AND " + only("cash_receipt_issue_type_code = 'CANCEL'", "origin_cash_receipt_id")
   + " AND (cash_receipt_issue_type_code = 'CANCEL' OR payment_cancel_id IS NULL)"),
  ("126", "status", "(cash_receipt_status_code <> 'DONE' OR issue_completed_at IS NOT NULL) AND (cash_receipt_status_code <> 'FAILED' OR issue_failure_code IS NOT NULL OR issue_failure_content IS NOT NULL) AND masked_issue_number LIKE '%*%'"),
  ("130", "text", text("cash_receipt_request_key", "masked_issue_number", "provider_receipt_key", "tax_approval_number", "cash_receipt_url", "issue_failure_code", "issue_failure_content"))],
 "payment_archive": [("128", "retention", "retention_until_date > DATE(archived_at)"), ("130", "text", text("virtual_account_number", "depositor_name"))],
 # 배송
 "delivery": [("158", "origin", "(delivery_reason_code <> 'RESEND' OR origin_delivery_id IS NOT NULL) AND (delivery_reason_code <> 'FIRST' OR origin_delivery_id IS NULL)"),
  ("159", "return_request", "(delivery_reason_code NOT IN ('EXCHANGE','RETURN_BACK','PICKUP') OR return_request_id IS NOT NULL) AND (delivery_reason_code NOT IN ('FIRST','RESEND') OR return_request_id IS NULL)"),
  ("160", "status_dates", "(delivery_status_code NOT IN ('IN_TRANSIT','DELIVERED','RETURNED','LOST') OR carrier_handover_at IS NOT NULL)"
   " AND (delivery_status_code <> 'DELIVERED' OR (" + notnull("delivery_completed_at", "delivery_completed_actor_code") + "))"
   " AND (delivery_status_code <> 'CANCELED' OR (delivery_canceled_at IS NOT NULL AND carrier_handover_at IS NULL))"
   " AND (delivery_status_code = 'CANCELED') = (delivery_cancel_reason_content IS NOT NULL) AND " + text("delivery_cancel_reason_content")),
  ("161", "date_order", after("carrier_handover_at", "tracking_printed_at") + " AND " + after("delivery_completed_at", "COALESCE(carrier_handover_at, tracking_printed_at)")),
  ("163", "postal_text", POST("postal_code") + " AND " + text("tracking_number", *RECV, "delivery_message", "receive_place"))],
 "carrier": [("172", "text", text("carrier_name", "delivery_lookup_url"))],
 "delivery_item": [("173", "quantity", "delivery_quantity >= 1")],
 "escrow_delivery": [("177", "request", "(escrow_delivery_request_status_code <> 'DONE' OR (" + notnull("provider_delivery_key", "escrow_delivery_request_completed_at") + "))"
   " AND (escrow_delivery_request_status_code <> 'FAILED' OR request_failure_code IS NOT NULL) AND request_attempt_count >= 1")],
 "delivery_issue": [("179", "amount_dates", "(compensation_claim_amount IS NULL OR compensation_claim_amount >= 0) AND (compensation_received_amount IS NULL OR compensation_received_amount >= 0)"
   " AND (compensation_received_amount IS NULL OR compensation_claimed_at IS NOT NULL) AND " + after("issue_resolved_at", "issue_found_at")
   + " AND " + after("box_arrived_at", "issue_found_at") + " AND (box_arrived_at IS NULL OR issue_type_code = 'LOST')")],
 "delivery_archive": [("163", "postal_code", POST("postal_code"))],
 "return_request": [("185", "status_dates", "(return_request_status_code NOT IN ('ARRIVED','INSPECTED','COMPLETED') OR return_arrived_at IS NOT NULL)"
   " AND (return_request_status_code <> 'REVOKED' OR return_request_revoked_at IS NOT NULL) AND (return_request_status_code <> 'COMPLETED' OR return_completed_at IS NOT NULL)"),
  ("186", "fees", ge0("return_delivery_fee_amount", "exchange_round_trip_delivery_fee_amount")
   + " AND (responsibility_code <> 'SELLER' OR (return_delivery_fee_amount = 0 AND exchange_round_trip_delivery_fee_amount = 0))"
   " AND (return_request_type_code <> 'RETURN' OR exchange_round_trip_delivery_fee_amount = 0)"),
  ("204", "responsibility", "responsibility_code IN ('SELLER','CUSTOMER')"),
  ("163", "pickup_postal_code", POST("pickup_postal_code"))],
 "return_item": [("193", "inspection", "return_request_quantity >= 1 AND (inspection_pass_quantity IS NULL OR inspection_pass_quantity BETWEEN 0 AND return_request_quantity)"
   " AND (COALESCE(inspection_result_code, '') <> 'PASS' OR COALESCE(inspection_pass_quantity, -1) = return_request_quantity)"
   " AND (COALESCE(inspection_result_code, '') <> 'REJECT' OR COALESCE(inspection_pass_quantity, -1) = 0)"
   " AND " + both("inspection_result_code", "inspected_at") + " AND " + both("inspection_result_code", "inspection_worker_id"))],
 "return_request_status_history": [("197", "status_actor", "(previous_status_code IS NULL OR previous_status_code <> changed_status_code) AND " + only("change_actor_code = 'ADMIN'", "worker_id"))],
 "extra_delivery_fee_area": [("199", "range", "start_postal_code REGEXP '^[0-9]{5}$' AND end_postal_code REGEXP '^[0-9]{5}$' AND start_postal_code <= end_postal_code"
   " AND extra_delivery_fee_amount >= 1 AND " + after("area_end_at", "area_start_at", ">"))],
}
# 다른 표를 봐야 해서 CHECK로 못 쓰는 것(설계 CHECK 글의 그 부분은 앱에서 검사)
APP_ONLY = {
 "payment_cancel": ["154. 가상계좌환불상태는 입금된 가상계좌 결제의 취소에만(결제 표의 결제수단을 봐야 함)",
                    "142. 한 결제의 완료한 취소할인 합 ≤ 결제의 할인금액(여러 줄의 합)"],
 "refund": ["148. 가상계좌·에스크로 경우의 계좌 필수 여부(결제 표를 봐야 함)", "149. 완료 결제취소 금액의 합 = 환불금액(여러 줄의 합)"],
 "payment_hold": ["119. 관리자가 풀었으면 해제작업자 필수(누가 풀었는지 칸이 없음)"],
 "return_item": ["194. 교환이면 교환단품 필수, 반품이면 빈칸, 같은 상품의 다른 단품(반품요청 표의 유형·단품 표를 봐야 함)"],
}


def _pks():
    """모든 영역의 테이블 모듈을 불러와 테이블마다 PK 칸 이름 묶음을 돌려준다(불러올 때 나오는 출력은 숨김)."""
    import contextlib, io
    with contextlib.redirect_stdout(io.StringIO()):
        import common_tables, customer_tables, product_tables, order_tables, payment_tables, delivery_tables, admin_tables
    return {t["name"]: {c[1] for c in t["cols"] if "PK" in c[2]} for m in (common_tables, customer_tables, product_tables, order_tables, payment_tables, delivery_tables, admin_tables) for t in m.T}


PK = _pks()


def cascade_of(t):
    """설계 '삭제' 규칙에 CASCADE라고 적힌 FK 칸"""
    return {(t["name"], tg) for g, tg, r in t["checks"] if g == "삭제" and "CASCADE" in r}


def sql(t, checks, cascade, app_only=()):
    """테이블 하나의 설계 자료로 MySQL CREATE TABLE 글을 만들어 돌려준다(칸 정의·기본값·주석, 키, CHECK, FK 등)."""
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
        L.append(f"  {'UNIQUE KEY' if nm.startswith('uk') else 'KEY'} {nm} ({cl})")
    fks = [(c[1], *c[6].split(".")) for c in cols if "FK" in c[2]]
    for col, a, b in fks:
        # 부모 표의 PK가 여러 칸이고 이 표가 그 칸들을 모두 가리키면 FK 하나로 묶는다(예: 에스크로배송 → 배송상품, D269)
        group = [(c2, b2) for c2, a2, b2 in fks if a2 == a]
        if len(group) > 1 and len({b2 for _, b2 in group}) == len(group) and {b2 for _, b2 in group} == PK.get(a, set()):
            if col != group[0][0]: continue
            mine, theirs = ", ".join(c2 for c2, _ in group), ", ".join(b2 for _, b2 in group)
        else:
            mine, theirs = col, b
        L.append(f"  CONSTRAINT fk_{n}_{col} FOREIGN KEY ({mine}) REFERENCES {a} ({theirs}) ON DELETE {'CASCADE' if (n, col) in cascade else 'RESTRICT'} ON UPDATE RESTRICT")
    for no, nm, ex in checks.get(n, []):
        L.append(f"  CONSTRAINT ck_{n}_{nm} CHECK ({ex}) /* 조건 {no} */")
    for c in L:  # 이름 길이 제한
        for w in c.split():
            assert not w.startswith(("ck_", "fk_", "uk_", "idx_")) or len(w) <= 64, w
    refs = sorted({c[6].split(".")[0] for c in cols if "FK" in c[2]} - {n})
    app = [f"--   [{g}] {tg}: {r}" for g, tg, r in t["checks"] if g in ("규칙", "삭제")] + [f"--   [CHECK, 앱에서 검사] {x}" for x in app_only]
    head = [f"-- {n} {t['kor']} ({kind} · {sub})", *("--   " + d for d in detail.split("\n")), "--", "-- MySQL 8.4 / 먼저 있어야 하는 테이블: " + (", ".join(refs) or "없음")]
    if app: head += ["--", "-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):", *app]
    return "\n".join(head) + f"\n\nCREATE TABLE {n} (\n" + ",\n".join(L) + f"\n) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT={q(t['kor'] + ': ' + SUMMARY[n])};\n"


def write(area, tables, checks, cascade=None, app_only=None):
    """영역의 테이블마다 SQL 파일(NN_테이블.sql)을 쓴다. 사람이 고친 파일(내용확인 값이 다름)이면 --force 없이는 멈춘다. 쓴 파일 수를 돌려준다."""
    out = os.path.join(ROOT, area)
    sha = lambda b: hashlib.sha256(b.encode()).hexdigest()[:16]
    new = {}
    for i, t in enumerate(tables, 1):
        p = os.path.join(out, f"{i:02d}_{t['name']}.sql")
        if os.path.exists(p):
            first, body = open(p, encoding="utf-8").read().split("\n", 1)
            if first != f"-- 내용확인 {sha(body)}" and "--force" not in sys.argv: sys.exit(f"사람이 고친 파일이라 멈췄습니다: {p} (확인 뒤 --force)")
        b = sql(t, checks, cascade_of(t) if cascade is None else cascade, (app_only or {}).get(t["name"], ()))
        new[p] = f"-- 내용확인 {sha(b)}\n{b}"
    os.makedirs(out, exist_ok=True)
    for p, b in new.items(): open(p, "w", encoding="utf-8").write(b)
    return len(new)


def check_names(modules):
    """CHECKS의 칸 이름이 실제 칸인지, 설계 CHECK 줄 수와 맞는지 확인"""
    import re
    for M in modules:
        for t in M.T:
            cols = {c[1] for c in t["cols"]}
            design = [c for c in t["checks"] if c[0] == "CHECK"]
            mine = CHECKS.get(t["name"], [])
            assert len(design) == len(mine) or t["name"] in APP_ONLY, (t["name"], len(design), len(mine))
            for _, _, ex in mine:
                body = re.sub(r"'[^']*'", "", ex)
                for w in re.findall(r"\b[a-z][a-z0-9_]+\b", body):
                    if w in ("is", "null", "and", "or", "not", "in", "between", "true", "false", "case", "when", "then", "else", "end", "like", "regexp"): continue
                    assert w in cols, (t["name"], w)


if __name__ == "__main__":
    import common_tables, customer_tables, product_tables, payment_tables, delivery_tables, admin_tables
    AREAS = [("공통", common_tables), ("고객", customer_tables), ("상품_전시", product_tables), ("결제", payment_tables), ("배송", delivery_tables), ("관리자", admin_tables)]
    check_names([m for _, m in AREAS])
    for area, M in AREAS:
        print(area, write(area, M.T, CHECKS, app_only=APP_ONLY), "files")
