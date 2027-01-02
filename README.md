# ORAE · 패션 자사몰

한 브랜드의 **온라인 스토어와 관리자 시스템**을 함께 구현한 프로젝트입니다. 고객이 색상과 사이즈를 골라 주문하면, 관리자는 같은 주문을 기준으로 재고를 확인하고 출고·교환·환불을 처리합니다.

**Java 21** · **Spring Boot 4.2** · **MySQL 8.4** · **Flyway** · **JavaScript**

설계와 구현은 AI 도구(Claude Code, Codex)와 함께 진행했고, 누가 무엇을 정했는지 기록으로 남겼습니다.

[주요 기능](#주요-기능) · [주문 처리](#주문-처리) · [기술 구성](#기술-구성) · [배포 실험](#배포-실험) · [로컬 실행](#로컬-실행)

| 고객 · 가상계좌 결제 | 관리자 · 재배송 송장 확인 |
|:---:|:---:|
| ![주문서에서 입금할 은행을 선택하는 화면](docs/implementation/검증_사진/03_손님_가상계좌_은행선택.png) | ![관리자가 재배송 후 새 송장을 확인하는 화면](docs/implementation/검증_사진/07_관리자_다시보냄_송장_생김.png) |

[모바일 장바구니부터 반품·환불까지 화면 더 보기 →](docs/implementation/검증_사진/README.md)

## 주요 기능

| 영역 | 고객 스토어 | 관리자 센터 |
|---|---|---|
| 상품 | 카테고리와 기획전 탐색, 색상·사이즈 선택, 함께 착용한 상품 조회 | 상품·단품 등록, 가격 및 재고 관리, 진열 순서와 코디 상품 설정 |
| 주문·결제 | 장바구니, 회원·비회원 주문, 적립금 사용, 카드·가상계좌 결제 | 주문 검색, 결제 상태 확인, 입금 기한 설정 |
| 배송·반품 | 배송 조회, 구매 확정, 취소·교환·반품 신청 | 출고, 송장 등록, 재배송, 반품 검수와 환불 처리 |
| 고객 관리 | 배송지 관리, 적립금 내역, 후기와 상품 문의 | 회원 조회, 적립금 조정, 문의 응대, 관리자 역할·권한 관리 |

### AI 상담과 운영 점검

고객은 채팅으로 **본인 주문의 배송 상태**를 확인하고, 관리자는 **오늘 출고할 주문과 부족한 재고**를 조회할 수 있습니다. 주문 취소나 적립금 조정은 요청 내용을 승인 카드에 보여 줍니다. 사용자가 승인하면 서버가 권한을 다시 확인하고 처리 이력을 남깁니다.

운영센터에서는 주문·결제·재고 기록을 대조하고 AI 도구 호출 이력을 규칙으로 점검합니다. 이 가운데 다섯 가지 점검은 5분마다 스스로 돌아 [관제 화면에 결과를 보여 줍니다](docs/implementation/AI에이전트/19_운영_점검_자동화_2027-01-02.md). 주문 복구와 [디지털 트윈](docs/implementation/AI에이전트/에이전트별/08_쇼핑몰_디지털_트윈/README.md)은 실험용입니다. 디지털 트윈은 한정 재고 주문과 결제 응답 유실을 메모리에서 재현해 미확인 거래를 추적합니다.

### 실시간 관제 화면

관리자 첫 화면은 결제 흐름(들어옴 → 상품준비 → 결제 완료), 단계별 주문상품 수, 지난 60분의 분 단위 그래프, 결제 하나를 점 하나로 찍은 점 그림, 방금 끝난 결제, 많이 팔린 상품을 1초마다 새로 그립니다(`/api/admin/stats/live/stream`). 이름·주소는 싣지 않습니다. 개발 환경에서는 가짜 결제 승인기(`PAYMENT_MODE=simulated`, 로컬 DB에서만 켜짐)와 프로그램 손님으로 화면이 움직이는 것을 볼 수 있고, AI 요금 장부($7에서 막음)의 사용액도 같은 화면에 보입니다. 기간별 매출은 기본 대시보드(`/admin/dashboard-classic.html`)에 남아 있습니다.

[실시간 집계](backend/src/main/java/com/shoppingmall/stats/LiveStatsService.java) · [가짜 결제 승인기 검토 기록](docs/implementation/교차검토/2027-01-01_04_가짜_결제_승인기.md) · [묻지 않고 정한 것](docs/implementation/AI협업/결정_기록.md)

[상담 도구와 승인 처리](backend/src/main/java/com/shoppingmall/agent/AgentService.java) · [운영 점검 규칙](backend/src/main/java/com/shoppingmall/agent/OperationalChecks.java) · [FAQ 유사 검색](docs/implementation/AI에이전트/기술정리_FAQ_유사검색.md)

## 주문 처리

같은 코트라도 **카키 M과 카키 L은 서로 다른 단품**입니다. 상품은 이름과 설명을 공유하고, 단품은 색상·사이즈별로 재고를 관리합니다. 주문상품에는 구매 당시의 상품명, 옵션, 수량과 단가를 저장합니다.

```mermaid
erDiagram
    PRODUCT ||--|{ PRODUCT_VARIANT : "색상과 사이즈"
    PRODUCT_VARIANT ||--o{ ORDER_ITEM : "주문한 단품"
    ORDERS ||--|{ ORDER_ITEM : "주문 내역"
    ORDERS ||--o{ PAYMENT_COLLECTION : "최초 결제와 추가 수납"
    PAYMENT_COLLECTION ||--o{ PAYMENT : "결제 시도"
```

### 동시성 제어 · 마지막 한 벌을 두 사람이 동시에 주문하면

1. **주문서 조회** 단계에서는 금액과 구매 가능 여부만 계산합니다.
2. **주문 확정 요청**이 들어오면 판매 가능 수량이 충분한 경우에만 단품의 예약 수량을 늘립니다. 수량 확인과 변경을 하나의 SQL 문으로 처리합니다.
3. **주문 저장** 중 한 품목이라도 실패하면 같은 트랜잭션에서 확보한 재고까지 되돌립니다. 같은 요청이 다시 들어오면 주문 요청 키로 중복을 구분합니다.

**데이터 정합성**은 주문 이후에도 점검합니다. 예를 들어 입금 전에 주문을 취소하면 예약 수량이 원래대로 돌아와야 합니다. 운영센터에서는 주문과 재고 기록을 대조하고, 배포 실험에서는 가상 고객이 같은 절차를 반복합니다.

[주문 처리 코드](backend/src/main/java/com/shoppingmall/order/service/OrderService.java) · [재고·중복 결제·환불 동시성 테스트](backend/src/test/java/com/shoppingmall/ConcurrencyTest.java) · [DB 마이그레이션](backend/src/main/resources/db/migration)

## 기술 구성

고객 스토어와 관리자 센터는 하나의 Spring Boot 애플리케이션에서 동작합니다. 각 화면은 JavaScript로 API를 호출하며, 서버는 상품·주문·결제·배송 등 업무별로 패키지를 나눴습니다.

| 영역 | 사용 기술 | 역할 |
|---|---|---|
| 화면 | HTML, CSS, JavaScript | 고객용 반응형 스토어와 관리자 업무 화면 |
| 서버 | Java 21, Spring Boot 4.2, Spring MVC | API, 업무 규칙, 트랜잭션 처리 |
| 데이터 | MySQL 8.4, Spring JDBC, JPA, Flyway | 주문·재고 저장, 조건부 갱신, 스키마 변경 관리 |
| 인증 | 세션, BCrypt, TOTP | 비밀번호 검증, 관리자 2단계 인증, 역할별 접근 제어 |
| 결제 | 토스페이먼츠 테스트 연동 | 결제 승인·취소 및 가상계좌 처리 |
| AI·검색 | Claude 연동, LangChain4j, ONNX | 상담 도구 호출과 FAQ 임베딩 검색 |
| 모니터링 | Actuator, Micrometer, Prometheus, Grafana | 애플리케이션 지표 수집과 대시보드 |
| 배포 실험 | Docker Compose, HAProxy, Redis | 서버 전환, 요청 분배, 로그인 세션 공유 |

[서버 패키지](backend/src/main/java/com/shoppingmall) · [고객 화면](backend/src/main/resources/static/shop) · [관리자 화면](backend/src/main/resources/static/admin) · [빌드 설정](backend/build.gradle)

## 배포 실험

**주문서에 170,000원이 표시됐는데 주문 금액이 170,100원으로 저장되면 어떻게 될까요?** 결함을 넣은 버전에서 가상 고객이 이 차이를 감지했고, 배포 판정은 `BLOCK`이었습니다.

아래 실험은 기본 앱과 분리된 환경에서 진행했습니다. 이 저장소에는 [실험 구성과 측정 기록](docs/implementation/무중단배포/README.md)이 있습니다.

| 검증 방식 | 확인한 내용 |
|---|---|
| Shadow Deployment | 같은 조회 요청을 두 버전에 보내 응답을 비교하고 고객에게는 기존 버전의 결과만 반환 |
| Business Logic Comparison | 가상 고객이 격리된 DB에서 같은 주문을 실행하고 금액·주문 상태·재고 변화를 비교 |
| Blue-Green Deployment | HAProxy로 서버를 전환하면서 Redis 공유 세션이 로그인 상태를 유지하는지 측정 |
| Canary Deployment | 검증을 통과한 버전으로 요청을 일부만 보내고, 단계별 결과를 확인하며 비율을 확대 |

### 검증 결과

| 시나리오 | 관측 결과 | 기록 |
|---|---|---|
| 주문 금액에 100원 추가 | 주문서와 저장 금액 불일치로 배포 차단 | [금액 비교](docs/implementation/무중단배포/미스터리쇼퍼/M5-결함-금액100원/report.md) |
| 한 개 주문에 재고 두 개 예약 | 예약 수량이 4개에서 6개로 증가해 배포 차단 | [재고 비교](docs/implementation/무중단배포/미스터리쇼퍼/deploy-v21-stock-double-1227-185645/report.md) |
| 같은 정상 버전끼리 15회 비교 | 매회 66개 규칙 모두 통과 | [반복 실행](docs/implementation/무중단배포/미스터리쇼퍼/repeat-v21-15회/report.md) |
| 로그인 사용자 20명, 80초간 서버 전환 | 서버별 메모리 세션에서 401 응답 19,489/56,570건, Redis 공유 세션에서 0/53,640건 | [조건별 1회 측정](docs/implementation/무중단배포/README.md) |

## 저장소 구조

```
backend/                  Spring Boot 애플리케이션
  src/main/java/          서버 코드 (업무별 패키지)
  src/main/resources/
    static/shop/          고객 화면 (drafts/ 는 시안)
    static/admin/         관리자 화면
    db/migration/         Flyway 마이그레이션
  src/test/java/          테스트
  db/                     스키마·예시 데이터 생성 스크립트
  ops/                    모니터링·실험 구성
docs/
  design/                 설계 기록, 설계 방법, 테이블 설계, 관계도
  implementation/         구현 기록, 설계-구현 대조표, 실험 기록
  reviews/                점검 결과
  generator/              설계 자료에서 문서·SQL을 만드는 스크립트
sql/                      테이블별 SQL
```

[문서 안내](docs/README.md) · [작업 규칙](CONTRIBUTING.md)

## 로컬 실행

JDK 21, Docker Compose, Bash, OpenSSL이 필요합니다. 저장소 루트에서 시작합니다.

**1. 환경 파일 준비**

```bash
cd backend
cp -n .env.example .env
```

처음 실행할 때 [환경 설정 예시](backend/.env.example)를 참고해 `.env`의 `DB_ROOT_PASSWORD`와 `DB_PASSWORD`를 설정합니다. `CRYPTO_AES_KEY`와 `CRYPTO_HMAC_KEY`는 `openssl rand -base64 32`를 각각 실행해 서로 다른 값으로 채웁니다. 기존 DB를 사용한다면 원래 키를 유지합니다.

**2. MySQL과 앱 실행**

```bash
docker compose up -d mysql
# MySQL이 연결을 받을 준비가 되면 최초 한 번 실행
./db/setup_users.sh
./gradlew bootRun
```

| 고객 스토어 | 관리자 로그인 | 서버 상태 |
|---|---|---|
| [상품 둘러보기](http://localhost:8081/shop/index.html) | [관리자 센터](http://localhost:8081/admin/login.html) | [API 상태 확인](http://localhost:8081/api/health) |

서버는 `8081`, MySQL은 `3307` 포트를 사용합니다. 상품 사진과 영상은 저장소에 포함되지 않습니다. 결제창은 토스페이먼츠 테스트 키가 필요하며, AI 상담은 기본적으로 꺼져 있습니다.

<details>
<summary>선택 기능과 테스트 실행</summary>

- **결제** · `.env`에 `TOSS_CLIENT_KEY`와 `TOSS_SECRET_KEY`를 설정합니다.
- **상담** · `AGENT_ENABLED=true`, `AGENT_MODE=local`로 외부 모델 호출 없이 규칙 기반 동작을 확인할 수 있습니다.
- **FAQ 검색** · `EMBEDDING_MODEL_DIR`에 ONNX 모델 폴더를 지정합니다. 모델이 없으면 키워드로 검색합니다.
- **테스트** · MySQL과 환경 설정을 준비한 뒤 `backend/`에서 `./gradlew test`를 실행합니다. 데이터를 생성·변경하는 통합 테스트가 있어 별도 테스트 DB 사용을 권장합니다.

[서버 실행과 API 안내](backend/README.md) · [테스트 코드](backend/src/test/java/com/shoppingmall) · [모니터링 구성](backend/ops)

</details>
