# 무중단 배포 실험

[구현 요청서](Claude_Code_구현요청서.md)의 순서대로 진행합니다. 실험 코드는 원본과 떨어진 작업 복사본 `~/shoppingmall2-zdd`(브랜치 `exp/zero-downtime`)에 있고, 실험 환경은 그 안의 `deploy/zdd/`(Compose 프로젝트 `sm2-zdd`)입니다. 원본 코드·DB·컨테이너·`.env`는 쓰지 않습니다.

| 순서 | 단계 | 상태 | 결과 |
|---|---|---|---|
| 1 | 구조 분석 | 끝 | [01_구조분석.md](01_구조분석.md) |
| 2 | 독립 Compose | 끝 | MySQL 8.4(3317)·Redis 8.2·HAProxy 3.2·서버 이미지(temurin 21). 실험 DB에서 전체 시험 265개 중 실패 0, 건너뜀 6(임베딩 모델 없음). DB 변경 전용 실행(`migrate`) 확인 |
| 3 | 기본 전환 | 끝(1회) | 읽기 부하 50건/초·90초 동안 Blue v1 → Green v2: 요청 4,500건 중 실패 0. 새 슬롯 준비 6.2초, 옛 슬롯 정리 0초, 정상 종료 0.5초. p95 6.4ms·p99 8.4ms |
| 4 | 공유 세션 | 끝(1회 + 대조 1회) | 로그인한 20명이 80초 동안 계속 요청하는 중에 전환. **Redis 세션**: 53,640건 중 실패 0, 세션 유실 0. **대조(서버 메모리 세션)**: 56,570건 중 19,489건(34%)이 401(세션 유실). 슬롯을 오가는 로그인도 확인(`bin/session_check.py`) |
| 5 | 예약 작업 중복 방지 | 코드만 | `JobGate`(역할 all·worker·web·none), 단위 시험 3개 통과 |
| 6 | 정상 종료 | 설정만 | `server.shutdown: graceful`, 30초 |
| 7~13 | Shadow → 응답 비교 → Canary → 자동 롤백 → 대시보드 → 장애·성능 실험 → 문서 | 전 | |

## 실험 복사본에서 바꾼 원본 코드(원본 반영 전 승인 필요)
| 파일 | 바꾼 것 | 까닭 |
|---|---|---|
| `build.gradle` | Redis·Spring Session 라이브러리 | 공유 세션 |
| `application.yml` | Redis 건강 확인을 기본으로 끔 | 평소(개발·시험)에는 Redis가 없음 |
| `application-zdd.yml`(새 파일) | 실험 전용 설정 | 슬롯 이름·빌드 번호, 준비 상태에 DB·Redis 포함, Flyway 끔 |
| `common/ops/ZddSessionConfig`·`JobGate`·`MigrateOnly`(새 파일) | 세션·예약 작업 스위치·DB 변경 전용 실행 | 다중 서버 조건 |

| `OrderService.Recipient` | `implements Serializable` 한 단어 | Redis 세션은 자바 직렬화로 저장함. 지금 그대로면 결제 뒤 배송지 변경(추가배송비 결제)에서 세션 저장이 실패함(시험 `SessionSerializationTest`가 실패로 확인 → 고친 뒤 통과) |
| `ZddSessionConfig` | `memory-session` 프로필이면 끔 | 대조 실험용 |

## 실험하면서 틀렸던 것(무효 처리한 회차)
| 회차 | 무엇이 틀렸나 | 고친 것 |
|---|---|---|
| s4-1 | k6가 보낸 Origin(127.0.0.1:8090)이 게이트웨이 주소(haproxy:8080)와 달라 로그인이 모두 403. 결과는 세션과 무관 | Origin을 요청 주소와 같게 |
| s4-2 | k6는 반복마다 쿠키를 지움. 세션 유실처럼 보였지만 시험 도구 설정 문제 | `noCookiesReset: true` |
| 세션 확인 스크립트 첫 실행 | 슬롯 쿠키를 직접 넣으면서 세션 쿠키가 빠짐 | 두 쿠키를 함께 보냄 |

## 아직 확인 안 한 것
- 관리자 2단계 인증 중 전환, 비회원 주문 조회, 결제 중 배송지를 실제 화면 흐름으로 확인하지 않음
- Redis 세션에 관리자 2단계 인증의 새 비밀값이 잠시 들어감(서버 메모리일 때와 같은 값이지만 저장 위치가 바뀜). 보관 정책 설계 필요 ★
- 새 슬롯의 첫 요청이 최대 1.4초(JVM 예열 전). 예열 단계에서 다룸

## 이어서 할 일(2026-12-25 11:00 일시정지, 사용자 "나중에 이어줘")
- 실험 복사본 마지막 커밋 a25d744(브랜치 `exp/zero-downtime`, push 안 함). 실험 환경은 Blue v11 활성, 배포 상태 IDLE, reconcile OK로 멈춤
- 다시 켜기: `cd ~/shoppingmall2-zdd/deploy/zdd && docker compose up -d mysql redis comparator haproxy worker && BLUE_BUILD=v11 docker compose up -d --no-deps blue && bin/ctl.py reconcile`
- 끝낸 시나리오: A2 정상 배포(16,501건 실패 0) · B 금액 오류 Shadow 보류(손님 노출 0) · C 서비스 지연 300ms → Canary 1%에서 21초 만에 복귀 · D 오류율 5% → 20초 만에 복귀(손님 500 1건) · E 시작 실패 보류 · F 제어기 강제 종료 → resume으로 복귀, 중복 복귀 무시
- G1(서비스용 Green 중단)에서 제어기 결함 찾음: 죽은 슬롯을 '표본 부족'으로 보고 PAUSED에 머묾 → 고침(`new_alive`)
- **G2 재측정 끝(2026-12-25 23:43, 회차 `G2b-서비스Green중단-재측정`)**: Canary 10%에서 Green 강제 종료(23:45:43) → 준비 실패 2회 연속으로 16초 뒤 자동 복귀(23:45:59, 라우팅 0.00초). 부하 15,000건 중 실패 0(Green이 받은 45건 포함), p95 4.7ms·p99 6.7ms, 최대 3,012ms(죽은 Green에 갔다가 HAProxy가 다시 보낸 요청으로 보임 ◆ 확인 필요). 복귀 뒤 Blue v11 활성·reconcile OK. 1회
- **Redis(세션 저장소) 장애 끝(2026-12-26 01:35~01:38, 각 1회, 로그인 20명 + 읽기 50건/초, `bin/redis_outage.sh`·`bin/outage_report.py`)**
  - H1 `H1-Redis20초멈춤`(docker pause 20초): 멈춘 직후 약 11초 동안 로그인 요청은 4초씩 걸린 뒤 500(60건), 읽기는 정상. 이어서 준비 상태 확인(readiness에 redis 포함)이 3번 실패해 HAProxy가 Blue를 뺌 → **로그인과 무관한 상품 조회까지 약 12초 동안 전부 503**(읽기 601건). Redis가 돌아오고 4초 뒤 회복, 세션은 남음(메모리 유지)
  - H2 `H2-Redis재시작`(docker restart, 1초 안): 사이트는 안 멈춤(503 0, 읽기 실패 0). **로그인한 20명 모두 세션 유실**(내 정보 401). 장바구니 조회는 200(비회원으로 처리). 시험 도구가 다시 로그인하지 않아 401이 끝까지 이어짐(실제 손님은 다시 로그인해야 함)
  - H1b `H1b-Redis20초멈춤-readiness변경`(사용자 승인 "ㅇ"으로 실험 복사본 `application-zdd.yml` readiness에서 redis를 뺀 v17, 커밋 46ba3d9, Canary 배포 21,001건 실패 0): 같은 20초 멈춤에서 **상품 조회 4,480건 실패 0, HAProxy가 슬롯을 빼지 않음**. 로그인 요청만 4초씩 기다린 뒤 500(100건), Redis 복귀 즉시 회복·세션 남음. 1회
  - H1c `H1c-Redis20초멈춤-대기단축`(사용자 승인 "ㅇ"으로 실험 복사본 Redis 대기 2s→500ms ◆ + zdd 전용 `ZddSessionStoreGuard`(세션 필터 바깥에서 Redis 오류를 잡아 503 `SESSION_STORE_UNAVAILABLE`·"잠시 후 다시 시도해 주세요"·Retry-After 5)를 넣은 v18, 커밋 c181205, Canary 배포 21,001건 실패 0): 같은 20초 멈춤에서 **로그인 요청은 500 0건, 503 안내 397건(모두 앱이 보낸 것: 앱 로그 397건, HAProxy DOWN 0), 가장 오래 기다린 요청 1.5초**(전에는 4초). 상품 조회 4,488건 실패 0. Redis 복귀 즉시 회복·세션 남음. 1회
  - 정할 것 ★: Redis 재시작 때 세션을 지킬지(지금은 디스크 저장 끔, 지키면 관리자 2단계 인증 값도 디스크에 남음). 0.5초 값이 평소 느린 순간에 오탐을 내는지는 미검증 ◆
- 남은 것: Shadow 중단, 주문·모의 결제·업로드 중 전환(모의 결제사 필요), 예약 작업 시점 전환, 대시보드, `docs/점검/무중단배포/` 회차 보고서, ADR·상태머신·운영 매뉴얼 등 문서, 5분 시연 절차
- 허락 필요: 실수로 받은 `curlimages/curl` 이미지(38MB) 지울지. 원본에 옮길 코드(Recipient 직렬화 등)는 마지막에 묶어서 승인 요청
