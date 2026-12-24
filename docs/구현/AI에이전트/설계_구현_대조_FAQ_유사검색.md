# 설계·구현 대조: FAQ · 유사 검색 · About (2026-12-24)

- 요청: 사용자 "faq 페이지 없음 만들어주고, 유사성검사 할수있는 기능 vector search, embedding 등등 기술사용해서 만들고싶", "about page 하나 만들어서 우리 브랜드가 어떤브랜드인지 이름이 왜 오래인지 등등 깔끔하고 간략하게"
- 설계 기록에 FAQ·브랜드 이야기가 없음(검색 확인) → 아래는 모두 구현창 초안(◆). 바꿀 것은 사용자가 정함(★)
- 기술 설명은 `기술정리_FAQ_유사검색.md`

## FAQ
| 항목 | 구현 | 표시 |
|---|---|---|
| 표 `faq` (V57) | 분류코드·질문·답변·표시순서·표시여부 + 시스템 칸 4개. 지우지 않고 숨김 | ◆ |
| 분류 6개 | ORDER 주문/결제 · DELIVERY 배송 · RETURN 취소/반품/교환 · POINT 적립금 · MEMBER 회원 · PRODUCT 상품 | ◆ ★ |
| 글자 수 | 질문 2~200자, 답 5~2000자 | ◆ |
| 정책 자리 | 답의 `{base_delivery_fee}` 등은 보일 때 지금 정책 표 값으로 바뀜 → 배송비·반품 기한을 바꿔도 FAQ를 안 고쳐도 됨 | ◆ |
| 예시 12줄 (V59) | 우리 정책·화면에 있는 기능만 씀(재입고 알림, 출고 전 배송지 변경 등 코드로 확인). 벤치마킹 문구 안 베낌 | ◆ |
| 관리자 | 고객 → FAQ. 상담 메뉴(INQUIRY) 보기·고치기 권한, 접속기록 자동 | 기존 규칙 재사용 |
| 손님 화면 | `faq.html`: 찾기칸 + 분류 탭 + 펼침 목록. 메뉴·바닥에 FAQ 링크 | ◆ |
| 가운뎃점 | 쇼핑몰 글꼴에서 `·`가 안 보여 분류는 `/`, 글은 쉼표(V60) | 고침 |

## 유사 검색
| 항목 | 구현 | 표시 |
|---|---|---|
| 모델 | multilingual-e5-small(384차원, 한국어 포함) ONNX를 서버 JVM 안에서 실행. 요금 없음, 손님 글이 밖으로 안 나감 | ◆ |
| 모델 파일 | 저장소에 안 올림(`backend/models/`, .gitignore). `EMBEDDING_MODEL_DIR`로 폴더 지정. 없으면 낱말 검색으로 대신 | ◆ |
| 저장 `faq_embedding` (V58) | 벡터를 float32 바이트(BLOB)로. 원문 SHA-256 해시·모델 이름이 달라지면 다시 만듦 | ◆ |
| 검색 | FAQ 질문 + 같은 뜻 다른 말의 평균 벡터와 질문 비교(query: 대칭), 메모리 전수 비교 코사인, 상위 3개, 0.897 미만은 뺌(실측, 기술정리 '실험') | ◆ |
| 같은 뜻 다른 말 (V61 `faq_similar_question`) | FAQ마다 2~100자, 10개까지, 관리자 FAQ 화면에서 한 줄에 하나. `faq_embedding`은 FAQ마다 글 수만큼 줄(FAQ번호+원문해시로 구별), 바뀐 글만 다시 임베딩 | ◆ 표 추가는 ★ 사용자 "ㅇ"(2026-12-24), 글자 수·개수는 ◆ |
| 예시 다른 말 (V62 시드) | FAQ 12개에 2~3개씩 | ◆ Claude 초안 |
| 쓰는 곳 | ① FAQ 찾기칸 ② AI 상담 도구 `faq_search`(연습용 모드: 정해진 말이 아니면 FAQ에서 찾음) | ◆ |
| 아직 | ③ 1:1 문의 쓸 때 비슷한 FAQ 먼저 보여 주기 | 다음 |

## About
| 항목 | 구현 | 표시 |
|---|---|---|
| 내용 | 이름(‘오래’ = 오래 입는 옷), 만드는 방식(형태·소재·필요한 만큼), 오래 입는 법(세탁 방법·FAQ·1:1 문의) | **브랜드 문구 = 사용자 확인 필요 ★** |
| 모양 | 사진 없이 글자만, 큰 외곽선 ORAE(올리면 채워짐) | ◆ |
| 사실 아닌 것 안 씀 | 소재 이름·인증·매장 주소 같은 확인 안 된 사실은 넣지 않음 | |

## 시험
- `FaqFlowTest` 4개: 정책 자리 채움, 관리자 쓰기·고치기·숨기기(숨긴 FAQ는 손님·검색에서 빠짐), 권한 없으면 403, 모델 없으면 낱말 검색
- `FaqEmbeddingModelTest` 2개(모델 폴더 있을 때만): 낱말 다른 손님 말 10개 중 8개 이상 맞힘(실측 9), 상관없는 말 3개 중 2개 이상 거름
- 고친 버그: EmbeddingService에 빈 생성자가 남아 있어 Spring이 그쪽을 써서 모델 폴더를 줘도 꺼져 있던 것
- `FaqSearchTest` 4개: 코사인, 바이트 저장/읽기, 가까운 순 k개·점수 기준, 해시
- `LocalAgentFlowTest`: 정해진 말이 아니면 FAQ에서 찾아 답함

## 1:1 문의 쓰기에서 비슷한 FAQ 먼저 보여 주기 (계획 ②, 2026-12-24 사용자 "ㅇ")
| 무엇 | 어떻게 | 표시 |
|---|---|---|
| 언제 | 제목을 4자 이상 치고 0.4초 멈추면 | ◆ |
| 무엇을 | `/api/faqs/search` 결과(최대 3개, 기준 0.899 통과한 것만), 펼치면 답 | ◆ |
| 늦게 온 결과 | 더 나중에 친 글자의 결과만 보여 줌(요청 번호 비교) | ◆ |
| 문의를 막나 | 막지 않음. 보여 주기만 하고 그대로 보낼 수 있음 | ◆ |
- 화면: `static/shop/my-inquiries.html`·`.js`, 모양 `shop.css` `.faq-suggest`
- 크롬 확인: "주소를 잘못 적었어요" → 1위 "배송지를 바꿀 수 있나요?"


## FAQ 180개 (V64·V65, 2026-12-24 사용자 "faq 질문들 각 카테고리마다 총 30개로 늘리라고했다")
- 분류 6개 × 30개 = 180개. 질문·답은 ◆ Claude 초안(★ 문구는 사용자 확인 필요). 같은 뜻 다른 말은 FAQ마다 2개
- 답에는 **지금 있는 기능·화면·정책 값만** 씀. 확인한 곳:

| 답에 쓴 것 | 확인한 곳 |
|---|---|
| 결제 수단, 입금 전 전체만 취소, 결제 기한 지나면 취소 | `shop.js` PAY_METHODS, `OrderService` WHOLE_ORDER_ONLY·NOT_PAYABLE, `order-view.js` 다시 결제 |
| 재고대기·기다리기, 품절 사유 취소 | `order-view.js` 기다리기 단추, NOT_WAITABLE·NOT_OUT_OF_STOCK |
| 장바구니 합침·비회원 보관 일수 | `CartService` mergeOnLogin·expires_at(처음 담은 날 + 정책 일수) |
| 1인 최대 구매 수량(회원은 산 수량 포함) | `CartService.overMax` |
| 비회원 조회 5번 틀리면 30분, 동의 철회 | `OrderService` GUEST_MAX_FAILURES·revokeGuestConsent, `guest-order.js` |
| 배송지 변경 때 추가배송비 더 냄/돌려줌, 일부 환불 못 하는 결제면 못 바꿈 | NO_EXTRA_PAYMENT·NO_DELIVERY_FEE_REFUND·PARTIAL_CANCEL_NOT_ALLOWED |
| 받는 분 사유(주소오류·부재·수취거부)로 되돌아오면 왕복 배송비 뒤 다시 보냄, 기한 지나면 환불로 끝냄 | RESEND_FEE_UNPAID·RESEND_FEE_NOT_EXPIRED·REFUND_NEGATIVE |
| 배송 메시지 100자, 국내(우편번호 5자리)만 | `OrderService.DELIVERY_MESSAGE_MAX`, INVALID_POSTAL_CODE |
| 반품 기한(변심 정책 일수, 그 밖 3개월), 구매확정 뒤 반품 사유 | `ReturnService` 177~179·169줄, SELLER_FAULT_MONTHS |
| 사진 1장 이상(불량·오배송·파손), 5장까지 | PHOTO_REASONS·IMAGE_MAX |
| 반품 배송비는 변심·사이즈색상·기타만 | CUSTOMER_REASONS |
| 교환은 같은 상품 다른 옵션·사유 사이즈색상만, 왕복 배송비 3일 안 | INVALID_EXCHANGE_REASON·EXCHANGE_FEE_DAYS |
| 검수 합격 뒤 교환품 보냄, 불합격은 돌려보냄 | `ReturnService` exchangeDeliveryId·BACK_TRACKING_REQUIRED |
| 환불 기한 영업일 3일, 늦으면 연 15% 지연배상금 | REFUND_BUSINESS_DAYS·DELAY_RATE |
| 일부 반품 처음 배송비 뺌, 모두 반품하면 돌려줌, 우리 탓이면 배송비 돌려줌 | `ReturnService` 592~610줄 |
| 에스크로는 전체만 반품, 반품 중 구매확정 못 함 | ESCROW_WHOLE_ONLY·RETURN_IN_PROGRESS |
| 적립 기준 = 할인가×수량 − 쓴 적립금, 원 미만 버림, 주문 때 등급률로 정함, 교환 끝나도 적립 | `OrderService` 221~234줄, `PointService.memberPoint`·earn |
| 반품 적립 취소는 잔액까지만 | `PointService` 148~155줄(D323) |
| 등급 매달 1일 다시 계산, 내려갈 수 있음, 마이페이지에 등급 | `GradeService.monthly`, `mypage.js` |
| 아이디·비밀번호 규칙, 14세, 한 번호 한 계정, 인증 3분·5번·10분에 5번·인증 뒤 30분 | `Rules` |
| 탈퇴 뒤 끝나지 않은 주문이 있으면 같은 번호 재가입 못 함 | `MemberService` 247~253줄(주문이 끝나야 휴대전화 해시를 비움) |
| 마이페이지에서 바꿀 수 있는 것(휴대전화·비밀번호·광고 수신), 배송지 10개 | `mypage.js`, `Rules.MAX_ADDRESSES` |
| 고객센터 시간 | `shop.js` footer |
| AI 상담 동의·하루 30번·1000자·30일 삭제, 입금 전 취소만 승인 뒤 | 에이전트 설정·AGENT_CONSENT_REQUIRED·PAID_ORDER |
| 정렬 5가지·품절 빼기·색상, 소재·상품정보 제공고시(제조사·수입자·제조국), 함께 스타일링 | `list.html`, `product.html`·`product.js` |
| 후기: 별점과 글만(사진 없음), 고치기 됨(지우기 없음), 20개씩 | `order-view.js` reviewForm, `product.js` showReviews |
| 상품 문의: 회원만 씀, 답변대기·답변완료 | `product.js` 123~153줄 |

- 새 정책 자리: `{guest_cart_days}`(비회원 장바구니 일수), `{point_max_rate}`(적립금 최대 사용 비율), `{point_min_use}`(최소 사용 금액) — `FaqService.policyValues`
- 일부러 넣지 않은 것(기능이 없거나 확인 못 함): 쿠폰, 현금영수증, 소셜 로그인, 출고 요일, 회원 장바구니 보관 기간, 등급 기준 금액(관리자가 바꾸는 값이라 숫자는 안 씀)
- 시드 질문과 겹쳐 시험 하나(`FaqFlowTest` 숨김 시험)의 글을 "해외" → "남극"으로 바꿈
