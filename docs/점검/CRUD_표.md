# CRUD 표 (D234)

장면마다 각 테이블에 하는 일: C 만듦 · R 읽음 · U 고침 · D 지움 · X 개인정보 칸 비움. 칸마다 근거는 아래 '근거' 절에 있다.
생성기: `docs/generator/crud_matrix.py`. 근거가 없는 칸은 '출처 없음(Claude 생각)'.

## 1. 자동 점검 결과

### 개인정보가 끝까지 남는 칸 (어느 장면에서도 비우지 않음)

| 테이블 | 길 | 남는 칸 |
|---|---|---|
| delivery | 탈퇴·철회 | delivery_cancel_reason_content |
| delivery | 탈퇴 안 함 | delivery_cancel_reason_content |

### 비우는 규칙은 있으나 '언제'가 장면에 매여 있지 않은 칸 (order_memo)

| 테이블 | 길 | 칸 |
|---|---|---|
| (없음) | | |

### 만드는 장면이 없는 테이블 (관리자가 미리 등록하는 기준 표는 정상)

code_group, code, holiday, member_grade, terms, member_change_history, product_like, wishlist, restock_alert, product, product_variant, product_image, product_measurement, product_material, product_price_history, sale_status_history, display_group, display_product, product_link, product_notice, common_notice, order_memo, order_policy, payment_policy, payment_provider_merchant, payment_hold, carrier, delivery_fee_policy, extra_delivery_fee_area, return_policy, admin, admin_role, admin_permission, admin_role_permission, admin_permission_change_history, admin_access_log, admin_role_assignment

## 2. CRUD 표

### common

| 테이블 | S7 출고·배송 | S8 구매확정 | S9 반품 | S10 교환 | S11 비회원 조회·이어붙이기 |
|---|---|---|---|---|---|
| holiday | R |  |  |  |  |

장면에 나오지 않는 표: code_group, code

### customer

| 테이블 | S1 가입 | S2 로그인 | S3 장바구니 | S4 주문(회원·비회원) | S5 결제·입금 | S6 미결제 기한 취소 |
|---|---|---|---|---|---|---|
| member | C | U |  | R |  |  |
| member_login | C | R |  |  |  |  |
| member_password | C | RU |  |  |  |  |
| member_verification | CU |  |  |  |  |  |
| member_address | C |  |  | R |  |  |
| member_grade | R |  |  |  |  |  |
| member_grade_history | C |  |  |  |  |  |
| member_status_history | C |  |  |  |  |  |
| terms | R |  |  |  |  |  |
| member_terms_agreement | C |  |  |  |  |  |
| login_history |  | C |  |  |  |  |

| 테이블 | P1 정기 정리(기간 지난 것) | W1 탈퇴(즉시) | W2 주문이 끝나 분리보관(탈퇴·철회) | W3 분리보관 기한 뒤 | N1 주문이 끝나고 5년(탈퇴 안 함) |
|---|---|---|---|---|---|
| member | X | U | X |  |  |
| member_login |  | D |  |  |  |
| member_password |  | D |  |  |  |
| member_verification | D | D |  |  |  |
| member_address |  | D |  |  |  |
| member_status_history |  | C |  |  |  |
| member_change_history |  | X |  |  |  |
| login_history | D |  |  |  |  |
| product_like |  | D |  |  |  |
| wishlist |  | D |  |  |  |
| restock_alert |  | D |  |  |  |

### product

| 테이블 | S1 가입 | S2 로그인 | S3 장바구니 | S4 주문(회원·비회원) | S5 결제·입금 | S6 미결제 기한 취소 |
|---|---|---|---|---|---|---|
| product_variant |  |  | R | RU |  | U |
| product_price_history |  |  |  | R |  |  |

| 테이블 | S7 출고·배송 | S8 구매확정 | S9 반품 | S10 교환 | S11 비회원 조회·이어붙이기 |
|---|---|---|---|---|---|
| product_variant | U |  | U | U |  |
| stock_change_history | C |  | C | C |  |

장면에 나오지 않는 표: product, product_image, product_measurement, product_material, sale_status_history, display_group, display_product, product_link, product_notice, common_notice

### order

| 테이블 | S1 가입 | S2 로그인 | S3 장바구니 | S4 주문(회원·비회원) | S5 결제·입금 | S6 미결제 기한 취소 |
|---|---|---|---|---|---|---|
| cart |  |  | CU |  |  |  |
| cart_item |  |  | CUD | D |  |  |
| orders |  |  |  | C |  |  |
| order_item |  |  |  | C | U | U |
| order_item_status_history |  |  |  | C | C | C |
| order_address |  |  |  | C |  |  |
| order_terms_agreement |  |  |  | C |  |  |
| order_policy |  |  |  | R |  |  |
| guest_order |  |  |  | C |  |  |

| 테이블 | S7 출고·배송 | S8 구매확정 | S9 반품 | S10 교환 | S11 비회원 조회·이어붙이기 |
|---|---|---|---|---|---|
| orders |  |  |  |  | U |
| order_item | U | U | U | U |  |
| order_item_status_history | C | C |  |  |  |
| order_address | R |  |  |  |  |
| order_policy |  | R |  |  |  |
| guest_order |  |  |  |  | RUD |

| 테이블 | P1 정기 정리(기간 지난 것) | W1 탈퇴(즉시) | W2 주문이 끝나 분리보관(탈퇴·철회) | W3 분리보관 기한 뒤 | N1 주문이 끝나고 5년(탈퇴 안 함) |
|---|---|---|---|---|---|
| cart | D | D |  |  |  |
| orders |  |  | U |  | U |
| order_item_status_history |  |  | X |  | X |
| order_address |  |  | D |  | D |
| order_terms_agreement |  |  | U |  |  |
| order_memo |  |  | X |  | X |
| order_archive |  |  | C | D |  |
| guest_order |  |  | D |  | D |

### payment

| 테이블 | S1 가입 | S2 로그인 | S3 장바구니 | S4 주문(회원·비회원) | S5 결제·입금 | S6 미결제 기한 취소 |
|---|---|---|---|---|---|---|
| payment_collection |  |  |  | C | U | U |
| payment |  |  |  | C | U | U |
| payment_policy |  |  |  | R |  |  |
| payment_provider_merchant |  |  |  |  | R |  |
| payment_card |  |  |  |  | C |  |
| payment_virtual_account |  |  |  |  | CU |  |
| payment_easy |  |  |  |  | C |  |
| payment_provider_notification |  |  |  |  | C |  |
| payment_provider_request |  |  |  |  | C |  |
| cash_receipt |  |  |  |  | C |  |

| 테이블 | S7 출고·배송 | S8 구매확정 | S9 반품 | S10 교환 | S11 비회원 조회·이어붙이기 |
|---|---|---|---|---|---|
| payment_collection |  |  |  | C |  |
| refund |  |  | C |  |  |
| refund_item |  |  | C |  |  |
| payment_cancel |  |  | C |  |  |
| payment_provider_request |  |  | C |  |  |

| 테이블 | P1 정기 정리(기간 지난 것) | W1 탈퇴(즉시) | W2 주문이 끝나 분리보관(탈퇴·철회) | W3 분리보관 기한 뒤 | N1 주문이 끝나고 5년(탈퇴 안 함) |
|---|---|---|---|---|---|
| payment | X |  | X |  | X |
| payment_card |  |  | X |  | X |
| payment_virtual_account | X |  | X |  |  |
| refund | X |  | X |  |  |
| payment_cancel |  |  | X |  | X |
| payment_hold |  |  | X |  | X |
| payment_provider_notification | X |  | X |  | X |
| payment_provider_request | X |  | X |  |  |
| cash_receipt |  |  | X |  | X |
| payment_archive |  |  | C | D |  |

### delivery

| 테이블 | S1 가입 | S2 로그인 | S3 장바구니 | S4 주문(회원·비회원) | S5 결제·입금 | S6 미결제 기한 취소 |
|---|---|---|---|---|---|---|
| delivery_fee_policy |  |  |  | R |  |  |
| extra_delivery_fee_area |  |  |  | R |  |  |

| 테이블 | S7 출고·배송 | S8 구매확정 | S9 반품 | S10 교환 | S11 비회원 조회·이어붙이기 |
|---|---|---|---|---|---|
| delivery | C |  | C | C |  |
| carrier | R |  |  |  |  |
| delivery_item | C |  |  | C |  |
| escrow_delivery | C |  |  |  |  |
| delivery_issue | C |  |  |  |  |
| return_request |  |  | C | C |  |
| return_item |  |  | C |  |  |
| return_image |  |  | C |  |  |
| return_request_status_history |  |  | C |  |  |
| return_policy |  |  | R |  |  |

| 테이블 | P1 정기 정리(기간 지난 것) | W1 탈퇴(즉시) | W2 주문이 끝나 분리보관(탈퇴·철회) | W3 분리보관 기한 뒤 | N1 주문이 끝나고 5년(탈퇴 안 함) |
|---|---|---|---|---|---|
| delivery |  |  | X |  | X |
| escrow_delivery |  |  | X |  | X |
| delivery_issue |  |  | X |  | X |
| delivery_archive |  |  | C | D |  |
| return_request |  |  | X |  | X |
| return_item |  |  | X |  | X |
| return_image |  |  | D |  | D |
| return_request_status_history |  |  | X |  | X |

### admin

| 테이블 | P1 정기 정리(기간 지난 것) | W1 탈퇴(즉시) | W2 주문이 끝나 분리보관(탈퇴·철회) | W3 분리보관 기한 뒤 | N1 주문이 끝나고 5년(탈퇴 안 함) |
|---|---|---|---|---|---|
| admin | X |  |  |  |  |
| admin_permission_change_history | D |  |  |  |  |
| admin_access_log | D |  |  |  |  |

장면에 나오지 않는 표: admin_role, admin_permission, admin_role_permission, admin_role_assignment

## 3. 근거

| 장면 | 테이블 | 동작 | 근거 | 비우는 칸 |
|---|---|---|---|---|
| S1 | member | C | member 설명 '생김: 가입할 때' |  |
| S1 | member_login | C | member_login 생김 |  |
| S1 | member_password | C | member_password 생김(아이디 가입) |  |
| S1 | member_verification | CU | member_verification 생김(가입 인증) |  |
| S1 | member_terms_agreement | C | member_terms_agreement 생김(가입) |  |
| S1 | member_status_history | C | member_status_history 생김(가입) |  |
| S1 | member_grade_history | C | member_grade_history 생김(가입) |  |
| S1 | terms | R | 가입 때 약관을 보여 줌(출처 없음(Claude 생각)) |  |
| S1 | member_grade | R | 기본 등급(member_grade 규칙 '기본 등급') |  |
| S1 | member_address | C | member_address 생김(가입 때 주소) |  |
| S2 | login_history | C | login_history 생김 |  |
| S2 | member_password | RU | 실패 횟수·잠금(member_password) |  |
| S2 | member | U | last_login_at |  |
| S2 | member_login | R | 로그인 수단 |  |
| S3 | cart | CU | cart 생김 |  |
| S3 | cart_item | CUD | cart_item 생김, 수량 변경·빼기 |  |
| S3 | product_variant | R | 담는 단품 |  |
| S4 | orders | C | 주문하기 |  |
| S4 | order_item | C | 주문상품 1개 이상(조건 28) |  |
| S4 | order_item_status_history | C | 첫 이력 |  |
| S4 | order_address | C | 주문배송지(조건 28) |  |
| S4 | guest_order | C | 비회원만(guest_order 생김) |  |
| S4 | order_terms_agreement | C | 비회원 약관 3줄(조건 31) |  |
| S4 | order_policy | R | 주문일시의 정책(조건 83) |  |
| S4 | member | R | 회원 주문자 정보(D227) |  |
| S4 | member_address | R | 배송지 고르기 |  |
| S4 | cart_item | D | 주문한 상품 빼기(출처 없음(Claude 생각)) |  |
| S4 | payment_collection | C | ORDER 수납(D220) |  |
| S4 | payment | C | 결제 시도 |  |
| S4 | product_variant | RU | 단품·가격, 잡아 둔 개수 늘림(조건 240, D247) |  |
| S4 | product_price_history | R | 주문 당시 가격(D88) |  |
| S4 | delivery_fee_policy | R | 배송비 |  |
| S4 | extra_delivery_fee_area | R | 도서산간 추가배송비 |  |
| S4 | payment_policy | R | 결제 기한 |  |
| S5 | payment | U | 승인 |  |
| S5 | payment_card | C | 수단별 상세(조건 108) |  |
| S5 | payment_virtual_account | CU | 가상계좌 발급·입금 |  |
| S5 | payment_easy | C | 수단별 상세(조건 108) |  |
| S5 | payment_provider_merchant | R | 지금 쓰는 상점(조건 236) |  |
| S5 | payment_provider_notification | C | 입금 통지(D183) |  |
| S5 | payment_provider_request | C | 승인·가상계좌 발급 요청(D242) |  |
| S5 | payment_collection | U | 완료 |  |
| S5 | order_item | U | PREPARING |  |
| S5 | order_item_status_history | C | 상태 변경 |  |
| S5 | cash_receipt | C | 현금영수증 |  |
| S6 | order_item | U | CANCELED |  |
| S6 | order_item_status_history | C | 상태 변경 |  |
| S6 | payment | U | 만료 |  |
| S6 | payment_collection | U | 취소 |  |
| S6 | product_variant | U | 잡아 둔 개수 되돌림(조건 38) |  |
| S7 | delivery | C | 송장 출력(delivery 설명) |  |
| S7 | product_variant | U | 잡아 둔·창고 개수 뺌(조건 243, D251) |  |
| S7 | stock_change_history | C | OUT 출고(조건 243) |  |
| S7 | delivery_item | C | 송장에 담은 상품 |  |
| S7 | carrier | R | 택배사 |  |
| S7 | order_item | U | SHIPPING·DELIVERED |  |
| S7 | order_item_status_history | C | 상태 변경 |  |
| S7 | escrow_delivery | C | 에스크로 배송 등록 |  |
| S7 | delivery_issue | C | 배송 문제 |  |
| S7 | order_address | R | 받는 곳 복사(D160) |  |
| S7 | holiday | R | 영업일 계산(출처 없음(Claude 생각)) |  |
| S8 | order_item | U | CONFIRMED(조건 39) |  |
| S8 | order_item_status_history | C | 상태 변경 |  |
| S8 | order_policy | R | 자동 확정 일수(조건 83) |  |
| S9 | return_request | C | 반품 신청 |  |
| S9 | product_variant | U | 도착 때 창고·묶인 개수 늘림, 검수 뒤 풂(조건 244·245) |  |
| S9 | stock_change_history | C | RTN·RTN_OK·RTN_BACK(조건 244·245) |  |
| S9 | return_item | C | 반품상품 |  |
| S9 | return_image | C | 사진(RFD-03) |  |
| S9 | return_request_status_history | C | 상태 변경 |  |
| S9 | delivery | C | 회수 송장 PICKUP |  |
| S9 | refund | C | 환불 |  |
| S9 | refund_item | C | 환불상품 |  |
| S9 | payment_cancel | C | 결제 취소 |  |
| S9 | payment_provider_request | C | 취소 요청(D242) |  |
| S9 | order_item | U | RETURNED |  |
| S9 | return_policy | R | 반품 배송비 |  |
| S10 | return_request | C | 교환 신청(EXCHANGE) |  |
| S10 | payment_collection | C | 교환 왕복 배송비(D220) |  |
| S10 | delivery | C | 회수·교환품 송장 |  |
| S10 | delivery_item | C | 교환 단품(D206) |  |
| S10 | product_variant | U | 교환 단품 잡아 둠(조건 245, D255) |  |
| S10 | stock_change_history | C | RTN·OUT(조건 244·243) |  |
| S10 | order_item | U | EXCHANGED |  |
| S11 | guest_order | RUD | 조회 실패 횟수(조건 40), 이어붙이면 줄 지움(조건 226) | 행 |
| S11 | orders | U | member_id·member_linked_at(D224) |  |
| P1 | login_history | D | 로그인 3개월 뒤 삭제(D266) | 행 |
| P1 | member_verification | D | 만료 3개월 뒤 삭제(D266) | 행 |
| P1 | member | X | 탈퇴휴대전화해시 30일 뒤(D75) | withdrawn_phone_hash |
| P1 | refund | X | 환불 마친 날 + 90일(조건 151) | refund_account_number, refund_account_holder_name |
| P1 | payment_provider_notification | X | 예정일 지나면 원문 비움(조건 124) | notification_raw_text |
| P1 | payment | X | 결제 90일 뒤 IP 비움(조건 238, D245) | payment_ip_address |
| P1 | payment_provider_request | X | 예정일 지나면 원문 비움(조건 124, D242) | provider_request_raw_text, provider_response_raw_text |
| P1 | cart | D | 비회원 장바구니 만료(조건 11) | 행 |
| P1 | payment_virtual_account | X | 미결제 주문 파기 30일(조건 132) | virtual_account_number, depositor_name |
| P1 | admin_access_log | D | 2년 지나면 삭제(조건 263, D273) | 행 |
| P1 | admin_permission_change_history | D | 3년 지나면 삭제(조건 259) | 행 |
| P1 | admin | X | 중지 3년 뒤 이름을 '퇴사자'로, 2단계 인증 값 비움(조건 251, D279) | admin_name, two_factor_secret, two_factor_created_at |
| W1 | member_login | D | 탈퇴 처리 때 함께 삭제(D75) | 행 |
| W1 | member_password | D | 탈퇴 처리 때 함께 삭제(D75) | 행 |
| W1 | member_address | D | 탈퇴 처리 때 함께 삭제(D75) | 행 |
| W1 | member_verification | D | 탈퇴 처리 때 함께 삭제(D75) | 행 |
| W1 | product_like | D | 탈퇴 처리 때 함께 삭제(D75) | 행 |
| W1 | wishlist | D | 탈퇴 처리 때 함께 삭제(D75) | 행 |
| W1 | restock_alert | D | 탈퇴 처리 때 함께 삭제(D75) | 행 |
| W1 | cart | D | 탈퇴하면 삭제(조건 11) | 행 |
| W1 | member | U | WITHDRAWN, 진행 중 주문이 없으면 바로 비움(D231) |  |
| W1 | member_status_history | C | 상태 변경 |  |
| W1 | member_change_history | X | 이전값·이후값 비움(D75) | previous_value, changed_value |
| W2 | member | X | 마지막 주문이 끝날 때 비움(D231) | member_name, mobile_phone_number, mobile_phone_hash, email, email_hash |
| W2 | order_archive | C | 주문자·받는 사람 복사(조건 41, D227) |  |
| W2 | order_address | D | 옮기면 삭제(조건 41) | 행 |
| W2 | guest_order | D | 옮기면 삭제(조건 226) | 행 |
| W2 | orders | U | 개인정보제거일시(조건 41) |  |
| W2 | delivery | X | 수령인 칸·배송메시지 비움(조건 183, D235) | recipient_name, recipient_mobile_phone_number, recipient_phone_number, base_address, detail_address, delivery_message |
| W2 | delivery_archive | C | 송장 수령인 옮김(조건 183) |  |
| W2 | return_request | X | 회수지 비움(조건 205) / 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | pickup_recipient_name, pickup_recipient_mobile_phone_number, pickup_recipient_phone_number, pickup_base_address, pickup_detail_address, return_reason_content |
| W2 | payment_virtual_account | X | 계좌번호 옮기고 비움(조건 129) | virtual_account_number, depositor_name |
| W2 | payment_archive | C | 가상계좌 옮김(조건 129) |  |
| W2 | payment_provider_notification | X | 탈퇴·철회하면 원문 비움(조건 124) / 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | notification_raw_text, process_failure_content |
| W2 | payment | X | 탈퇴·철회하면 IP 비움(조건 238, D245) / 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | payment_ip_address, payment_failure_content |
| W2 | payment_provider_request | X | 탈퇴·철회하면 원문 비움(조건 124, D242) | provider_request_raw_text, provider_response_raw_text |
| W2 | refund | X | 탈퇴하면 환불 마친 뒤 곧바로 비움(조건 151) | refund_account_number, refund_account_holder_name |
| W2 | order_terms_agreement | U | 철회일시(D135, 비회원) |  |
| W3 | order_archive | D | 보존기한일자가 지나면 삭제 | 행 |
| W3 | delivery_archive | D | 보존기한일자가 지나면 삭제 | 행 |
| W3 | payment_archive | D | 보존기한일자가 지나면 삭제 | 행 |
| N1 | order_address | D | 끝나고 5년 뒤 지움(조건 54, D228) | 행 |
| N1 | guest_order | D | 끝나고 5년 뒤 지움(조건 54) | 행 |
| N1 | orders | U | 개인정보제거일시(조건 54) |  |
| N1 | delivery | X | 수령인 칸·배송메시지 비움(조건 54, D235) | recipient_name, recipient_mobile_phone_number, recipient_phone_number, base_address, detail_address, delivery_message |
| N1 | return_request | X | 회수지 비움(조건 54·205, D235) / 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | pickup_recipient_name, pickup_recipient_mobile_phone_number, pickup_recipient_phone_number, pickup_base_address, pickup_detail_address, return_reason_content |
| W2 | return_image | D | 사진 파일과 줄을 지움(조건 229, D236) | 행 |
| N1 | return_image | D | 사진 파일과 줄을 지움(조건 229, D236) | 행 |
| N1 | payment | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | payment_failure_content |
| W2 | payment_cancel | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | cancel_reason_content, cancel_failure_content |
| N1 | payment_cancel | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | cancel_reason_content, cancel_failure_content |
| W2 | payment_hold | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | hold_reason_content, release_reason_content |
| N1 | payment_hold | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | hold_reason_content, release_reason_content |
| N1 | payment_provider_notification | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | process_failure_content |
| W2 | cash_receipt | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | masked_issue_number, issue_failure_content |
| N1 | cash_receipt | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | masked_issue_number, issue_failure_content |
| W2 | payment_card | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | masked_card_number |
| N1 | payment_card | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | masked_card_number |
| W2 | order_item_status_history | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | change_reason_content |
| N1 | order_item_status_history | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | change_reason_content |
| W2 | order_memo | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | memo_content |
| N1 | order_memo | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | memo_content |
| W2 | escrow_delivery | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | request_failure_content |
| N1 | escrow_delivery | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | request_failure_content |
| W2 | delivery_issue | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | handling_content, carrier_check_content |
| N1 | delivery_issue | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | handling_content, carrier_check_content |
| W2 | return_item | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | inspection_reject_reason_content |
| N1 | return_item | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | inspection_reject_reason_content |
| W2 | return_request_status_history | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | change_reason_content |
| N1 | return_request_status_history | X | 파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236) | change_reason_content |

## 4. 이 표가 보지 못한 것

- 장면은 16개입니다. 관리자 화면(상품 등록·진열·정책 변경), 회원정보 변경, 결제 보류, 일부 취소는 넣지 않았습니다.
- 읽음(R)은 대표적인 것만 적었습니다.
- 개인정보 칸은 도메인(암호문·해시값·전화번호·IP주소·가린번호·URL)과 이름(…_name, …_content)으로 골랐습니다. 법 기준으로 고른 것은 아닙니다.
