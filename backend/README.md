# backend — 쇼핑몰 API 서버

Spring Boot 4.2.0 · Java 21 · Gradle · JPA · Flyway · MySQL 8.4

## 처음 실행
```bash
cd backend
cp .env.example .env          # 비밀번호 바꾸기(이미 있으면 건너뜀)
docker compose up -d          # 구현용 MySQL 8.4, 127.0.0.1:3307
./db/setup_users.sh           # DB 계정 3개(평소·표 만들기·기록 삭제). 처음 한 번, DB를 새로 만들었을 때도
./gradlew bootRun             # http://localhost:8081
curl localhost:8081/api/health   # {"status":"UP","mysql":"8.4.x","tables":81}
```

## 설계가 바뀌었을 때(개발 중)
V1은 고정이다. 바뀐 것만 새 파일(V11, V12…)로 더하면 서버가 켜질 때 적용되고 데이터는 그대로 남는다. `db/generate_schema.py`는 V1을 덮어쓰므로 실행하지 않는다.
새 표의 권한은 서버가 켜질 때 자동으로 생긴다(`TableGrants`).

## 개인정보 암호화
- 이름·전화·이메일·주소 등 **암호문 칸 53개**(`db/encrypted-columns.txt`, 생성기가 만듦)는 AES-256-GCM으로 저장한다(`v1:...`).
- 휴대전화·이메일 해시 칸은 HMAC-SHA256. 같은 번호가 있는지 찾을 때 쓴다.
- 키는 `.env`의 `CRYPTO_AES_KEY`, `CRYPTO_HMAC_KEY`(`openssl rand -base64 32`). **키를 바꾸면 기존 값을 못 읽으므로** 개발 중에는 DB를 초기화한다.
- 예시 데이터(V2)는 평문으로 들어가고, 서버가 처음 켜질 때 `V3__encrypt_personal_data`가 이 컴퓨터의 키로 암호화한다.
- Workbench에서는 암호문(`v1:...`)으로 보인다. 내용은 API로 확인한다.

## 고객 API (5-1)
로그인은 세션 쿠키(JSESSIONID, HttpOnly, SameSite=Lax, 30분). 인증 문자는 가짜라 **서버 로그의 `[가짜 문자]` 줄**에서 인증번호를 본다.

| 기능 | 요청 |
|---|---|
| 가입 약관 | `GET /api/terms/join` |
| 아이디 확인 | `GET /api/members/login-id-available?loginId=` |
| 인증번호 보내기 | `POST /api/verifications` `{purpose: JOIN 또는 CHANGE_CONTACT, mobilePhone}` |
| 인증번호 확인 | `POST /api/verifications/{id}/confirm` `{code}` |
| 가입 | `POST /api/members` `{loginId, password, name, mobilePhone, verificationId, email, birthDate, gender, agreedTermsIds, address}` |
| 로그인·로그아웃 | `POST /api/auth/login` `{loginId, password}`, `POST /api/auth/logout` |
| 내 정보 | `GET /api/members/me`, 수정 `PATCH /api/members/me` `{name, email, birthDate, gender}` |
| 휴대전화 변경 | `PUT /api/members/me/mobile-phone` `{mobilePhone, verificationId}` |
| 비밀번호 변경 | `PUT /api/members/me/password` `{currentPassword, newPassword}` |
| 수신 동의 | `PUT /api/members/me/marketing` `{sms, email}` |
| 탈퇴 | `POST /api/members/me/withdraw` `{password}` |
| 배송지 | `GET/POST /api/members/me/addresses`, `PUT/DELETE …/{id}`, `POST …/{id}/default` |

오류는 `{ "code": "영문", "message": "한국어" }`. 정한 숫자(잠금 5번·30분 등)는 `docs/implementation/설계에_알릴것.md` 9~16번.
로그인이력은 로그인 뒤, 인증요청은 만료 뒤 3개월이 지나면 매일 새벽 3시 10분·15분에 지운다(D266).
시험: `./gradlew build`가 `CustomerFlowTest`(가입→탈퇴, 잠금, 인증 5회, 배송지 10개, 수신 동의)를 돌린다. 개발 DB에서 돌고 끝나면 되돌린다.

## 상품 API (5-2)
로그인 없이 볼 수 있다. 규칙과 근거는 `docs/implementation/checks/설계_구현_대조_5-2_상품.md`.

| 기능 | 요청 |
|---|---|
| 카테고리 메뉴(트리) | `GET /api/categories` |
| 지금 열린 기획전 | `GET /api/exhibitions` |
| 목록 | `GET /api/display-groups/{id}/products?sort=display·new·price_asc·price_desc·popular&color=BK&size=M&excludeSoldOut=true` |
| 상세 | `GET /api/products/{id}` (가격·옵션 품절·사진·실측·소재·고시·함께 스타일링) |

판매 시작·종료 시각이 되면 1분 안에 판매 상태를 자동으로 바꾸고 판매상태이력에 남긴다.
시험: `ProductFlowTest` 10개. 상품 등록(관리자) API는 관리자 설계 전이라 없음.

## 장바구니·주문 API (5-3)
비회원은 쿠키 `GUEST_CART`로 장바구니를 찾는다. 로그인하면 회원 장바구니에 합친다. 규칙과 근거는 `docs/implementation/checks/설계_구현_대조_5-3_주문.md`.

| 기능 | 요청 |
|---|---|
| 장바구니 | `GET /api/cart`, 담기 `POST /api/cart/items` `{productVariantId, quantity}`, 바꾸기 `PATCH …/{id}` `{quantity}` 또는 `{productVariantId}`, 빼기 `DELETE …/{id}` |
| 주문하기 | `POST /api/orders` `{orderRequestKey, orderChannel, orderSource: CART 또는 DIRECT, paymentMethod, items:[{productVariantId, quantity}], recipient:{name, mobilePhone, phone, postalCode, baseAddress, detailAddress, deliveryMessage}, guest:{email, password, agreedTermsIds}}` (guest는 비회원만) |
| 내 주문 | `GET /api/members/me/orders`(결제를 마쳤거나 가상계좌가 발급된 주문), `GET …/{orderId}` |
| 비회원 조회 | `POST /api/guest-orders/lookup` `{orderNumber, password}` (5번 틀리면 30분 잠금) |
| 취소 | `POST /api/orders/{id}/cancel` `{reasonCode: CHANGE_OF_MIND 또는 ETC, reasonContent}` (결제 뒤 취소는 아래 결제 API) |
| 비회원 주문 가져오기 | `GET /api/members/me/guest-orders/candidates`, `POST /api/members/me/guest-orders/link` `{orderNumber, password}` |

결제기한이 지난 입금 전 주문은 1분 안에 자동 취소하고, 만료된 비회원 장바구니는 매일 새벽 4시에 지운다.
시험: `OrderFlowTest` 13개.

## 결제 API (5-4)
토스페이먼츠 **API 개별 연동** 테스트 키를 `backend/.env`의 `TOSS_CLIENT_KEY`(test_ck_…)·`TOSS_SECRET_KEY`(test_sk_…)에 넣는다(커밋하지 않음). 키가 없으면 결제창을 띄울 수 없고, 자동 시험은 가짜 대행사로 돈다. 규칙과 근거는 `docs/implementation/checks/설계_구현_대조_5-4_결제.md`.

| 기능 | 요청 |
|---|---|
| 결제하기 | `POST /api/orders/{id}/payments` `{paymentMethod}` → 결제창에 넣을 `paymentRequestKey`(토스 orderId)·`amount`·`orderName` |
| 승인 | `POST /api/payments/confirm` `{paymentKey, orderId, amount}` (결제창이 successUrl에 붙여 준 값 그대로) |
| 다시 조회 | `POST /api/orders/{id}/payments/refresh` (개발 PC에서 가상계좌 입금 확인) |
| 토스 통지 | `POST /api/payments/toss/webhook` (인터넷 주소가 있을 때 토스 개발자센터에 DEPOSIT_CALLBACK만 등록) |
| 결제 뒤 취소 | `POST /api/orders/{id}/cancel` `{reasonCode, reasonContent, items:[{orderItemId, quantity}], refundAccount:{bankCode, accountNumber, holderName}}` (items 없으면 남은 전부, 가상계좌로 냈으면 refundAccount 필수) |
| 배송지 변경 | `PATCH /api/orders/{id}/address` `{name, mobilePhone, phone, postalCode, baseAddress, detailAddress, deliveryMessage, refundAccount}` (출고 전만). 결제 뒤 추가배송비가 늘면 409 `EXTRA_PAYMENT_REQUIRED`, 줄면 차액을 돌려주며 바꿈(가상계좌로 냈으면 refundAccount 필수, D289) |
| 추가배송비 결제 | `POST /api/orders/{id}/address/payment` `{…주소, paymentMethod}` (카드·간편결제만) → 결제창 → `POST /api/payments/confirm`이 완료되면 주소가 바뀜. 새 주소는 세션에만(D289) |
| 환불 목록·계좌 | `GET /api/orders/{id}/refunds` (accountNeeded = 늦게 입금된 돈을 돌려받을 계좌 필요), `POST /api/orders/{id}/refunds/{refundId}/account` `{bankCode, accountNumber, holderName}` (D288) |

시험 페이지 `pay-test.html`은 손님 주문서(`/shop/order.html`)가 대신해 지움(2026-12-19, 사용자 승인).
가상계좌 환불이 처리중(PENDING)이면 환불도 처리중으로 두고, 1시간마다 토스에 다시 물어 완료·실패로 맞춘다. 환불기한이 지나도 처리중이면 서버 로그에 '관리자 확인 필요'(결제 조건 271, D287, 2026-12-18). 취소 응답에서 바로 실패가 오면 환불 실패, 완료가 오면 환불 완료(D292).
입금 전에 취소한 가상계좌는 토스에서도 닫고(VOID), 그래도 늦게 입금되면 환불을 요청 상태로 만들어 손님에게 계좌를 받는다(D288). 기한이 지난 추가배송비 수납은 1분마다 기한만료로(D289).

로그인은 30분이면 풀리고 주문 결제기한도 30분이라, 시험이 길어지면 다시 로그인하고 새 주문을 만든다. 실제 시험 결과(2026-12-14 가상계좌 성공, 카드는 카드사 인증 때문에 못 함)는 대조표 맨 아래.
승인중으로 남은 결제와 요청 중인 취소는 1분마다 다시 조회하고(토스가 "그런 결제 없음"이라 하면 실패로 끝냄), 대행사 원문·결제 IP·환불 계좌는 기한이 지나면 매일 03:30에 비운다.
시험: `PaymentFlowTest` 18개.

## 배송 API (5-5)
규칙과 근거는 `docs/implementation/checks/설계_구현_대조_5-5_배송.md`.

| 기능 | 요청 |
|---|---|
| 배송 조회(회원·비회원) | 주문 상세 `GET /api/members/me/orders/{id}`, 비회원 `POST /api/guest-orders/lookup`의 `deliveries`(택배사, 송장번호, 상태, 조회 주소, 담긴 상품). 취소한 송장은 보이지 않음 |
| 구매확정 | `POST /api/orders/{id}/items/{orderItemId}/confirm` (배송완료된 상품만, 반품 진행 중이면 409) |

- 송장 출력·취소·택배사 인계·배송완료는 `DeliveryService`에만 있고 **HTTP API는 없음**(관리자 로그인 설계 뒤에 엶, 5-5 ★1). 택배 조회 자동 배송완료도 없음(★2).
- 송장을 뽑았고 아직 넘기지 않은 상품은 고객 취소·배송지 변경이 409 `INVOICE_PRINTED`(★3, D290으로 설계가 됨).
- 화면의 총 결제액 `totalPaymentAmount` = 결제예정금액 + 완료된 추가 수납(결제 조건 218). 추가배송비를 낸 주문을 모두 취소하면 그 결제도 같은 환불로 돌려줌(배송비환불, D222).
- 배송완료 뒤 주문정책 일수(지금 7일)가 지나면 1분마다 자동 구매확정. 반품 진행 중이면 뺌.
- 시험: `DeliveryFlowTest` 7개.

## 분리보관·파기 (5-6)
규칙과 근거는 `docs/implementation/checks/설계_구현_대조_5-6_분리보관.md`.

| 기능 | 요청·시각 |
|---|---|
| 비회원 개인정보 동의 철회 | `POST /api/guest-orders/revoke-consent` `{orderNumber, password}` → `archived`가 true면 바로 옮겨져 더는 조회할 수 없음. 되돌릴 수 없음 |
| 탈퇴 회원·철회한 주문 옮기기 | 주문이 모두 끝났으면 바로, 아니면 끝난 뒤 1분 안에 |
| 미결제 취소 주문 30일, 끝난 주문 5년 뒤 비움. 보관 기한이 지난 줄 삭제 | 매일 04:10 |

- 주문 상품·금액은 남고 이름·연락처·주소·계좌번호·사람이 쓴 글만 옮기거나 비운다. 환불이 끝나지 않은 주문은 기다린다.
- 시험: `PrivacyFlowTest` 11개.

## 관리자 (5-7)
화면: 서버를 켜고 `http://localhost:8081/admin`. 규칙과 근거는 `docs/implementation/checks/설계_구현_대조_5-7_관리자.md`.

예시 관리자는 11명이고 비밀번호는 모두 `Test12345!`이다(`owner`·`manager03` 전체 관리, `product02` 상품, `cs05` 상담, `shipping04` 출고). 첫 로그인 때 휴대폰 인증 앱(구글 OTP 등)으로 QR을 찍어 등록한다.

**테스트 기간에는 2단계 인증(QR)을 끔**(사용자 지시 2026-12-21): `application.yml`의 `admin.two-factor-required`가 기본 `false`라 비밀번호만으로 들어간다. 다시 켜려면 환경 변수 `ADMIN_TWO_FACTOR_REQUIRED=true`. 자동 시험(`./gradlew test`)은 늘 켠 상태로 돈다(build.gradle).

| 기능 | 요청 |
|---|---|
| 로그인 | `POST /api/admin/auth/login` `{loginId, password}` → `next` 순서대로 `GET …/two-factor/setup`, `POST …/two-factor` `{code}`, `POST …/password` `{newPassword}`, `GET …/me`, `POST …/logout` |
| 계정(전체 관리만) | `GET·POST /api/admin/accounts`, `PUT …/{id}/role`, `POST …/{id}/suspend·reactivate·reset-password·reset-two-factor` |
| 역할과 권한 | `GET /api/admin/roles`, `PUT …/{id}/permissions` `{permissionIds, reason}`, `PUT …/{id}/used` |
| 기록 조회 | `GET /api/admin/permission-history`, `GET /api/admin/access-logs` (`from`, `to` 필수) |
| 분리보관 열기(전체 관리만) | `POST /api/admin/archived-orders/open` `{orderNumber, reason}` |

- 새 관리자 API에는 `@AdminApi(menu, task)`를 붙인다. 로그인·권한 검사와 접속기록이 자동으로 되고, 안 붙이면 열리지 않는다. 다룬 사람은 `AdminWork.now().subject(…)` 또는 `lookup(…)`으로 적는다. 권한이 없어 거절한 요청도 접속기록에 남는다.
- 접속기록·권한변경이력은 평소 서버 계정(`shop`)으로는 고치거나 지울 수 없다. 2년·3년 지난 줄은 매일 03:20에 `shop_cleaner` 계정이 지운다.
- 운영: `.env`의 `ADMIN_ALLOWED_IPS`(허용 IP), `ADMIN_INIT_LOGIN_ID`·`ADMIN_INIT_PASSWORD`(첫 관리자).
- 시험: `AdminFlowTest` 17개, `AllowedIpTest` 1개.

## 관리자 송장 처리 (5-8)
화면: 관리자 로그인 → 배송(출고 대상, 송장, 택배사). 규칙은 `docs/implementation/checks/설계_구현_대조_5-8_송장처리.md`.

| 기능 | 요청(`/api/admin` 아래) |
|---|---|
| 출고 대상 | `GET /shippable-orders`, `GET /shippable-orders/{orderId}` |
| 송장 뽑기·취소 | `POST /deliveries` `{orderId, carrierId, trackingNumber, items:[{orderItemId, quantity}]}`, `POST /deliveries/{id}/cancel {reasonContent}` (사유 필수, D299) |
| 넘김·배송완료(50장까지) | `POST /deliveries/hand-over` `{deliveryIds}`, `POST /deliveries/complete` `{deliveryIds, completedAt, receivePlace}` |
| 송장 조회 | `GET /deliveries`, `GET /deliveries/{id}` |
| 택배사 | `GET·POST /carriers`, `PUT /carriers/{id}` |

- 개발 DB의 예시는 '잡아 둔 개수'가 기다리는 주문과 맞지 않는 단품이 있어, 일부 예시 주문은 송장을 뽑으면 "잡아 둔 개수가 맞지 않습니다"가 나온다. 새로 주문하면 된다.

## 관리자 상품 등록 (5-9)
화면: 관리자 로그인 → 상품(상품 목록, 상품 등록). 규칙은 `docs/implementation/checks/설계_구현_대조_5-9_상품등록.md`.

| 할 일 | API |
|---|---|
| 목록·보기 | `GET /api/admin/products?keyword=&status=&page=`, `GET …/products/{id}`, 선택지 `GET …/product-codes` |
| 등록·수정 | `POST /api/admin/products`(준비중으로), `PUT …/products/{id}` |
| 판매상태 | `POST …/products/{id}/status {saleStatusCode, saleStartAt}` (READY+일시 = 예약, READY만 = 예약 취소) |
| 단품·입고 | `POST …/products/{id}/variants {colorCodes, sizeCodes, stockAlertQuantity}`, `PUT/DELETE …/product-variants/{id}`, 입고 `POST …/product-variants/{id}/stock-in {quantity}`(재고 권한) |
| 고시 해당여부 | 상품 정보에 `heeledWomenShoes`·`functionalProduct`·`kcCertificationTarget`(조건 275, D294: 켜면 굽높이·기능성·인증 고시 줄 필수, 끄면 두지 않음. 판매 예약·판매중 때 검사) |
| 단품 판매중지 | `PUT …/product-variants/{id}/sale-stopped {saleStopped}` (조건 274, D293: 장바구니 담기·주문이 막힘, 이미 받은 주문은 그대로. 상품 상세 `variants[].saleStopped`, 장바구니 줄 `VARIANT_SALE_STOPPED`. 상품 품절은 살 수 있는 단품이 없을 때, D295) |
| 이미지 | 파일 `POST …/product-images`(multipart file) → `{imageUrl}`, 목록 저장 `PUT …/products/{id}/images [{imageUrl, colorCode}]` |
| 소재·고시·실측 | `PUT …/products/{id}/materials`, `…/notices`, `…/measurements` (목록 통째로) |
| 가격 | `POST …/products/{id}/prices {normalPrice, discountMethodCode, discountRate, discountPrice, priceStartAt}`, 예약 지우기 `DELETE …/prices?priceStartAt=` |

올린 이미지는 `backend/uploads/product/`(GitHub에 올리지 않음, 다른 곳은 `PRODUCT_IMAGE_DIR`).

## 관리자 전시 (5-10)
화면: 관리자 로그인 → 전시(카테고리·기획전), 상품 수정 화면 아래 '전시' 칸. 규칙은 `docs/implementation/checks/설계_구현_대조_5-10_전시.md`. 모두 전시(DISPLAY) 권한.

| 하는 일 | API (`/api/admin`) |
|---|---|
| 묶음 목록·만들기·고치기·지우기 | `GET·POST /display-groups`, `PUT·DELETE /display-groups/{id}` `{displayGroupName, displayTypeCode(CAT·EXH), parentDisplayGroupId, displayStartAt, displayEndAt}` |
| 묶음 순서 | `POST /display-groups/{id}/move` `{direction: -1 또는 1}` |
| 진열 상품 | `GET·POST /display-groups/{id}/products` `{productId}`, `DELETE /display-groups/{id}/products/{productId}`, `PUT /display-groups/{id}/products/order` `{productIds}` |
| 상품의 전시 | `GET /products/{id}/display`, `PUT /products/{id}/representative-category` `{displayGroupId}`, `PUT /products/{id}/links` `[{linkedProductId, productLinkTypeCode}]` |

카테고리는 3단계까지, 기획전은 맨 위 한 단계. 대표 카테고리인 진열은 대표를 먼저 바꿔야 뺄 수 있다. 시험: `DisplayAdminFlowTest` 4개.

## 관리자 주문 관리 (5-11)
화면: 관리자 로그인 → 주문(주문 목록 → 주문 상세). 규칙은 `docs/implementation/checks/설계_구현_대조_5-11_주문관리.md`. 주문(ORDER) 권한, 상세·취소·메모는 정보주체(ORDER)를 접속기록에.

| 하는 일 | API (`/api/admin`) |
|---|---|
| 주문 목록 | `GET /orders?orderNumber=&from=&to=&itemStatus=&memberLoginId=&refundAccountNeeded=&page=` (이름·연락처는 넣지 않음) |
| 주문 상세 | `GET /orders/{id}` (주문, 상태이력·작업자, 환불, 주문메모) |
| 관리자 취소(출고 전) | `POST /orders/{id}/cancel` `{reasonCode(CHANGE_OF_MIND·OUT_OF_STOCK·ETC), reasonContent, items:[{orderItemId, quantity}], refundAccount}` |
| 주문메모 | `POST /orders/{id}/memos` `{memoContent}` (고치기·지우기 없음) |

품절로 일부 취소하면 처음 배송비를 빼지 않는다(5-11 ★3). 시험: `AdminOrderFlowTest` 5개.

## 관리자 결제 관리 (5-12)
화면: 관리자 로그인 → 결제(환불 처리), 주문 상세의 결제보류 칸. 규칙은 `docs/implementation/checks/설계_구현_대조_5-12_결제관리.md`. 결제(PAYMENT) 권한.

| 하는 일 | API (`/api/admin`) |
|---|---|
| 환불 처리 목록 | `GET /refunds?view=(FAILED·IN_PROGRESS·ACCOUNT_NEEDED·OVERDUE·DONE)&page=` (비우면 완료 안 된 것 모두, 결제취소 줄 포함) |
| 실패한 결제취소 다시 보내기 | `POST /refunds/{refundId}/cancels/{cancelId}/retry {checkContent}` (새 취소요청키, 시도횟수 + 1. 가상계좌 환불 실패는 409) |
| 결제보류·해제 | `POST /orders/{id}/holds {reasonContent}`, `POST /payment-holds/{id}/release {reasonContent}` (전액 취소하면 저절로 해제) |

지연배상금은 계산하지 않음(설계에_알릴것 59). 시험: `AdminPaymentFlowTest` 3개.

## 관리자 재고 (5-13)
화면: 관리자 로그인 → 재고(재고 목록 → 단품 재고), 주문 상세의 '재고 부족'. 규칙은 `docs/implementation/checks/설계_구현_대조_5-13_재고.md`. 재고(STOCK) 권한, 재고대기로 바꾸기는 주문(ORDER) 권한.

| 하는 일 | API |
|---|---|
| 재고 목록 | `GET /api/admin/stock?view=(SHORT·ALERT·BACKORDERED·MISMATCH)&keyword=&page=` |
| 단품 재고(이력·모자란 주문상품·재고대기) | `GET /api/admin/product-variants/{id}/stock?page=` |
| 입고·불량·폐기·실사 | `POST /api/admin/product-variants/{id}/stock-changes {type: IN·DFCT·DISP·ADJ, quantity}` (실사는 센 개수) |
| 알림 기준 | `PUT /api/admin/product-variants/{id}/stock-alert {quantity}` (비우면 null) |
| 재고대기 되돌림 다시 셈 | `POST /api/admin/product-variants/{id}/release-backorders` |
| 재고대기로(관리자·손님) | `POST /api/admin/orders/{id}/items/{itemId}/backorder`, `POST /api/orders/{id}/items/{itemId}/backorder` |
| 손님: 모자란 상품 | `GET /api/orders/{id}/shortages`, 취소는 `POST /api/orders/{id}/cancel`에 `reasonCode: OUT_OF_STOCK`(모자란 것만) |

시험: `StockFlowTest` 3개.

## 손님 화면 (5-14~)
주소: `/shop/index.html`. 규칙은 `docs/implementation/checks/설계_구현_대조_5-14_손님화면.md`. 서버가 HTML·JS를 그대로 보냄(빌드 없음, 관리자 화면과 같은 방식).

| 차례 | 화면 | 상태 |
|---|---|---|
| 1차 둘러보기 | 첫 화면 `index.html`, 상품 목록 `list.html?g=`, 상품 상세 `product.html?id=`, 장바구니 `cart.html` | 만듦(2026-12-19) |
| 2차 주문·결제 | 주문서 `order.html`(`?from=cart` 또는 `?p=&v=&q=` 바로구매), 결제 결과 `pay-result.html` | 만듦(2026-12-19, 점검 전) |
| 3차 계정 | 로그인 `login.html`, 가입 `join.html`, 아이디·비밀번호 찾기 `find.html`, 마이페이지 `mypage.html`, 배송지 `my-addresses.html`, 주문 내역 `my-orders.html`·상세 `my-order.html?id=`, 비회원 주문 조회 `guest-order.html` | 만듦(2026-12-19, 점검 전) |

화면 때문에 더한 API(◆): `POST /api/orders/quote`(금액 미리 보기, 재고 안 잡음), `GET /api/terms/guest-order`, `GET /api/banks`, `POST /api/members/find-id`, `POST /api/members/reset-password`(인증 목적 FIND_ID·RESET_PASSWORD는 로그인 없이). 테스트 131개 통과.
개발 중 휴대전화 인증번호는 서버 기록(LogSmsSender)에 찍힙니다.

## 폴더
- `db/` 스키마 생성기와 생성 결과
- `src/main/java/com/shoppingmall/` 소스 (영역별 패키지: member, product, order, payment, delivery, privacy, admin)
