# 작업 규칙

이 저장소에서 지켜 온 규칙을 한곳에 모았습니다. 새 규칙을 정하면 여기에 더합니다.

## 커밋
- 결정이나 변경 하나에 커밋 하나. 메시지는 한국어로, 무엇을 정하거나 바꿨는지 씁니다.
- `git add`는 바꾼 파일의 경로를 정확히 적어서 합니다(`git add .`·`-A` 쓰지 않음). 여러 작업이 한 폴더에서 같이 진행되기 때문입니다.
- 비밀값이 든 파일(`.env*`)은 커밋하지 않습니다. 예시는 [`backend/.env.example`](backend/.env.example)에 이름만 적습니다.
- 커밋 이메일은 GitHub noreply 주소를 씁니다.

## 파일을 두는 곳
| 무엇 | 어디 |
|---|---|
| 서버 코드 · 테스트 | `backend/src/main/java` · `backend/src/test/java` |
| 고객 화면 · 관리자 화면 | `backend/src/main/resources/static/shop` · `static/admin` |
| 화면 시안(실제 화면이 아닌 것) | `backend/src/main/resources/static/shop/drafts` |
| DB 변경 | `backend/src/main/resources/db/migration` (Flyway. 이미 적용한 파일은 고치지 않고 새 버전을 더함) |
| 설계 문서 · 구현 기록 · 점검 결과 | `docs/design` · `docs/implementation` · `docs/reviews` |

폴더 전체 설명은 [docs/README.md](docs/README.md)에 있습니다.

## 바꾸기 전에
- DB·API를 바꾸는 일은 설계 기록([docs/design/설계_기록.md](docs/design/설계_기록.md))에 근거가 있어야 합니다. 없으면 먼저 설계를 정합니다.
- 화면을 바꾸면 1440·768·390px에서 가로 넘침과 콘솔 오류를 확인합니다.
- 서버 코드를 바꾸면 `backend/`에서 `./gradlew test`를 실행합니다.
- 파일·폴더 삭제는 먼저 확인을 받습니다.

## 브랜치 · PR
지금은 `main`에 바로 커밋합니다. 브랜치 이름과 리뷰 절차는 아직 정하지 않았습니다. PR을 열 때는 [양식](.github/PULL_REQUEST_TEMPLATE.md)을 씁니다.
