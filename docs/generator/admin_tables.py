"""7. 물리 모델링 — 관리자 테이블을 Numbers로 만듦.
실행: python3 docs/generator/admin_tables.py  → docs/design/tables/관리자_테이블.numbers
근거: docs/design/설계_기록.md (D272~D281, Q134~Q140), 개인정보의 안전성 확보조치 기준(개인정보보호위원회고시 제2026-9호) 제2·5·6·7·8조.
모든 표의 등록·수정사용자번호와 작업자 칸 14개가 admin을 가리킨다(D280).
"""
from table_builder import SYS, build

# 컬럼: (논리, 물리, 키, 필수, 도메인, 기본값, 참조, 설명)
T = []
def table(name, kor, desc, cols, checks=(), idx=()):
    """테이블 하나를 목록 T에 더한다. 컬럼 끝에 시스템 컬럼(SYS)을 붙이고, 무결성 조건·인덱스도 함께 담는다."""
    T.append(dict(name=name, kor=kor, ent=kor, desc=desc, cols=cols + SYS, checks=list(checks), idx=list(idx)))

AUTO = "자동(AUTO_INCREMENT)"
# 자동 증가 일련번호 PK 컬럼 한 줄을 만든다(what: 무엇을 식별하는지 설명에 넣는 말).
def pk(kor, col, what): return (kor, col, "PK", "Y", "번호", AUTO, "", f"{what} 식별하는 일련번호. DB가 자동으로 부여한다")
ADMIN = "admin.admin_id"; ROLE = "admin_role.admin_role_id"
LAW = "개인정보의 안전성 확보조치 기준"

table("admin", "관리자", "핵심(주체).\n관리자 화면에 로그인하는 직원 1명. 사람마다 계정 하나이고 같이 쓰지 않는다(ADM-02).\n역할은 여러 개 맡을 수 있고(관리자역할배정) 맡은 역할이 받은 권한을 모두 합쳐 쓴다(D275, D316).\n생김: 전체 관리(FULL) 역할의 관리자가 발급할 때.\n퇴사하면 지우지 않고 중지하며(ADM-09), 중지 3년 뒤 이름을 지운다(D279)", [
    pk("관리자번호", "admin_id", "관리자 1명을"),
    ("관리자로그인식별값", "admin_login_identifier", "UK", "Y", "명", "", "", "관리자가 로그인할 때 쓰는 아이디. 영문 소문자·숫자 4~16자이고 다른 관리자와 겹칠 수 없다(ADM-02, D282). 이름을 지운 뒤에도 남는다(D279)"),
    ("관리자명", "admin_name", "", "Y", "명", "", "", "관리자의 이름. 중지 3년 뒤 '퇴사자'로 바꾼다(D279)"),
    ("관리자비밀번호해시", "admin_password_hash", "", "Y", "해시값", "", "", "비밀번호를 되돌릴 수 없게 바꾼 값(고시 제7조 1항). 규칙은 회원과 같은 10~16자, 2종류 이상"),
    ("관리자비밀번호변경일시", "admin_password_changed_at", "", "Y", "일시", "", "", "비밀번호를 마지막으로 정하거나 바꾼 일시. 발급·초기화할 때도 바뀐다"),
    ("비밀번호변경필요여부", "is_password_change_required", "", "Y", "여부", "true", "", "다음 로그인 때 비밀번호를 바꿔야 하면 true. 발급하거나 전체 관리 관리자가 초기화하면 true, 바꾸면 false(D278)"),
    ("관리자상태코드", "admin_status_code", "", "Y", "코드", "'ACTIVE'", "code(ADMIN_STATUS)", "ACTIVE 사용, SUSPENDED 중지. 퇴사하거나 업무에서 빠지면 중지한다(ADM-09)"),
    ("관리자중지일시", "admin_suspended_at", "", "", "일시", "", "", "중지한 일시. 3년 뒤 이름을 지울 때를 정한다(D279, D284). 다시 사용하면 비운다"),
    ("로그인실패횟수", "login_failure_count", "", "Y", "수량", "0", "", "비밀번호나 2단계 인증을 연달아 틀린 횟수. 로그인에 성공하거나 잠금이 끝나면 0"),
    ("잠금종료일시", "locked_until_at", "", "", "일시", "", "", "5번 틀려 잠긴 경우 잠금이 풀리는 일시(30분 뒤, D262를 따름). 잠기지 않았으면 비어 있다"),
    ("2단계인증비밀값", "two_factor_secret", "", "", "암호문", "", "", "일회용 비밀번호를 만드는 비밀값(암호화, 고시 제7조 1항). 확인할 때 원래 값이 필요해 해시가 아니다. 등록 전이면 비어 있다(D279)"),
    ("2단계인증등록일시", "two_factor_created_at", "", "", "일시", "", "", "2단계 인증을 등록한 일시. 등록 전이면 비어 있다"),
    ("2단계인증최종사용단계", "two_factor_last_used_step", "", "", "수량", "", "", "마지막으로 받은 인증번호의 시간 단계(30초 단위). 같거나 앞선 단계의 번호는 다시 받지 않는다(RFC 6238 5.2, D284). 등록 전이면 비어 있다"),
    ("최종로그인일시", "last_login_at", "", "", "일시", "", "", "마지막으로 로그인에 성공한 일시. 한 번도 안 했으면 비어 있다"),
    ("개인정보제거일시", "personal_data_removed_at", "", "", "일시", "", "", "중지 3년 뒤 관리자명을 '퇴사자'로 바꾸고 2단계 인증 값을 비운 일시(D279). 지우지 않았으면 비어 있다"),
], [
    ("CHECK", "admin_login_identifier, admin_name", "248. 빈 글자와 공백만 있는 값 금지. 로그인식별값은 영문 소문자·숫자 4~16자(회원 아이디와 같음, D282), 중복 금지(uk_admin_login_identifier)"),
    ("CHECK", "login_failure_count", "249. 0 이상"),
    ("CHECK", "two_factor_secret, two_factor_created_at, two_factor_last_used_step", "250. 둘 다 있거나 둘 다 없음. 2단계인증최종사용단계는 비밀값이 있을 때만, 0 이상(D284)"),
    ("CHECK", "admin_suspended_at", "266. SUSPENDED면 필수, ACTIVE면 없음(D284)"),
    ("CHECK", "personal_data_removed_at", "251. 값이 있으면 상태 SUSPENDED, 관리자명 '퇴사자', 2단계 인증 값 없음"),
    ("규칙", "로그인", "252. 5번 틀리면 30분 잠금(D262를 따름, 고시 제5조 6항), 비밀번호 10~16자 2종류 이상, 30분 동안 요청이 없으면 로그아웃(D279, 고시 제6조 4항), 2단계 인증은 늘 씀(D278, 고시 제6조 2항). 2단계 인증 등록 전·비밀번호 변경 필요 중에는 그 화면만 열림. 허용 IP는 서버 설정(D276)"),
    ("규칙", "퇴사", "중지 3년 뒤 이름을 지움(D279, 개인정보 보호법 제21조 1항)"),
    ("규칙", "맨 처음 관리자", "267. 관리자가 한 명도 없는 새 DB에서만 서버 설정 값으로 FULL 관리자 1명을 만들고, 이력의 작업자번호는 자기 자신(D284)"),
    ("규칙", "초기화", "268. 비밀번호 초기화와 2단계 인증 초기화(휴대폰 분실)는 전체 관리만, 따로 할 수 있음. 초기화하면 잠금도 풀림. 접속기록에 EDIT·ADMIN 메뉴·정보주체 ADMIN(대상 관리자번호)으로 1줄. 자기 계정의 역할(더하기·빼기)·상태는 못 바꿈(D284, D316)"),
    ("규칙", "코드 컬럼", "265. admin_status_code는 code 테이블 ADMIN_STATUS 값만(애플리케이션에서 검증)"),
    ("삭제", "admin", "253. 지우지 않고 중지만. 모든 표의 created_by·updated_by·작업자 칸이 가리키므로 삭제 거부(RESTRICT, 264, D280)"),
], [("uk_admin_login_identifier", "admin_login_identifier", "로그인할 때 아이디로 찾음, 중복 방지(ADM-02)")])

table("admin_role", "관리자역할", "핵심(유형·분류).\n같은 권한을 받는 관리자 묶음. FULL 전체 관리, PRODUCT 상품, CS 상담, SHIPPING 출고(D272).\n역할이 받은 권한은 관리자역할권한에, 역할을 맡은 관리자는 관리자역할배정에 있다.\n생김: 개발자가 처음 넣고, 전체 관리 관리자가 더할 수 있다.\n지우지 않고 사용여부를 끈다", [
    pk("관리자역할번호", "admin_role_id", "역할 하나를"),
    ("관리자역할코드", "admin_role_code", "UK", "Y", "코드", "", "", "역할을 프로그램에서 알아보는 영문 대문자 이름(예: FULL, PRODUCT, CS, SHIPPING). FULL은 끌 수 없다"),
    ("관리자역할명", "admin_role_name", "UK", "Y", "명", "", "", "화면에 보이는 역할 이름(예: 전체 관리, 상품)"),
    ("관리자역할설명", "admin_role_description", "", "", "내용", "", "", "이 역할이 맡는 일. 없으면 비어 있다"),
    ("사용여부", "is_used", "", "Y", "여부", "true", "", "관리자에게 새로 맡길 수 있으면 true. 이 역할을 맡은 사용 중인 관리자가 있으면 끌 수 없다"),
], [
    ("CHECK", "admin_role_code", "254. 영문 대문자와 밑줄만"),
    ("CHECK", "admin_role_name", "254. 빈 글자와 공백만 있는 값 금지"),
    ("규칙", "전체 관리", "255. FULL은 끄거나 지울 수 없고 모든 권한을 가짐. FULL을 맡은 사용 중인 관리자가 늘 1명 이상(마지막 한 명에게서 FULL을 빼거나 그 사람을 중지할 수 없음). 맡은 사용 중인 관리자가 있는 역할은 끌 수 없음(애플리케이션, D316)"),
    ("삭제", "admin_role", "지우지 않고 사용여부를 끔. 관리자역할배정·권한변경이력이 가리키면 삭제 거부(RESTRICT)"),
], [("uk_admin_role_code", "admin_role_code", "프로그램이 FULL 등을 찾음, 중복 방지"),
    ("uk_admin_role_name", "admin_role_name", "같은 이름의 역할을 막음")])

table("admin_permission", "관리자권한", "핵심(업무규칙).\n관리자가 할 수 있는 일 하나 = 메뉴 × 작업(D277). 작업은 VIEW 보기, EDIT 등록수정, DELETE 삭제, DOWNLOAD 내려받기.\n내려받기를 따로 두는 것은 개인정보 다운로드를 점검해야 해서다(고시 제8조 2항).\n생김: 개발자가 메뉴를 만들 때 넣는다. 관리자 화면에서 만들지 않는다", [
    pk("관리자권한번호", "admin_permission_id", "권한 하나를"),
    ("관리자권한명", "admin_permission_name", "", "Y", "명", "", "", "화면에 보이는 권한 이름(예: 회원 보기, 주문 내려받기)"),
    ("관리자메뉴코드", "admin_menu_code", "", "Y", "코드", "", "code(ADMIN_MENU)", "권한이 적용되는 관리자 메뉴. PRODUCT 상품, DISPLAY 전시, STOCK 재고, ORDER 주문, PAYMENT 결제, DELIVERY 배송, RETURN 반품, MEMBER 회원, INQUIRY 상담, ADMIN 관리자"),
    ("관리자작업코드", "admin_task_code", "", "Y", "코드", "", "code(ADMIN_TASK)", "그 메뉴에서 하는 일. VIEW 보기, EDIT 등록수정, DELETE 삭제, DOWNLOAD 내려받기만(로그인 등은 접속기록에만)"),
], [
    ("CHECK", "admin_task_code", "256. VIEW·EDIT·DELETE·DOWNLOAD만. (메뉴, 작업)은 중복 금지(uk_admin_permission_menu_task)"),
    ("규칙", "코드 컬럼", "265. admin_menu_code·admin_task_code는 code 테이블 ADMIN_MENU·ADMIN_TASK 값만(애플리케이션에서 검증)"),
    ("삭제", "admin_permission", "역할권한·권한변경이력이 가리키면 삭제 거부(RESTRICT)"),
], [("uk_admin_permission_menu_task", "admin_menu_code, admin_task_code", "같은 메뉴·작업 권한이 두 줄 생기지 않게")])

table("admin_role_permission", "관리자역할권한", "파생(교차).\n역할마다 받은 권한. 역할 × 권한마다 1줄(D275).\n역할의 권한을 바꾸면 그 역할을 맡은 관리자 모두에게 바로 적용된다(고시 제5조 2항).\n생김: 전체 관리 관리자가 역할에 권한을 더할 때.\n지움: 권한을 뺄 때(기록은 권한변경이력에 남음)", [
    ("관리자역할번호", "admin_role_id", "PK,FK", "Y", "번호", "", ROLE, "권한을 받은 역할의 번호"),
    ("관리자권한번호", "admin_permission_id", "PK,FK", "Y", "번호", "", "admin_permission.admin_permission_id", "역할이 받은 권한의 번호"),
], [
    ("규칙", "이력", "257. 권한을 더하거나 빼면 같은 처리 안에서 권한변경이력에 1줄(PERMISSION_ADD·PERMISSION_REMOVE, 고시 제5조 3항)"),
    ("삭제", "admin_role_permission", "권한을 빼면 이 줄을 지움. 역할·권한은 지우지 않으므로 FK는 RESTRICT"),
])

table("admin_permission_change_history", "관리자권한변경이력", "파생(이력).\n권한을 주고 바꾸고 없앤 기록(고시 제5조 3항). 계정 발급·관리자에게 역할을 더하고 뺀 일·중지·다시 사용과 역할에 권한을 더하고 뺀 일마다 1줄.\n누가 했는지는 작업자번호.\n생김: 위 일이 일어날 때 같은 처리 안에서(조건 257).\n고치지 않고 더하기만 하며 3년 뒤 지운다", [
    pk("관리자권한변경이력번호", "admin_permission_change_history_id", "권한 변경 1건을"),
    ("권한변경유형코드", "permission_change_type_code", "", "Y", "코드", "", "code(PERM_CHANGE_TYPE)", "ACCOUNT_CREATE 계정 발급, ROLE_ADD 관리자에게 역할 더함, ROLE_REMOVE 관리자에게서 역할 뺌(D316), SUSPEND 중지, REACTIVATE 다시 사용, PERMISSION_ADD 역할에 권한 더함, PERMISSION_REMOVE 역할에서 권한 뺌"),
    ("대상관리자번호", "target_admin_id", "FK", "", "번호", "", ADMIN, "계정에 대한 변경(발급·역할 더함·역할 뺌·중지·다시 사용)이면 그 관리자의 번호. 역할의 권한 변경이면 비어 있다"),
    ("대상관리자역할번호", "target_admin_role_id", "FK", "", "번호", "", ROLE, "계정을 발급할 때 준 역할, 관리자에게 더하거나 뺀 역할, 권한을 더하거나 뺀 역할의 번호. 중지·다시 사용이면 비어 있다(D316)"),
    ("관리자권한번호", "admin_permission_id", "FK", "", "번호", "", "admin_permission.admin_permission_id", "더하거나 뺀 권한의 번호. PERMISSION_ADD·PERMISSION_REMOVE일 때만 있다"),
    ("권한변경사유", "permission_change_reason", "", "", "내용", "", "", "바꾼 까닭(예: 퇴사, 업무 변경). 없으면 비어 있다"),
    ("권한변경일시", "permission_changed_at", "", "Y", "정밀일시", "now(6)", "", "바꾼 일시"),
    ("작업자번호", "worker_id", "FK", "Y", "번호", "", ADMIN, "바꾼 관리자의 번호(전체 관리 역할)"),
], [
    ("CHECK", "유형별 칸", "258. ACCOUNT_CREATE·ROLE_ADD·ROLE_REMOVE는 target_admin_id·target_admin_role_id 필수이고 admin_permission_id 없음. SUSPEND·REACTIVATE는 target_admin_id 필수이고 target_admin_role_id·admin_permission_id 없음. PERMISSION_ADD·PERMISSION_REMOVE는 target_admin_role_id·admin_permission_id 필수이고 target_admin_id 없음(D316)"),
    ("CHECK", "permission_change_reason", "258. 빈 글자 금지"),
    ("규칙", "보관", "259. 더하기만 하고 고치거나 지우지 않음(앱이 쓰는 DB 계정은 INSERT·SELECT만). 3년이 지나면 삭제 작업으로 지움(고시 제5조 3항). 삭제 작업은 따로 만든 DB 계정(이 표의 SELECT·DELETE만, WHERE로 줄을 고르려면 SELECT가 필요)으로(D282, D284)"),
    ("규칙", "코드 컬럼", "265. permission_change_type_code는 code 테이블 PERM_CHANGE_TYPE 값만(애플리케이션에서 검증)"),
    ("삭제", "admin_permission_change_history", "3년 지난 줄만 삭제 작업이 지움. 가리키는 관리자·역할·권한은 지우지 않으므로 FK는 RESTRICT"),
], [("idx_admin_permission_change_history_target", "target_admin_id, permission_changed_at", "한 관리자의 권한이 바뀐 기록을 시간순으로"),
    ("idx_admin_permission_change_history_changed_at", "permission_changed_at", "3년 지난 줄을 찾아 지움")])

table("admin_access_log", "관리자접속기록", "파생(이력).\n관리자의 모든 작업(로그인·로그아웃·로그인 실패·보기·수정·삭제·내려받기) 1건마다 1줄(D274).\n누가·언제·어디서·누구의 정보를·무엇을 남긴다(고시 제2조 3호). 개인정보를 열어 본 기록(ADM-01)도 여기 있다.\n생김: 관리자 요청을 처리할 때.\n고치지 않고 더하기만 하며 2년 뒤 지운다(D273, 고시 제8조)", [
    pk("관리자접속기록번호", "admin_access_log_id", "작업 1건을"),
    ("관리자번호", "admin_id", "FK", "", "번호", "", ADMIN, "작업한 관리자의 번호. 없는 아이디로 로그인에 실패했으면 비어 있다"),
    ("입력로그인식별값", "entered_login_identifier", "", "Y", "명", "", "", "로그인 때 입력한 아이디. 로그인 뒤의 작업이면 그 관리자의 아이디"),
    ("접속일시", "accessed_at", "", "Y", "정밀일시", "now(6)", "", "작업한 일시"),
    ("접속IP주소", "access_ip_address", "", "Y", "IP주소", "", "", "작업한 곳의 IP 주소(접속지, 고시 제2조 3호)"),
    ("관리자작업코드", "admin_task_code", "", "Y", "코드", "", "code(ADMIN_TASK)", "한 일. LOGIN 로그인, LOGIN_FAIL 로그인 실패, LOGOUT 로그아웃, VIEW 보기, EDIT 등록수정, DELETE 삭제, DOWNLOAD 내려받기"),
    ("관리자메뉴코드", "admin_menu_code", "", "", "코드", "", "code(ADMIN_MENU)", "작업한 메뉴. 로그인·로그아웃이면 비어 있다"),
    ("정보주체유형코드", "data_subject_type_code", "", "", "코드", "", "code(DATA_SUBJECT_TYPE)", "한 사람의 정보를 다뤘으면 그 사람이 누구인지의 종류. MEMBER 회원, ORDER 주문(비회원 주문자·받는 분), ARCHIVE 분리보관, ADMIN 관리자(비밀번호·2단계 인증 초기화 대상, D284). 여러 사람이면 비어 있다(D278)"),
    ("정보주체번호", "data_subject_id", "", "", "번호", "", "", "회원번호, 주문번호 또는 관리자번호. 지운 회원도 기록은 남아야 해서 FK가 아니다"),
    ("조회조건내용", "lookup_condition_content", "", "", "내용", "", "", "목록·검색·내려받기로 여러 사람을 다뤘으면 그때의 조회 조건(D278). 아니면 비어 있다"),
    ("대상수량", "target_quantity", "", "", "수량", "", "", "다룬 사람(줄) 수. 목록·내려받기일 때 있다"),
    ("접속거부여부", "is_access_denied", "", "Y", "여부", "false", "", "권한이 없어 거절한 요청이면 true(고시 제6조 1항 2호 유출 시도 탐지, D284)"),
    ("열람사유", "view_reason", "", "", "내용", "", "", "개인정보를 연 까닭. 분리보관을 열면 필수(ADM-01, D128)"),
], [
    ("CHECK", "admin_id", "260. 관리자번호가 없으면 작업은 LOGIN_FAIL만"),
    ("CHECK", "정보주체", "261. data_subject_type_code와 data_subject_id는 둘 다 있거나 둘 다 없음. target_quantity는 0 이상"),
    ("CHECK", "view_reason", "262. ARCHIVE면 필수, 빈 글자 금지(ADM-01)"),
    ("CHECK", "is_access_denied", "269. 거부면 작업은 VIEW·EDIT·DELETE·DOWNLOAD이고 메뉴 필수(D284)"),
    ("CHECK", "entered_login_identifier, lookup_condition_content", "248. 빈 글자 금지"),
    ("규칙", "보관", "263. 더하기만 하고 고칠 수 없게 함(앱이 쓰는 DB 계정은 INSERT·SELECT만, 고시 제8조 3항). 2년이 지나면 삭제 작업으로 지움(D273). 삭제 작업은 따로 만든 DB 계정(이 표의 SELECT·DELETE만, WHERE로 줄을 고르려면 SELECT가 필요)으로(D282, D284). 점검 주기는 내부 관리계획(고시 제8조 2항)"),
    ("규칙", "코드 컬럼", "265. admin_task_code·admin_menu_code·data_subject_type_code는 code 테이블 해당 그룹 값만(애플리케이션에서 검증)"),
    ("삭제", "admin_access_log", "2년 지난 줄만 삭제 작업이 지움. 관리자는 지우지 않으므로 FK는 RESTRICT"),
], [("idx_admin_access_log_accessed_at", "accessed_at", "2년 지난 줄 삭제, 기간별 점검"),
    ("idx_admin_access_log_admin", "admin_id, accessed_at", "사람별 점검(고시 제8조 2항)"),
    ("idx_admin_access_log_subject", "data_subject_type_code, data_subject_id, accessed_at", "누가 이 사람의 정보를 봤나(ADM-01)")])

table("admin_role_assignment", "관리자역할배정", "파생(교차).\n관리자마다 맡은 역할. 관리자 × 역할마다 1줄이고 한 사람이 여러 역할을 맡을 수 있다(D316).\n권한은 맡은 역할이 받은 권한을 모두 합친 것이다.\n생김: 계정을 발급할 때(1줄 이상), 전체 관리 관리자가 역할을 더할 때.\n지움: 역할을 뺄 때(기록은 권한변경이력에 남음). 중지한 관리자의 줄은 남겨 다시 사용할 때 그대로 쓴다", [
    ("관리자번호", "admin_id", "PK,FK", "Y", "번호", "", ADMIN, "역할을 맡은 관리자의 번호"),
    ("관리자역할번호", "admin_role_id", "PK,FK", "Y", "번호", "", ROLE, "관리자가 맡은 역할의 번호"),
], [
    ("규칙", "역할 수", "281. 사용 중(ACTIVE)인 관리자는 역할이 1개 이상(마지막 역할은 뺄 수 없음). 사용여부가 꺼진 역할은 새로 맡길 수 없음. 권한 확인은 맡은 역할의 권한을 모두 합쳐서 함(애플리케이션, D316)"),
    ("규칙", "이력", "257. 역할을 더하거나 빼면 같은 처리 안에서 권한변경이력에 1줄(ROLE_ADD·ROLE_REMOVE). 계정을 발급할 때 준 첫 역할은 ACCOUNT_CREATE 줄에 적고, 함께 준 다른 역할은 ROLE_ADD로 적음(고시 제5조 3항, D316)"),
    ("규칙", "전체 관리", "255. FULL을 맡은 사용 중인 관리자가 늘 1명 이상이도록, 마지막 한 명에게서 FULL을 뺄 수 없음(애플리케이션)"),
    ("삭제", "admin_role_assignment", "역할을 빼면 이 줄을 지움. 관리자·역할은 지우지 않으므로 FK는 RESTRICT"),
], [("idx_admin_role_assignment_role", "admin_role_id", "이 역할을 맡은 관리자 찾기(역할을 끌 때, FULL 관리자 수 확인)")])

if __name__ == "__main__":
    build(T, "관리자_테이블")
