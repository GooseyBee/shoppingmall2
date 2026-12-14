-- V5: 설계 변경 반영(설계 창 커밋 D267~D270, 2026-12-14). 원본: sql/테이블/*/*.sql
-- 1) D268: 설계 CHECK를 모든 영역에 적용(지금까지는 주문 영역 36개만). 아래 111개 = 설계 147개 - 이미 있던 36개
-- 2) D270: 약관동의이력 동의변경일시를 정밀일시(DATETIME(6))로
-- 3) 고유 인덱스 이름 3개를 설계 이름으로(칸은 같음)
-- D267(조건부 고유 인덱스를 CASE WHEN 식으로)·D269(에스크로배송 복합 FK)는 구현 V1에 이미 같은 모양으로 있음(2026-12-14 대조)

-- 결제취소번호는 CANCEL 요청 기록에만(ck_payment_provider_request_cancel). 2026-12-14 재조회 기록 2줄에 잘못 들어간 값을 비움
UPDATE payment_provider_request SET payment_cancel_id = NULL WHERE provider_request_type_code <> 'CANCEL' AND payment_cancel_id IS NOT NULL;

ALTER TABLE member_terms_agreement MODIFY agreement_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '동의변경일시: 동의·철회 의사를 표시한 일시. 같은 초에 두 번 바꿔도 고유 키가 부딪히지 않게 백만분의 1초까지 저장한다(D270)';

ALTER TABLE member_grade RENAME INDEX uk_member_grade_member_grade_name TO uk_member_grade_name;
ALTER TABLE product RENAME INDEX uk_product_product_code TO uk_product_code;
ALTER TABLE product_variant RENAME INDEX uk_product_variant_product_variant_code TO uk_product_variant_code;

ALTER TABLE payment_collection
  ADD CONSTRAINT ck_payment_collection_amount CHECK (collection_amount >= 1) /* 조건 211 */,
  ADD CONSTRAINT ck_payment_collection_reason CHECK ((collection_reason_code = 'EXCHANGE_DELIVERY') = (return_request_id IS NOT NULL) AND (collection_reason_code = 'ORDER') = (collection_due_at IS NULL) AND (collection_due_at IS NULL OR collection_due_at > created_at)) /* 조건 212 */,
  ADD CONSTRAINT ck_payment_collection_status_dates CHECK ((collection_status_code = 'PAID') = (collection_completed_at IS NOT NULL) AND (collection_status_code = 'CANCELED') = (collection_canceled_at IS NOT NULL) AND (collection_completed_at IS NULL OR collection_completed_at >= created_at) AND (collection_canceled_at IS NULL OR collection_canceled_at >= created_at)) /* 조건 230 */;
ALTER TABLE payment
  ADD CONSTRAINT ck_payment_amounts CHECK (requested_payment_amount >= 1 AND (approved_payment_amount IS NULL OR approved_payment_amount >= 1) AND instant_discount_amount >= 0 AND canceled_total_amount >= 0 AND instant_discount_amount <= COALESCE(approved_payment_amount, 0)) /* 조건 88 */,
  ADD CONSTRAINT ck_payment_approved CHECK ((payment_status_code IN ('PAID','PARTIAL_CANCELED','CANCELED')) = (approved_payment_amount IS NOT NULL) AND (payment_status_code IN ('PAID','PARTIAL_CANCELED','CANCELED')) = (payment_approved_at IS NOT NULL) AND (payment_status_code NOT IN ('PAID','PARTIAL_CANCELED','CANCELED','WAITING_DEPOSIT','VOIDED') OR provider_payment_key IS NOT NULL)) /* 조건 89 */,
  ADD CONSTRAINT ck_payment_canceled_total CHECK (canceled_total_amount <= COALESCE(approved_payment_amount, 0)) /* 조건 90 */,
  ADD CONSTRAINT ck_payment_status_amount CHECK ((payment_status_code <> 'PAID' OR canceled_total_amount = 0) AND (payment_status_code <> 'PARTIAL_CANCELED' OR (canceled_total_amount > 0 AND canceled_total_amount < approved_payment_amount)) AND (payment_status_code <> 'CANCELED' OR canceled_total_amount = approved_payment_amount) AND (payment_status_code NOT IN ('WAITING_DEPOSIT','VOIDED') OR payment_method_code = 'VIRTUAL_ACCOUNT')) /* 조건 91 */,
  ADD CONSTRAINT ck_payment_bank CHECK (payment_bank_code IS NULL OR payment_method_code = 'TRANSFER') /* 조건 92 */,
  ADD CONSTRAINT ck_payment_escrow_method CHECK (NOT is_escrow OR payment_method_code IN ('TRANSFER','VIRTUAL_ACCOUNT')) /* 조건 93 */,
  ADD CONSTRAINT ck_payment_partial_cancelable CHECK ((approved_payment_amount IS NULL) = (is_partial_cancelable IS NULL) AND (payment_status_code <> 'PARTIAL_CANCELED' OR is_partial_cancelable)) /* 조건 141 */,
  ADD CONSTRAINT ck_payment_escrow CHECK ((is_escrow OR (provider_escrow_key IS NULL AND escrow_status_code IS NULL AND escrow_confirmed_at IS NULL)) AND (provider_escrow_key IS NULL) = (escrow_status_code IS NULL) AND (COALESCE(escrow_status_code, '') = 'CONFIRMED') = (escrow_confirmed_at IS NOT NULL) AND (escrow_confirmed_at IS NULL OR escrow_confirmed_at >= payment_approved_at)) /* 조건 139 */,
  ADD CONSTRAINT ck_payment_failed_expired CHECK ((payment_status_code = 'FAILED') = (payment_failed_at IS NOT NULL) AND (payment_status_code = 'EXPIRED') = (payment_expired_at IS NOT NULL) AND (payment_failed_at IS NULL OR payment_failed_at >= payment_requested_at) AND (payment_expired_at IS NULL OR payment_expired_at >= payment_requested_at)) /* 조건 138 */,
  ADD CONSTRAINT ck_payment_approved_at_failure CHECK ((payment_approved_at IS NULL OR payment_approved_at >= payment_requested_at) AND (payment_status_code = 'FAILED') = (payment_failure_code IS NOT NULL OR payment_failure_content IS NOT NULL)) /* 조건 94 */,
  ADD CONSTRAINT ck_payment_text CHECK ((payment_request_key IS NULL OR payment_request_key REGEXP '[^[:space:]]') AND (provider_payment_key IS NULL OR provider_payment_key REGEXP '[^[:space:]]') AND (provider_escrow_key IS NULL OR provider_escrow_key REGEXP '[^[:space:]]') AND (payment_failure_code IS NULL OR payment_failure_code REGEXP '[^[:space:]]') AND (payment_failure_content IS NULL OR payment_failure_content REGEXP '[^[:space:]]') AND (sales_slip_url IS NULL OR sales_slip_url REGEXP '[^[:space:]]') AND (payment_ip_address IS NULL OR payment_ip_address REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE payment_policy
  ADD CONSTRAINT ck_payment_policy_limits CHECK (payment_limit_minute_count >= 1 AND policy_start_at > created_at AND (payment_method_code = 'VIRTUAL_ACCOUNT') = (deposit_limit_minute_count IS NOT NULL) AND (deposit_limit_minute_count IS NULL OR deposit_limit_minute_count BETWEEN 1 AND 129600)) /* 조건 102 */;
ALTER TABLE payment_provider_merchant
  ADD CONSTRAINT ck_payment_provider_merchant_period CHECK ((merchant_end_at IS NULL OR merchant_end_at > merchant_start_at)) /* 조건 235 */,
  ADD CONSTRAINT ck_payment_provider_merchant_text CHECK ((provider_merchant_code IS NULL OR provider_merchant_code REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE payment_card
  ADD CONSTRAINT ck_payment_card_card CHECK (card_paid_amount >= 0 AND (installment_month_count = 0 OR installment_month_count >= 2) AND (COALESCE(card_type_code, '') NOT IN ('DEBIT','GIFT') OR installment_month_count = 0) AND (NOT is_interest_free OR installment_month_count >= 2) AND masked_card_number LIKE '%*%' AND CHAR_LENGTH(REGEXP_REPLACE(masked_card_number, '[^0-9]', '')) <= 12) /* 조건 104 */,
  ADD CONSTRAINT ck_payment_card_text CHECK ((masked_card_number IS NULL OR masked_card_number REGEXP '[^[:space:]]') AND (card_approval_number IS NULL OR card_approval_number REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE payment_virtual_account
  ADD CONSTRAINT ck_payment_virtual_account_expires CHECK (deposit_expires_at > created_at) /* 조건 105 */,
  ADD CONSTRAINT ck_payment_virtual_account_text CHECK ((virtual_account_number IS NULL OR virtual_account_number REGEXP '[^[:space:]]') AND (depositor_name IS NULL OR depositor_name REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE payment_easy
  ADD CONSTRAINT ck_payment_easy_amounts CHECK (easy_payment_paid_amount >= 0 AND easy_payment_discount_amount >= 0) /* 조건 107 */;
ALTER TABLE refund
  ADD CONSTRAINT ck_refund_amounts CHECK (refund_item_total_amount >= 0 AND delivery_fee_refund_amount >= 0 AND return_delivery_fee_deduction_amount >= 0 AND initial_delivery_fee_deduction_amount >= 0 AND delay_compensation_amount >= 0 AND refund_amount >= 0 AND refund_amount = refund_item_total_amount + delivery_fee_refund_amount - return_delivery_fee_deduction_amount - initial_delivery_fee_deduction_amount + delay_compensation_amount) /* 조건 147 */,
  ADD CONSTRAINT ck_refund_account CHECK ((refund_bank_code IS NULL) = (refund_account_number IS NULL) AND (refund_account_number IS NULL) = (refund_account_holder_name IS NULL)) /* 조건 148 */,
  ADD CONSTRAINT ck_refund_completed CHECK ((refund_status_code = 'DONE') = (refund_completed_at IS NOT NULL) AND (refund_completed_at IS NULL OR refund_completed_at >= refund_requested_at)) /* 조건 149 */;
ALTER TABLE refund_item
  ADD CONSTRAINT ck_refund_item_amounts CHECK (refund_quantity >= 1 AND refund_item_amount >= 0) /* 조건 152 */;
ALTER TABLE payment_cancel
  ADD CONSTRAINT ck_payment_cancel_amount_attempt CHECK (cancel_amount >= 1 AND cancel_attempt_count >= 0 AND (cancel_actor_code = 'PROVIDER') = (cancel_attempt_count = 0)) /* 조건 113 */,
  ADD CONSTRAINT ck_payment_cancel_status CHECK ((cancel_status_code = 'DONE') = (cancel_completed_at IS NOT NULL) AND (cancel_status_code = 'DONE') = (remaining_amount IS NOT NULL) AND (cancel_status_code = 'DONE') = (canceled_instant_discount_amount IS NOT NULL) AND (cancel_status_code = 'DONE') = (canceled_easy_payment_discount_amount IS NOT NULL) AND (cancel_status_code <> 'FAILED' OR cancel_failure_code IS NOT NULL OR cancel_failure_content IS NOT NULL)) /* 조건 114 */,
  ADD CONSTRAINT ck_payment_cancel_actor CHECK ((cancel_actor_code = 'PROVIDER') = (cancel_request_key IS NULL) AND (cancel_actor_code = 'ADMIN') = (worker_id IS NOT NULL)) /* 조건 115 */,
  ADD CONSTRAINT ck_payment_cancel_discounts CHECK ((canceled_instant_discount_amount IS NULL OR canceled_instant_discount_amount >= 0) AND (canceled_easy_payment_discount_amount IS NULL OR canceled_easy_payment_discount_amount >= 0)) /* 조건 142 */,
  ADD CONSTRAINT ck_payment_cancel_reason_dates CHECK ((cancel_reason_code <> 'ETC' OR cancel_reason_content IS NOT NULL) AND (cancel_completed_at IS NULL OR cancel_completed_at >= cancel_requested_at)) /* 조건 116 */,
  ADD CONSTRAINT ck_payment_cancel_text CHECK ((cancel_request_key IS NULL OR cancel_request_key REGEXP '[^[:space:]]') AND (provider_cancel_key IS NULL OR provider_cancel_key REGEXP '[^[:space:]]') AND (cancel_reason_content IS NULL OR cancel_reason_content REGEXP '[^[:space:]]') AND (cancel_failure_code IS NULL OR cancel_failure_code REGEXP '[^[:space:]]') AND (cancel_failure_content IS NULL OR cancel_failure_content REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE payment_hold
  ADD CONSTRAINT ck_payment_hold_release CHECK ((hold_released_at IS NULL) = (release_reason_content IS NULL) AND (hold_released_at IS NOT NULL OR release_worker_id IS NULL) AND (hold_released_at IS NULL OR hold_released_at >= held_at)) /* 조건 119 */,
  ADD CONSTRAINT ck_payment_hold_text CHECK ((hold_reason_content IS NULL OR hold_reason_content REGEXP '[^[:space:]]') AND (release_reason_content IS NULL OR release_reason_content REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE payment_provider_notification
  ADD CONSTRAINT ck_payment_provider_notification_process CHECK (notification_received_count >= 1 AND (notification_status_code <> 'DONE' OR (notification_processed_at IS NOT NULL AND payment_id IS NOT NULL)) AND (notification_status_code <> 'FAILED' OR process_failure_content IS NOT NULL) AND raw_text_destroy_due_at > notification_received_at) /* 조건 122 */,
  ADD CONSTRAINT ck_payment_provider_notification_text CHECK ((notification_key IS NULL OR notification_key REGEXP '[^[:space:]]') AND (notification_raw_text IS NULL OR notification_raw_text REGEXP '[^[:space:]]') AND (process_failure_content IS NULL OR process_failure_content REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE payment_provider_request
  ADD CONSTRAINT ck_payment_provider_request_cancel CHECK ((provider_request_type_code = 'CANCEL') = (payment_cancel_id IS NOT NULL)) /* 조건 231 */,
  ADD CONSTRAINT ck_payment_provider_request_response CHECK ((provider_request_result_code = 'NO_RESPONSE') = (provider_responded_at IS NULL) AND (provider_request_result_code <> 'NO_RESPONSE' OR (provider_response_raw_text IS NULL AND provider_response_code IS NULL)) AND (provider_responded_at IS NULL OR provider_responded_at >= provider_requested_at) AND raw_text_destroy_due_at > provider_requested_at) /* 조건 232 */,
  ADD CONSTRAINT ck_payment_provider_request_text CHECK ((provider_request_raw_text IS NULL OR provider_request_raw_text REGEXP '[^[:space:]]') AND (provider_response_raw_text IS NULL OR provider_response_raw_text REGEXP '[^[:space:]]') AND (provider_response_code IS NULL OR provider_response_code REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE cash_receipt
  ADD CONSTRAINT ck_cash_receipt_amount_origin CHECK (cash_receipt_amount >= 1 AND (cash_receipt_issue_type_code = 'CANCEL') = (origin_cash_receipt_id IS NOT NULL) AND (cash_receipt_issue_type_code = 'CANCEL' OR payment_cancel_id IS NULL)) /* 조건 125 */,
  ADD CONSTRAINT ck_cash_receipt_status CHECK ((cash_receipt_status_code <> 'DONE' OR issue_completed_at IS NOT NULL) AND (cash_receipt_status_code <> 'FAILED' OR issue_failure_code IS NOT NULL OR issue_failure_content IS NOT NULL) AND masked_issue_number LIKE '%*%') /* 조건 126 */,
  ADD CONSTRAINT ck_cash_receipt_text CHECK ((cash_receipt_request_key IS NULL OR cash_receipt_request_key REGEXP '[^[:space:]]') AND (masked_issue_number IS NULL OR masked_issue_number REGEXP '[^[:space:]]') AND (provider_receipt_key IS NULL OR provider_receipt_key REGEXP '[^[:space:]]') AND (tax_approval_number IS NULL OR tax_approval_number REGEXP '[^[:space:]]') AND (cash_receipt_url IS NULL OR cash_receipt_url REGEXP '[^[:space:]]') AND (issue_failure_code IS NULL OR issue_failure_code REGEXP '[^[:space:]]') AND (issue_failure_content IS NULL OR issue_failure_content REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE payment_archive
  ADD CONSTRAINT ck_payment_archive_retention CHECK (retention_until_date > DATE(archived_at)) /* 조건 128 */,
  ADD CONSTRAINT ck_payment_archive_text CHECK ((virtual_account_number IS NULL OR virtual_account_number REGEXP '[^[:space:]]') AND (depositor_name IS NULL OR depositor_name REGEXP '[^[:space:]]')) /* 조건 130 */;
ALTER TABLE member
  ADD CONSTRAINT ck_member_withdrawn CHECK ((member_status_code = 'WITHDRAWN') = (withdrawn_at IS NOT NULL) AND (member_status_code = 'WITHDRAWN' OR withdrawn_phone_hash IS NULL)) /* 조건 member_status_code·withdrawn_at */,
  ADD CONSTRAINT ck_member_anonymized CHECK (personal_data_removed_at IS NULL OR (member_name IS NULL AND mobile_phone_number IS NULL AND mobile_phone_hash IS NULL AND mobile_phone_verified_at IS NULL AND email IS NULL AND email_hash IS NULL AND birth_date IS NULL AND gender_code IS NULL)) /* 조건 탈퇴 익명화 */,
  ADD CONSTRAINT ck_member_removed_at CHECK (personal_data_removed_at IS NULL OR (member_status_code = 'WITHDRAWN' AND personal_data_removed_at >= withdrawn_at)) /* 조건 personal_data_removed_at */,
  ADD CONSTRAINT ck_member_phone CHECK (member_status_code = 'WITHDRAWN' OR (mobile_phone_number IS NOT NULL AND mobile_phone_hash IS NOT NULL AND mobile_phone_verified_at IS NOT NULL)) /* 조건 휴대전화 */,
  ADD CONSTRAINT ck_member_email CHECK ((email IS NULL) = (email_hash IS NULL)) /* 조건 이메일 */;
ALTER TABLE member_login
  ADD CONSTRAINT ck_member_login_identifier CHECK ((login_method_code <> 'ID' OR REGEXP_LIKE(login_identifier, '^[a-z0-9]{4,16}$', 'c')) AND (login_identifier IS NULL OR login_identifier REGEXP '[^[:space:]]')) /* 조건 login_identifier */;
ALTER TABLE member_password
  ADD CONSTRAINT ck_member_password_failure_count CHECK (login_failure_count >= 0) /* 조건 login_failure_count */;
ALTER TABLE member_verification
  ADD CONSTRAINT ck_member_verification_expires CHECK (expires_at > created_at) /* 조건 expires_at */,
  ADD CONSTRAINT ck_member_verification_verified CHECK ((verified_at IS NULL OR verified_at <= expires_at)) /* 조건 verified_at */,
  ADD CONSTRAINT ck_member_verification_attempt_count CHECK (attempt_count >= 0) /* 조건 attempt_count */;
ALTER TABLE member_address
  ADD CONSTRAINT ck_member_address_postal_code CHECK ((postal_code IS NULL OR postal_code REGEXP '^[0-9]{5}$')) /* 조건 postal_code */,
  ADD CONSTRAINT ck_member_address_name_text CHECK ((address_name IS NULL OR address_name REGEXP '[^[:space:]]')) /* 조건 address_name */;
ALTER TABLE member_grade
  ADD CONSTRAINT ck_member_grade_minimum CHECK (minimum_purchase_amount >= 0) /* 조건 minimum_purchase_amount */,
  ADD CONSTRAINT ck_member_grade_months CHECK (calculation_month_count IS NULL OR calculation_month_count >= 1) /* 조건 calculation_month_count */,
  ADD CONSTRAINT ck_member_grade_rate CHECK (extra_point_rate BETWEEN 0 AND 100) /* 조건 extra_point_rate */,
  ADD CONSTRAINT ck_member_grade_name_text CHECK ((member_grade_name IS NULL OR member_grade_name REGEXP '[^[:space:]]')) /* 조건 member_grade_name */;
ALTER TABLE member_grade_history
  ADD CONSTRAINT ck_member_grade_history_period CHECK ((grade_end_at IS NULL OR grade_end_at > grade_start_at)) /* 조건 grade_end_at */;
ALTER TABLE member_status_history
  ADD CONSTRAINT ck_member_status_history_status CHECK (previous_status_code IS NULL OR previous_status_code <> changed_status_code) /* 조건 changed_status_code */,
  ADD CONSTRAINT ck_member_status_history_reason CHECK ((changed_status_code <> 'SUSPENDED' OR status_change_reason IS NOT NULL) AND (status_change_reason IS NULL OR status_change_reason REGEXP '[^[:space:]]')) /* 조건 status_change_reason */,
  ADD CONSTRAINT ck_member_status_history_no_return CHECK (previous_status_code IS NULL OR previous_status_code <> 'WITHDRAWN') /* 조건 previous_status_code */;
ALTER TABLE terms
  ADD CONSTRAINT ck_terms_version CHECK (terms_version >= 1) /* 조건 terms_version */,
  ADD CONSTRAINT ck_terms_optional CHECK (terms_type_code NOT IN ('SMS','EMAIL') OR is_required = FALSE) /* 조건 is_required */,
  ADD CONSTRAINT ck_terms_text CHECK ((terms_title IS NULL OR terms_title REGEXP '[^[:space:]]') AND (terms_content IS NULL OR terms_content REGEXP '[^[:space:]]')) /* 조건 terms_title, terms_content */;
ALTER TABLE member_terms_agreement
  ADD CONSTRAINT ck_member_terms_agreement_dates CHECK ((result_notified_at IS NULL OR result_notified_at >= agreement_changed_at) AND (reconfirmed_at IS NULL OR reconfirmed_at >= agreement_changed_at)) /* 조건 result_notified_at, reconfirmed_at */;
ALTER TABLE member_change_history
  ADD CONSTRAINT ck_member_change_history_password CHECK (changed_item_code <> 'PASSWORD' OR (previous_value IS NULL AND changed_value IS NULL)) /* 조건 previous_value, changed_value */;
ALTER TABLE login_history
  ADD CONSTRAINT ck_login_history_success_member CHECK (NOT is_success OR member_id IS NOT NULL) /* 조건 is_success */;
ALTER TABLE restock_alert
  ADD CONSTRAINT ck_restock_alert_end CHECK ((notified_at IS NULL OR canceled_at IS NULL) AND (notified_at IS NULL OR notified_at >= requested_at) AND (canceled_at IS NULL OR canceled_at >= requested_at)) /* 조건 notified_at, canceled_at */;
ALTER TABLE holiday
  ADD CONSTRAINT ck_holiday_name_text CHECK ((holiday_name IS NULL OR holiday_name REGEXP '[^[:space:]]')) /* 조건 201 */;
ALTER TABLE delivery
  ADD CONSTRAINT ck_delivery_origin CHECK ((delivery_reason_code <> 'RESEND' OR origin_delivery_id IS NOT NULL) AND (delivery_reason_code <> 'FIRST' OR origin_delivery_id IS NULL)) /* 조건 158 */,
  ADD CONSTRAINT ck_delivery_return_request CHECK ((delivery_reason_code NOT IN ('EXCHANGE','RETURN_BACK','PICKUP') OR return_request_id IS NOT NULL) AND (delivery_reason_code NOT IN ('FIRST','RESEND') OR return_request_id IS NULL)) /* 조건 159 */,
  ADD CONSTRAINT ck_delivery_status_dates CHECK ((delivery_status_code NOT IN ('IN_TRANSIT','DELIVERED','RETURNED') OR carrier_handover_at IS NOT NULL) AND (delivery_status_code <> 'DELIVERED' OR (delivery_completed_at IS NOT NULL AND delivery_completed_actor_code IS NOT NULL)) AND (delivery_status_code <> 'CANCELED' OR (delivery_canceled_at IS NOT NULL AND carrier_handover_at IS NULL))) /* 조건 160 */,
  ADD CONSTRAINT ck_delivery_date_order CHECK ((carrier_handover_at IS NULL OR carrier_handover_at >= tracking_printed_at) AND (delivery_completed_at IS NULL OR delivery_completed_at >= COALESCE(carrier_handover_at, tracking_printed_at))) /* 조건 161 */,
  ADD CONSTRAINT ck_delivery_postal_text CHECK ((postal_code IS NULL OR postal_code REGEXP '^[0-9]{5}$') AND (tracking_number IS NULL OR tracking_number REGEXP '[^[:space:]]') AND (recipient_name IS NULL OR recipient_name REGEXP '[^[:space:]]') AND (recipient_mobile_phone_number IS NULL OR recipient_mobile_phone_number REGEXP '[^[:space:]]') AND (recipient_phone_number IS NULL OR recipient_phone_number REGEXP '[^[:space:]]') AND (base_address IS NULL OR base_address REGEXP '[^[:space:]]') AND (detail_address IS NULL OR detail_address REGEXP '[^[:space:]]') AND (delivery_message IS NULL OR delivery_message REGEXP '[^[:space:]]') AND (receive_place IS NULL OR receive_place REGEXP '[^[:space:]]')) /* 조건 163 */;
ALTER TABLE carrier
  ADD CONSTRAINT ck_carrier_text CHECK ((carrier_name IS NULL OR carrier_name REGEXP '[^[:space:]]') AND (delivery_lookup_url IS NULL OR delivery_lookup_url REGEXP '[^[:space:]]')) /* 조건 172 */;
ALTER TABLE delivery_item
  ADD CONSTRAINT ck_delivery_item_quantity CHECK (delivery_quantity >= 1) /* 조건 173 */;
ALTER TABLE escrow_delivery
  ADD CONSTRAINT ck_escrow_delivery_request CHECK ((escrow_delivery_request_status_code <> 'DONE' OR (provider_delivery_key IS NOT NULL AND escrow_delivery_request_completed_at IS NOT NULL)) AND (escrow_delivery_request_status_code <> 'FAILED' OR request_failure_code IS NOT NULL) AND request_attempt_count >= 1) /* 조건 177 */;
ALTER TABLE delivery_issue
  ADD CONSTRAINT ck_delivery_issue_amount_dates CHECK ((compensation_claim_amount IS NULL OR compensation_claim_amount >= 0) AND (compensation_received_amount IS NULL OR compensation_received_amount >= 0) AND (compensation_received_amount IS NULL OR compensation_claimed_at IS NOT NULL) AND (issue_resolved_at IS NULL OR issue_resolved_at >= issue_found_at)) /* 조건 179 */;
ALTER TABLE delivery_archive
  ADD CONSTRAINT ck_delivery_archive_postal_code CHECK ((postal_code IS NULL OR postal_code REGEXP '^[0-9]{5}$')) /* 조건 163 */;
ALTER TABLE return_request
  ADD CONSTRAINT ck_return_request_status_dates CHECK ((return_request_status_code NOT IN ('ARRIVED','INSPECTED','COMPLETED') OR return_arrived_at IS NOT NULL) AND (return_request_status_code <> 'REVOKED' OR return_request_revoked_at IS NOT NULL) AND (return_request_status_code <> 'COMPLETED' OR return_completed_at IS NOT NULL)) /* 조건 185 */,
  ADD CONSTRAINT ck_return_request_fees CHECK (return_delivery_fee_amount >= 0 AND exchange_round_trip_delivery_fee_amount >= 0 AND (responsibility_code <> 'SELLER' OR (return_delivery_fee_amount = 0 AND exchange_round_trip_delivery_fee_amount = 0)) AND (return_request_type_code <> 'RETURN' OR exchange_round_trip_delivery_fee_amount = 0)) /* 조건 186 */,
  ADD CONSTRAINT ck_return_request_responsibility CHECK (responsibility_code IN ('SELLER','CUSTOMER')) /* 조건 204 */,
  ADD CONSTRAINT ck_return_request_pickup_postal_code CHECK ((pickup_postal_code IS NULL OR pickup_postal_code REGEXP '^[0-9]{5}$')) /* 조건 163 */;
ALTER TABLE return_item
  ADD CONSTRAINT ck_return_item_inspection CHECK (return_request_quantity >= 1 AND (inspection_pass_quantity IS NULL OR inspection_pass_quantity BETWEEN 0 AND return_request_quantity) AND (COALESCE(inspection_result_code, '') <> 'PASS' OR COALESCE(inspection_pass_quantity, -1) = return_request_quantity) AND (COALESCE(inspection_result_code, '') <> 'REJECT' OR COALESCE(inspection_pass_quantity, -1) = 0) AND (inspection_result_code IS NULL) = (inspected_at IS NULL) AND (inspection_result_code IS NULL) = (inspection_worker_id IS NULL)) /* 조건 193 */;
ALTER TABLE return_request_status_history
  ADD CONSTRAINT ck_return_request_status_history_status_actor CHECK ((previous_status_code IS NULL OR previous_status_code <> changed_status_code) AND (change_actor_code = 'ADMIN') = (worker_id IS NOT NULL)) /* 조건 197 */;
ALTER TABLE extra_delivery_fee_area
  ADD CONSTRAINT ck_extra_delivery_fee_area_range CHECK (start_postal_code REGEXP '^[0-9]{5}$' AND end_postal_code REGEXP '^[0-9]{5}$' AND start_postal_code <= end_postal_code AND extra_delivery_fee_amount >= 1 AND (area_end_at IS NULL OR area_end_at > area_start_at)) /* 조건 199 */;
ALTER TABLE product
  ADD CONSTRAINT ck_product_year_month CHECK (manufacture_year_month IS NULL OR manufacture_year_month REGEXP '^[0-9]{4}(0[1-9]|1[0-2])$') /* 조건 manufacture_year_month */,
  ADD CONSTRAINT ck_product_sale_start CHECK (sale_status_code = 'READY' OR sale_start_at IS NOT NULL) /* 조건 sale_start_at */,
  ADD CONSTRAINT ck_product_sale_end CHECK (sale_end_at IS NULL OR (sale_start_at IS NOT NULL AND sale_end_at > sale_start_at)) /* 조건 sale_end_at */,
  ADD CONSTRAINT ck_product_code CHECK (REGEXP_LIKE(product_code, '^[A-Z0-9]+$', 'c')) /* 조건 product_code */,
  ADD CONSTRAINT ck_product_text CHECK ((product_code IS NULL OR product_code REGEXP '[^[:space:]]') AND (product_name IS NULL OR product_name REGEXP '[^[:space:]]') AND (manufacture_company_name IS NULL OR manufacture_company_name REGEXP '[^[:space:]]') AND (importer_name IS NULL OR importer_name REGEXP '[^[:space:]]') AND (washing_method_content IS NULL OR washing_method_content REGEXP '[^[:space:]]')) /* 조건 필수 문자 컬럼 */,
  ADD CONSTRAINT ck_product_max_purchase CHECK (max_purchase_quantity IS NULL OR max_purchase_quantity >= 1) /* 조건 max_purchase_quantity */,
  ADD CONSTRAINT ck_product_notice CHECK (sale_status_code = 'READY' OR (notice_type_code IS NOT NULL AND manufacture_company_name IS NOT NULL AND manufacture_country_code IS NOT NULL AND (notice_type_code = 'ETC' OR washing_method_content IS NOT NULL) AND (notice_type_code <> 'CLOTHING' OR manufacture_year_month IS NOT NULL))) /* 조건 상품정보고시 */,
  ADD CONSTRAINT ck_product_importer CHECK ((manufacture_country_code IS NOT NULL AND manufacture_country_code <> 'KR') = (importer_name IS NOT NULL)) /* 조건 importer_name */;
ALTER TABLE product_variant
  ADD CONSTRAINT ck_product_variant_stock CHECK (stock_quantity >= 0 AND reserved_quantity >= 0 AND held_quantity >= 0 AND (stock_alert_quantity IS NULL OR stock_alert_quantity >= 0) AND held_quantity <= stock_quantity) /* 조건 239 */;
ALTER TABLE product_image
  ADD CONSTRAINT ck_product_image_sequence CHECK (image_sequence >= 1) /* 조건 image_sequence */;
ALTER TABLE product_measurement
  ADD CONSTRAINT ck_product_measurement_length CHECK (measurement_length > 0) /* 조건 measurement_length */;
ALTER TABLE product_material
  ADD CONSTRAINT ck_product_material_rate CHECK (material_rate BETWEEN 1 AND 100) /* 조건 material_rate */;
ALTER TABLE product_price_history
  ADD CONSTRAINT ck_product_price_history_normal_price CHECK (normal_price > 0) /* 조건 normal_price */,
  ADD CONSTRAINT ck_product_price_history_discount CHECK ((discount_method_code = 'NONE' AND discount_rate IS NULL AND discount_price IS NULL) OR (discount_method_code = 'RATE' AND discount_rate IS NOT NULL AND discount_rate BETWEEN 1 AND 99 AND discount_price IS NULL) OR (discount_method_code = 'PRICE' AND discount_price IS NOT NULL AND discount_price < normal_price AND discount_rate IS NULL)) /* 조건 discount_method_code·discount_rate·discount_price */,
  ADD CONSTRAINT ck_product_price_history_period CHECK ((price_end_at IS NULL OR price_end_at > price_start_at)) /* 조건 price_end_at */;
ALTER TABLE sale_status_history
  ADD CONSTRAINT ck_sale_status_history_status CHECK (previous_sale_status_code IS NULL OR previous_sale_status_code <> changed_sale_status_code) /* 조건 changed_sale_status_code */;
ALTER TABLE stock_change_history
  ADD CONSTRAINT ck_stock_change_history_sign CHECK (NOT (stock_change_quantity = 0 AND held_change_quantity = 0) AND CASE stock_change_reason_code WHEN 'IN' THEN stock_change_quantity > 0 AND held_change_quantity = 0 WHEN 'OUT_CNCL' THEN stock_change_quantity > 0 AND held_change_quantity = 0 WHEN 'OUT' THEN stock_change_quantity < 0 AND held_change_quantity = 0 WHEN 'RTN' THEN stock_change_quantity > 0 AND held_change_quantity = stock_change_quantity WHEN 'RTN_OK' THEN stock_change_quantity = 0 AND held_change_quantity < 0 WHEN 'DFCT' THEN stock_change_quantity = 0 AND held_change_quantity > 0 WHEN 'RTN_BACK' THEN stock_change_quantity < 0 AND held_change_quantity = stock_change_quantity WHEN 'DISP' THEN stock_change_quantity < 0 AND held_change_quantity = stock_change_quantity ELSE TRUE END) /* 조건 242 */;
ALTER TABLE display_group
  ADD CONSTRAINT ck_display_group_period CHECK ((display_end_at IS NULL OR display_end_at > display_start_at)) /* 조건 display_end_at */,
  ADD CONSTRAINT ck_display_group_category_period CHECK (display_type_code <> 'CAT' OR (display_start_at IS NULL AND display_end_at IS NULL)) /* 조건 display_type_code·기간 */;
ALTER TABLE product_link
  ADD CONSTRAINT ck_product_link_not_self CHECK (product_id <> linked_product_id) /* 조건 246 */;
ALTER TABLE product_notice
  ADD CONSTRAINT ck_product_notice_content_text CHECK ((notice_content IS NULL OR notice_content REGEXP '[^[:space:]]')) /* 조건 notice_content */;
ALTER TABLE common_notice
  ADD CONSTRAINT ck_common_notice_one_row CHECK (common_notice_id = 1) /* 조건 common_notice_id */;
