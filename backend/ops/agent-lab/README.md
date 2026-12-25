# AI 운영센터 격리 시험

backend에서 실행한다. Java 21과 Node.js를 사용한다. Gradle 초기화 스크립트는 이 명령에서만 SQLite JDBC 시험 의존성을 추가한다.

```sh
./gradlew -I ops/agent-lab/lab.gradle agentLab
node ops/agent-lab/check-ui.js
```

Gradle을 시작할 수 없는 환경에서는 현재 소스로 컴파일한 애플리케이션 클래스, Spring 시험 런타임 의존성, org.xerial의 sqlite-jdbc 3.53.4.0을 CLASSPATH에 구성한 뒤 직접 실행할 수 있다.

```sh
out=$(mktemp -d)
javac -proc:none -parameters -d "$out" ops/agent-lab/LocalFlow.java
java -ea -cp "$out:$CLASSPATH" com.shoppingmall.agent.LocalFlow
```

LocalFlow는 임시 SQLite 파일을 생성하고 매번 무작위 암호와 키를 사용한다. MockMvc에 실제 관리자 인증·운영센터·승인 컨트롤러를 등록하고 AdminGate, JDBC 트랜잭션, 백그라운드 실행기와 SSE를 통과시킨다. 시험 후 실행기를 닫고 임시 파일을 삭제한다. 기존 DB와 외부 서비스에는 접속하지 않는다.

- 정상 주문과 100원 차이가 있는 주문을 검사하고, 재검사로 금액이 변하지 않는지 확인한다.
- 관리자 두 명이 로그인과 2단계 인증을 완료한다. 타인의 실행과 타임라인 관측을 분리하고 권한 회수 직후 실행과 조회를 점검한다.
- 응답 유실 시 거절·만료·입력 변경·이미 복구된 계획을 각각 시험한다. 네 요청이 같은 계획을 동시에 승인한 뒤 응답 일치와 결과 한 건을 확인한다.
- 고의로 변경한 입력 한 건이 행동 감사에 잡혀야 한다. 정상 승인에서는 주체·입력·승인·결과 네 판정이 모두 PASS여야 한다.
- Node 시험은 모의 DOM과 API로 화면 동작만 확인한다. 실제 브라우저 렌더링은 별도 검증 대상이다.

SQLite용 최소 스키마와 날짜·JSON·해시 함수 변환을 사용한다. IMMEDIATE 트랜잭션으로 쓰기를 직렬화하고 FOR UPDATE를 제외한다. 이 시험은 MySQL 제약, Flyway 적용, InnoDB 잠금 경합, 네트워크 성능, 전체 Spring Boot 기동을 검증하지 않는다. 전용 MySQL 시험은 OperationsFlowTest를 참조한다.
