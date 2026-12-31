"""6. 데이터 모델 검토(자료 56쪽): 요구사항 추적표 + ER 모델 질적 특성 7가지(자료 6쪽) 자체 검토(D240).
요구사항 글은 설계_기록.md의 요구사항정의 표에서 읽는다. 담는 곳(표·칸)은 아래 TRACE에 적고, 프로그램이 지금 설계에 그 표·칸이 있는지 확인한다.
실행: python3 docs/generator/model_review.py   결과: docs/reviews/모델_검토.md
"""
import importlib, os, re
from collections import defaultdict

HERE = os.path.dirname(os.path.abspath(__file__)); DOCS = os.path.dirname(HERE)
AREAS = ["common", "customer", "product", "order", "payment", "delivery", "admin"]
TB, AREA = {}, {}
for a in AREAS:
    for t in importlib.import_module(a + "_tables").T: TB[t["name"]], AREA[t["name"]] = t, a
COLS = {n: [c[1] for c in t["cols"]] for n, t in TB.items()}
REC = open(os.path.join(DOCS, "design", "설계_기록.md"), encoding="utf-8").read()
REQ = {}
for m in re.finditer(r"^\| ((?:PRD|CUS|ORD|PAY|DLV|RFD|ADM|INV)-\d+) \| ([^|]+) \| ([^|]+) \|", REC, re.M):
    REQ.setdefault(m[1], (m[2].strip(), m[3].strip()))

# 요구사항 → (결과, 담는 곳, 메모). 결과: ✅ 담음 / ⏸ 다른 영역(보류·미설계) / ⚠ 빈 곳
# 담는 곳: "표" 또는 "표.칸". 조건 번호는 메모에
TRACE = {
 "PRD-01": ("✅", "product product_image product_measurement product_material product_notice common_notice", "공통 품질보증·A/S는 공통고시(D38)"),
 "PRD-02": ("✅", "product_variant.color_code product_variant.size_code product_variant.product_variant_code product_variant.stock_quantity", ""),
 "PRD-03": ("✅", "product.sale_status_code product.sale_start_at sale_status_history", "오픈 일시가 되면 자동 판매중은 애플리케이션"),
 "PRD-04": ("✅", "product_price_history.discount_method_code product_price_history.discount_rate product_price_history.discount_price", ""),
 "PRD-12": ("✅", "product_link.linked_product_id product_link.product_link_type_code product_link.link_sequence", "조건 246·247"),
 "PRD-05": ("✅", "display_group.parent_display_group_id display_product.display_sequence", ""),
 "PRD-06": ("✅", "stock_change_history.stock_change_reason_code stock_change_history.order_id", "INV-03으로 옮김"),
 "PRD-07": ("✅", "product.sale_start_at product_price_history stock_change_history", "인기 = 30일 판매량은 계산"),
 "PRD-08": ("✅", "product_price_history product_variant.stock_quantity", "할인율·품절은 계산"),
 "PRD-09": ("✅", "product_like wishlist", ""),
 "PRD-10": ("✅", "restock_alert.notified_at", "알림 발송은 알림 영역"),
 "PRD-11": ("⏸", "", "문의 영역(D19)"),
 "CUS-01": ("✅", "member member_login.login_method_code member_password", ""),
 "CUS-02": ("✅", "member.mobile_phone_hash member_verification", "한 번호 한 계정 = UK"),
 "CUS-03": ("✅", "member member_change_history", ""),
 "CUS-04": ("✅", "member_address.is_default", "10개는 애플리케이션"),
 "CUS-05": ("✅", "terms.terms_version member_terms_agreement.is_agreed", ""),
 "CUS-06": ("✅", "member_grade.extra_point_rate member_grade_history", "등급 종류·기준 금액은 운영자가 정함(미정)"),
 "CUS-07": ("✅", "member.member_status_code member_status_history.status_change_reason", ""),
 "CUS-08": ("✅", "member.withdrawn_at member.personal_data_removed_at order_archive", "D75·D231"),
 "CUS-09": ("✅", "product_like wishlist restock_alert", ""),
 "CUS-10": ("✅", "login_history.ip_address", "보관 기간 3개월 제안, 미확정"),
 "ORD-01": ("✅", "cart.guest_token_hash cart_item.cart_quantity", ""),
 "ORD-02": ("✅", "cart.member_id cart_item", "합치기는 애플리케이션"),
 "ORD-03": ("✅", "orders order_item", ""),
 "ORD-04": ("✅", "order_address.delivery_message guest_order.orderer_name member.member_name", "회원 주문자는 회원 표(D227)"),
 "ORD-05": ("✅", "orders.used_point_amount orders.coupon_discount_total_amount order_item.expected_member_point_amount", "쿠폰·적립금 내역은 포인트·이벤트 영역(보류)"),
 "ORD-06": ("✅", "product_variant.reserved_quantity orders.payment_expires_at", "재고는 INV-01·02"),
 "ORD-07": ("✅", "orders.order_number guest_order.guest_password_hash guest_order.guest_lookup_failure_count", "D230"),
 "ORD-08": ("✅", "order_item.origin_order_item_id refund payment_cancel order_address", "출고 전 배송지 변경(D92)"),
 "ORD-09": ("✅", "order_item.order_item_status_code order_policy.auto_confirm_day_count", "조건 39"),
 "ORD-10": ("✅", "order_item_status_history.change_actor_code order_item_status_history.worker_id", "조건 34·64"),
 "ORD-11": ("✅", "orders.order_source_code order_item", "장바구니를 거치지 않는 주문. DIRECT면 결제 뒤 장바구니를 지우지 않음(D260)"),
 "ORD-12": ("✅", "product.max_purchase_quantity product.sale_end_at product_variant.stock_quantity", "재확인은 애플리케이션"),
 "ORD-13": ("✅", "orders.order_request_key", "UK"),
 "ORD-14": ("✅", "order_terms_agreement", "조건 31"),
 "ORD-15": ("✅", "order_item_status_history.change_reason_code order_memo", ""),
 "ORD-16": ("✅", "order_archive.retention_until_date orders.personal_data_removed_at", "열람 기록은 ADM-01"),
 "PAY-01": ("✅", "orders.payment_expires_at payment_cancel", "조건 55"),
 "PAY-02": ("✅", "payment.payment_method_code payment_card payment_virtual_account payment_easy", "전액 적립금이면 결제수납을 만들지 않음"),
 "PAY-03": ("✅", "payment payment_collection", "성공은 수납마다 하나(조건 87)"),
 "PAY-04": ("✅", "payment.requested_payment_amount payment.approved_payment_amount", ""),
 "PAY-05": ("✅", "payment.payment_request_key payment_provider_notification.notification_key", ""),
 "PAY-06": ("✅", "payment_provider_request.provider_request_result_code payment_provider_request.provider_request_type_code", "응답 없음 → 재조회로 확정(조건 233, D242)"),
 "PAY-07": ("✅", "payment_policy.payment_limit_minute_count payment_policy.deposit_limit_minute_count", ""),
 "PAY-08": ("✅", "payment_virtual_account.deposit_expires_at payment_virtual_account.deposited_at", ""),
 "PAY-09": ("✅", "payment.is_escrow", ""),
 "PAY-10": ("✅", "payment.sales_slip_url", "발송은 알림 영역"),
 "PAY-11": ("✅", "payment_cancel.cancel_amount payment_cancel.cancel_attempt_count payment.is_partial_cancelable", ""),
 "PAY-12": ("✅", "cash_receipt.cash_receipt_purpose_code cash_receipt.cash_receipt_issue_type_code", "보강 제안(간편결제의 실제 수단)은 금액 칸(카드 card_paid_amount, 충전식 easy_payment_paid_amount, 적립식 easy_payment_discount_amount)으로 이미 담김(D246). 머니가 현금영수증 대상인지는 미확인"),
 "PAY-13": ("✅", "payment_hold.hold_reason_content payment_hold.hold_released_at", "보류 중 출고 금지는 애플리케이션"),
 "PAY-14": ("✅", "payment.provider_payment_key payment_card.card_approval_number", ""),
 "PAY-15": ("✅", "payment_archive payment_card.masked_card_number", "CVC·카드번호 전체는 저장 안 함"),
 "DLV-01": ("✅", "payment.payment_approved_at holiday payment_hold", "3영업일 기한은 계산"),
 "DLV-02": ("✅", "delivery_item.delivery_quantity", "조건 174"),
 "DLV-03": ("✅", "delivery.tracking_number delivery.delivery_canceled_at", ""),
 "DLV-04": ("✅", "delivery.recipient_name delivery.base_address", "D160"),
 "DLV-05": ("✅", "delivery.carrier_handover_at", ""),
 "DLV-06": ("✅", "carrier.delivery_lookup_url delivery.delivery_status_code", ""),
 "DLV-07": ("✅", "delivery.delivery_completed_at delivery.delivery_completed_actor_code order_item_status_history", "택배 조회 자동은 보류(D291), 칸은 있음"),
 "DLV-08": ("✅", "delivery_issue.issue_type_code delivery_issue.responsibility_code delivery_issue.handling_method_code", ""),
 "DLV-09": ("✅", "delivery.delivery_reason_code delivery.origin_delivery_id", ""),
 "DLV-10": ("⏸", "", "알림 영역(미설계), 환급은 환불"),
 "DLV-11": ("✅", "delivery_fee_policy orders.delivery_fee_amount", ""),
 "DLV-12": ("✅", "extra_delivery_fee_area orders.extra_delivery_fee_amount", ""),
 "DLV-13": ("✅", "carrier.is_used carrier.provider_carrier_code", ""),
 "DLV-14": ("✅", "escrow_delivery payment.escrow_status_code", ""),
 "DLV-15": ("✅", "delivery_archive", "D235"),
 "DLV-16": ("✅", "delivery_issue.responsibility_code refund", "조건 182"),
 "DLV-17": ("✅", "delivery_issue.compensation_claimed_at delivery_issue.compensation_received_amount", "조건 180"),
 "DLV-18": ("✅", "delivery_issue.carrier_check_content", "조건 181"),
 "DLV-19": ("✅", "delivery.receive_place", ""),
 "RFD-01": ("✅", "refund.refund_account_number payment_cancel.virtual_account_refund_status_code", ""),
 "RFD-02": ("✅", "return_request.return_reason_code return_item.return_request_quantity return_policy.change_of_mind_return_day_count", "조건 187"),
 "RFD-03": ("✅", "return_image", ""),
 "RFD-04": ("✅", "return_request.return_request_revoked_at", "조건 188"),
 "RFD-05": ("✅", "delivery.delivery_reason_code return_request.return_arrived_at", ""),
 "RFD-06": ("✅", "return_item.inspection_result_code return_item.inspection_reject_reason_content", ""),
 "RFD-07": ("✅", "refund_item.refund_item_amount refund.return_delivery_fee_deduction_amount refund.initial_delivery_fee_deduction_amount", ""),
 "RFD-08": ("✅", "refund.refund_due_at holiday", "조건 192"),
 "RFD-09": ("✅", "refund.delay_compensation_amount", ""),
 "RFD-10": ("✅", "payment_cancel.refund_id", ""),
 "RFD-11": ("⏸", "order_item.point_discount_amount", "되돌릴 적립금은 주문상품에서 계산, 적립금 처리는 포인트 영역(보류)"),
 "RFD-12": ("⏸", "order_item.coupon_discount_amount", "쿠폰 되돌림은 이벤트 영역(보류)"),
 "RFD-13": ("✅", "return_item.exchange_product_variant_id payment_collection.collection_reason_code delivery_item.sent_product_variant_id", ""),
 "RFD-14": ("✅", "stock_change_history.held_change_quantity", "INV-09로 옮김"),
 "RFD-15": ("✅", "return_request_status_history.change_actor_code", "조건 189"),
 "RFD-16": ("✅", "refund.refund_account_number", "조건 151"),
 "RFD-17": ("✅", "payment.is_escrow", "조건 190"),
 "RFD-18": ("✅", "return_policy.return_delivery_fee_amount", "안내 글은 화면"),
 "INV-01": ("✅", "product_variant.reserved_quantity order_item.order_quantity", "조건 240"),
 "INV-02": ("✅", "product_variant.reserved_quantity product_variant.stock_quantity stock_change_history.stock_change_reason_code delivery", "출고 OUT·송장취소 OUT_CNCL"),
 "INV-03": ("✅", "stock_change_history.stock_change_quantity stock_change_history.held_change_quantity stock_change_history.stock_change_reason_code", "정기 점검(D30, D253)"),
 "INV-04": ("✅", "product_variant.held_quantity", ""),
 "INV-05": ("✅", "product_variant.stock_quantity product_variant.reserved_quantity product_variant.held_quantity", "품절은 계산(D256)"),
 "INV-06": ("✅", "product_variant.stock_alert_quantity", "알림 발송은 알림 영역"),
 "INV-07": ("✅", "order_item.order_item_status_code order_item_status_history", "BACKORDERED(D257), 조건 241"),
 "INV-08": ("✅", "return_item.exchange_product_variant_id delivery_item.sent_product_variant_id", ""),
 "INV-09": ("✅", "stock_change_history.held_change_quantity return_item.inspection_pass_quantity", "검수합격 RTN_OK"),
 "ADM-01": ("✅", "admin_access_log.view_reason admin_access_log.data_subject_type_code", "조건 262, ADM-08 안"),
 "ADM-02": ("✅", "admin.admin_login_identifier", "uk_admin_login_identifier"),
 "ADM-03": ("✅", "admin_role_assignment admin_role admin_role_permission admin_permission", "D275, D316, 조건 255·281"),
 "ADM-04": ("✅", "admin_permission_change_history", "조건 257·258·259"),
 "ADM-05": ("✅", "admin.login_failure_count admin.locked_until_at", "조건 252"),
 "ADM-06": ("✅", "admin.two_factor_secret", "허용 IP는 서버 설정(D276)"),
 "ADM-07": ("✅", "admin_access_log.admin_task_code", "30분 자동 로그아웃은 앱(조건 252), LOGOUT은 기록"),
 "ADM-08": ("✅", "admin_access_log", "조건 260~263, D273·D274"),
 "ADM-09": ("✅", "admin.admin_status_code admin.personal_data_removed_at", "조건 251·253"),
 "ADM-10": ("✅", "admin_permission_change_history.worker_id order_item_status_history.worker_id", "D280, 조건 264"),
 # 결제 보강 제안(Q76 무렵, PAY-16만 D219로 정함). 나머지는 답을 받지 못한 채 대기
 "PAY-17": ("✅", "code.is_used code.sort_sequence", "결제수단 표는 두지 않고 코드 사전 PAY_METHOD로 끄기·순서(D243). 안내 문구는 화면 글"), "PAY-18": ("✅", "payment_provider_merchant.provider_merchant_code payment_provider_merchant.merchant_end_at payment.payment_provider_merchant_id", "D244. 비밀키는 .env"),
 "PAY-19": ("✅", "payment_provider_request", "D242"), "PAY-21": ("✅", "payment.payment_ip_address payment_hold.hold_reason_content", "D245. 보류 사유 코드는 두지 않음(실무 3곳에 없음)"),
}
INFRA = {"code_group", "code"}  # 코드 사전: 모든 코드 칸이 쓰는 기반(D49 등)

# ── 1. 추적표 확인 ──
bad, used = [], defaultdict(list)
for r, (st, where, note) in TRACE.items():
    if r not in REQ: bad.append(f"{r}: 요구사항정의 표에 없음")
    for w in where.split():
        t, _, c = w.partition(".")
        if t not in TB: bad.append(f"{r}: 표 {t} 없음"); continue
        if c and c not in COLS[t]: bad.append(f"{r}: 칸 {w} 없음"); continue
        used[t].append(r)
miss = [r for r in REQ if r not in TRACE]
orphan = [t for t in TB if t not in used and t not in INFRA]

# ── 2. ER 질적 특성 7가지(자료 6쪽) ──
SYSC = {"created_at", "created_by", "updated_at", "updated_by"}
# 자명성: 표 설명·칸 한글 이름·칸 설명이 있는지
no_desc = [f"{n}.{c[1]}" for n, t in TB.items() for c in t["cols"] if not c[0].strip() or not c[7].strip()]
# 표현성: 같은 물리 이름이면 같은 한글 이름인지
kor = defaultdict(set)
for n, t in TB.items():
    for c in t["cols"]:
        if c[1] not in SYSC: kor[c[1]].add(c[0])
diff_kor = {p: sorted(k) for p, k in kor.items() if len(k) > 1}
# 반대로: 같은 한글 이름인데 물리 이름이 다른 것
phys = defaultdict(set)
for n, t in TB.items():
    for c in t["cols"]: phys[c[0]].add(c[1])
diff_phys = {k: sorted(p) for k, p in phys.items() if len(p) > 1}
# 최소성: 여러 표에 같은 칸(키·시스템 칸 제외) → 복사(스냅숏)인지
dup = defaultdict(list)
for n, t in TB.items():
    for c in t["cols"]:
        if c[1] not in SYSC and "PK" not in c[2] and "FK" not in c[2] and not c[1].endswith(("_code", "_at", "_id")) and c[1] not in ("is_used", "sort_sequence", "worker_id"):
            dup[c[1]].append(n)
dup = {k: v for k, v in dup.items() if len(v) > 1}
# 확장성: 기준 값을 표로 둔 것(시작 일시로 새 줄)과 코드 사전
policies = [n for n, t in TB.items() if any(c[1] == "policy_start_at" for c in t["cols"])]
codecols = sum(1 for t in TB.values() for c in t["cols"] if (c[6] or "").startswith("code("))
# 가독성: 칸이 많은 표
wide = sorted(((len(COLS[n]), n) for n in TB), reverse=True)[:6]

cnt = defaultdict(int)
for st, _, _ in TRACE.values(): cnt[st] += 1
out = ["# 데이터 모델 검토 (D240)", "",
       "자료 56쪽의 검토 방법 중 **자체 검토(체크리스트)**와 **산출물 검토(요구사항 추적표)**를 했다. 동료 검토·이해 관계자 리뷰는 하지 않았다.",
       "체크리스트는 자료 6쪽 'ER 모델의 질적 특성' 7가지. 생성기 `docs/generator/model_review.py`.", "",
       "## 1. 요구사항 추적표", "",
       f"요구사항 {len(REQ)}개 (설계_기록.md 요구사항정의 표와 결제 보강 제안 표). ✅ 담음 {cnt['✅']} · ⏸ 다른 영역 {cnt['⏸']} · ⚠ 빈 곳 {cnt['⚠']} · ❔ 제안 답 대기 {cnt['❔']}. 추적표에 없는 요구사항 {len(miss)}개. 코드 사전(code_group·code)은 모든 코드 칸의 기반이라 요구사항에 묶지 않음.", "",
       "| 요구사항 | 누가 | 내용 | 결과 | 담는 곳 | 메모 |", "|---|---|---|---|---|---|"]
for r in REQ:
    st, where, note = TRACE.get(r, ("?", "", "추적표에 없음"))
    out.append(f"| {r} | {REQ[r][0]} | {REQ[r][1][:60]} | {st} | {', '.join(where.split())} | {note} |")
out += ["", f"이름 확인: {'모두 지금 설계에 있음' if not bad else '없는 이름 ' + str(len(bad)) + '개'}", *[f"- {b}" for b in bad], "",
        f"**어느 요구사항도 가리키지 않는 표 {len(orphan)}개:** {', '.join(orphan) or '없음'}", "",
        "## 2. ER 모델의 질적 특성 7가지 (자료 6쪽)", "",
        "| 특성 | 자료의 뜻 | 점검한 것 | 결과 |", "|---|---|---|---|",
        f"| 완전성 | 모든 업무 요구사항을 표현 | 위 추적표 | ⚠ {cnt['⚠']}개(PAY-06), 다른 영역 {cnt['⏸']}개, 제안 답 대기 {cnt['❔']}개 |",
        "| 정확성 | 규칙에 맞게 정확히 | design_audit.py(FK·조건 번호·코드·글 속 이름 등 8가지), CRUD 표 | 문제 0 (D233~D236) |",
        f"| 최소성 | 불필요한 중복이 없어야 | 여러 표에 같은 칸 {len(dup)}개 | 아래 표: 대부분 '그때 값' 복사(D88·D160) |",
        f"| 자명성 | 의미를 명확히 설명 | 표 설명·칸 한글 이름·칸 설명이 빈 곳 | {len(no_desc)}개 |",
        f"| 확장성 | 범위 확대·변경이 어렵지 않게 | 시작 일시로 새 줄을 쌓는 기준 표 {len(policies)}개, 코드 사전을 쓰는 칸 {codecols}개 | 결제수단·결제대행사는 코드뿐(PAY-17·18 대기) |",
        f"| 표현성 | 표준 용어 사용 | 같은 영문 칸인데 한글 이름이 다른 것 {len(diff_kor)}개, 같은 한글인데 영문이 다른 것 {len(diff_phys)}개 | 아래 표 |",
        f"| 가독성 | 읽기 쉽게 | 관계도 PDF 4개, 핵심·파생 PDF. 칸이 많은 표 | {', '.join(f'{n} {k}칸' for k, n in wide[:3])} |", "",
        "### 최소성: 여러 표에 같은 칸", "", "| 칸 | 표 |", "|---|---|"]
out += [f"| {k} | {', '.join(v)} |" for k, v in sorted(dup.items())]
out += ["", "### 표현성: 같은 영문 칸, 다른 한글 이름", "", "| 영문 | 한글 이름들 |", "|---|---|"]
out += [f"| {k} | {' / '.join(v)} |" for k, v in sorted(diff_kor.items())] or ["| 없음 | |"]
out += ["", "### 표현성: 같은 한글 이름, 다른 영문", "", "| 한글 | 영문들 |", "|---|---|"]
out += [f"| {k} | {' / '.join(v)} |" for k, v in sorted(diff_phys.items())] or ["| 없음 | |"]
out += ["", "### 자명성: 설명이 빈 칸", "", ", ".join(no_desc) or "없음", ""]
P = os.path.join(DOCS, "reviews", "모델_검토.md"); open(P, "w").write("\n".join(out) + "\n")
print(f"요구사항 {len(REQ)}: ✅{cnt['✅']} ⏸{cnt['⏸']} ⚠{cnt['⚠']} ❔{cnt['❔']}, 추적표에 없음 {miss}, 없는 이름 {bad}")
print("요구사항이 안 가리키는 표:", orphan)
print("설명 빈 칸:", len(no_desc), "| 같은 영문 다른 한글:", len(diff_kor), "| 같은 한글 다른 영문:", len(diff_phys), "| 여러 표 같은 칸:", len(dup))
for k, v in sorted(diff_kor.items()): print("  영문", k, v)
for k, v in sorted(diff_phys.items()): print("  한글", k, v)
print("→", P)
