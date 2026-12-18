# MySQL 8.4 시험 결과

자동 생성: docs/generator/mysql_test.py (D116, D269). 시험용 DB는 Docker sm2-design-test(구현 DB와 따로).

- 표 만들기: SQL 파일 76개 → MySQL에 생긴 표 76개, 오류 0개
- 예시 데이터: 76개 표 1705줄을 한 줄씩 넣음 → 거부 0줄
- 예시가 없는 표: 없음
- 틀린 값 막기: 13개 중 13개 막힘

## 틀린 값 막기

| 틀린 값 | 걸려야 할 제약 | 결과 |
|---|---|---|
| PRICE 할인인데 할인가 빈칸 | ck_product_price_history_discount | 막힘 |
| 검수 합격인데 합격수량 빈칸 | ck_return_item_inspection | 막힘 |
| 에스크로 상태 없이 확정일시 | ck_payment_escrow | 막힘 |
| 탈퇴 상태인데 탈퇴일시 빈칸 | ck_member_withdrawn | 막힘 |
| 입고인데 묶인 개수 바뀜 | ck_stock_change_history_sign | 막힘 |
| 아이디에 대문자 | ck_member_login_identifier | 막힘 |
| 환불금액 계산이 안 맞음 | ck_refund_amounts | 막힘 |
| 배송완료인데 완료일시 빈칸 | ck_delivery_status_dates | 막힘 |
| 자기 자신과 연결 | ck_product_link_not_self | 막힘 |
| 분리보관을 열었는데 열람사유 없음 | ck_admin_access_log_view_reason | 막힘 |
| 관리자 없는 기록인데 로그인 실패가 아님 | ck_admin_access_log_fail_only | 막힘 |
| 관리자 아이디에 대문자 | ck_admin_text | 막힘 |
| 카드번호를 가리지 않음 | ck_payment_card_card | 막힘 |

