# backend — 쇼핑몰 API 서버

Spring Boot 4.2.0 · Java 21 · Gradle · JPA · Flyway · MySQL 8.4

## 처음 실행
```bash
cd backend
cp .env.example .env          # 비밀번호 바꾸기(이미 있으면 건너뜀)
docker compose up -d          # 구현용 MySQL 8.4, 127.0.0.1:3307
./gradlew bootRun             # http://localhost:8080
curl localhost:8080/api/health   # {"status":"UP","mysql":"8.4.x","tables":70}
```

## 설계가 바뀌었을 때(개발 중)
```bash
python3 db/generate_schema.py         # db/schema.sql + V1__schema.sql 다시 만들기
docker compose down -v && docker compose up -d   # 개발 DB 지우고 새로 (데이터 사라짐)
./gradlew bootRun                     # Flyway가 V1을 다시 실행
```
운영을 시작하면 V1은 고정하고 바뀐 것만 V2, V3…로 더한다.

## 폴더
- `db/` 스키마 생성기와 생성 결과
- `src/main/java/com/shoppingmall/` 소스 (영역별 패키지: member, product, order, payment, delivery)
