"""7. 물리 모델링 — 고객 테이블을 Numbers로 만듦.
실행: python3 docs/generator/customer_tables.py  → docs/design/tables/고객_테이블.numbers
근거: docs/design/설계_기록.md (D5, D17, D24, D42~D52, D67, D72~D79)
"""
from table_builder import SYS, build

# 컬럼: (논리, 물리, 키, 필수, 도메인, 기본값, 참조, 설명)
T = []
def table(name, kor, ent, desc, cols, checks, idx):
    """테이블 하나를 목록 T에 더한다. 컬럼 끝에 시스템 컬럼(SYS)을 붙이고, 무결성 조건·인덱스도 함께 담는다."""
    T.append(dict(name=name, kor=kor, ent=ent, desc=desc, cols=cols + SYS, checks=checks, idx=idx))

MID = ("회원번호", "member_id", "FK", "Y", "번호", "", "member.member_id")
CODE = "code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)"
BLANK = "빈 문자열과 공백만 있는 값을 허용하지 않음(D67)"
WD = "탈퇴 처리 때 함께 삭제(D75). 회원 행 자체는 삭제하지 않음(RESTRICT)"

table("member", "회원", "회원", "핵심(대상).\n가입한 개인 고객 1명에 1줄.\n비회원은 주문에만 저장하고 법인은 받지 않는다(D77).\n이름, 연락처, 생년월일, 현재 상태와 등급을 담고 이름·연락처는 암호화한다.\n휴대전화 1개로 계정 1개만 만들 수 있다(D76).\n생김: 약관 동의와 휴대전화 인증을 마치고 가입할 때.\n탈퇴해도 줄은 지우지 않고 개인정보를 비운다. 진행 중인 주문이 있으면 그 주문이 모두 끝난 뒤 비운다(D231).\n재가입 확인 값은 30일 뒤 비운다(D75)", [
    ("회원번호", "member_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "회원을 식별하는 일련번호. DB가 자동으로 부여하며 탈퇴 후에도 주문 연결을 위해 유지한다(D75)"),
    ("회원명", "member_name", "", "", "암호문", "", "", "회원 이름(예: 김하늘). 암호화해 저장한다. 소셜 가입에서 제공되지 않았거나 탈퇴하면 비어 있다(D74, D75)"),
    ("휴대전화번호", "mobile_phone_number", "", "", "암호문", "", "", "휴대전화 번호. 하이픈 없이 한 칸에 저장(예: 01012345678)하고 암호화한다. 탈퇴하면 비운다(D72)"),
    ("휴대전화해시", "mobile_phone_hash", "UK", "", "해시값", "", "", "휴대전화 번호를 비밀 키로 해시(HMAC)한 값. 암호문은 검색할 수 없으므로 중복 가입 검사와 아이디 찾기에 사용한다. 탈퇴하면 비운다(D76)"),
    ("휴대전화인증일시", "mobile_phone_verified_at", "", "", "일시", "", "", "현재 휴대전화 번호를 인증한 일시. 번호를 변경하면 다시 인증한다. 탈퇴하면 비운다(D76)"),
    ("이메일", "email", "", "", "암호문", "", "", "이메일 주소. 암호화해 저장한다. 아이디 가입은 필수(애플리케이션), 소셜에서 제공되지 않았거나 탈퇴하면 비어 있다"),
    ("이메일해시", "email_hash", "", "", "해시값", "", "", "이메일을 소문자로 바꿔 비밀 키로 해시한 값. 이메일로 아이디를 찾을 때 사용하며 중복을 허용한다. 이메일이 없으면 비어 있다(D79)"),
    ("생년월일", "birth_date", "", "", "일자", "", "", "생년월일(예: 2001-04-09). 아이디 가입은 필수이며 소셜 가입은 비어 있을 수 있다. 나이는 저장하지 않고 계산한다. 탈퇴하면 비운다(D74)"),
    ("성별코드", "gender_code", "", "", "코드", "", "code(GENDER)", "성별. F 여자, M 남자 중 하나. 선택 입력이며 입력하지 않았거나 탈퇴하면 비어 있다(Q5)"),
    ("회원상태코드", "member_status_code", "", "Y", "코드", "'ACTIVE'", "code(MEMBER_STATUS)", "회원 상태. ACTIVE 정상, SUSPENDED 정지(로그인 불가), WITHDRAWN 탈퇴 중 하나. 휴면은 두지 않는다(D75)"),
    ("회원등급번호", "member_grade_id", "FK", "Y", "번호", "", "member_grade.member_grade_id", "현재 회원 등급. 가입 시 기본 등급을 부여하며 등급 이력의 현재 행과 일치해야 한다(D77)"),
    ("적립금잔액", "point_balance_amount", "", "Y", "금액", "0", "", "지금 쓸 수 있는 적립금(원). 적립금변동이력에서 이 회원의 가장 최근 줄의 변동후적립금잔액과 같다(D322, 조건 291)"),
    ("가입일시", "joined_at", "", "Y", "일시", "now()", "", "회원 가입을 완료한 일시"),
    ("최종로그인일시", "last_login_at", "", "", "일시", "", "", "마지막으로 로그인에 성공한 일시. 가입 후 로그인한 적이 없으면 비어 있다"),
    ("탈퇴일시", "withdrawn_at", "", "", "일시", "", "", "탈퇴 처리를 완료한 일시. 탈퇴 회원에게만 값이 있다(D75)"),
    ("탈퇴휴대전화해시", "withdrawn_phone_hash", "", "", "해시값", "", "", "재가입 확인용 휴대전화 해시. 탈퇴 시 저장하고 30일이 지나면 비운다(D75)"),
    ("개인정보제거일시", "personal_data_removed_at", "", "", "일시", "", "", "탈퇴한 회원의 개인정보를 비운 일시. 진행 중인 주문이 있으면 그 주문이 모두 끝나 주문자 정보를 주문분리보관으로 복사한 뒤 비운다. 비우지 않았으면 비어 있다(D102, D231)"),
], [("CHECK", "member_status_code·withdrawn_at", "WITHDRAWN이면 withdrawn_at NOT NULL, 아니면 withdrawn_at·withdrawn_phone_hash NULL"),
    ("CHECK", "탈퇴 익명화", "personal_data_removed_at이 있으면 member_name·mobile_phone_number·mobile_phone_hash·mobile_phone_verified_at·email·email_hash·birth_date·gender_code 모두 NULL(D75, D231)"),
    ("CHECK", "personal_data_removed_at", "NULL이 아니면 WITHDRAWN이고 withdrawn_at 이후(D231)"),
    ("CHECK", "휴대전화", "WITHDRAWN이 아니면 mobile_phone_number·mobile_phone_hash·mobile_phone_verified_at NOT NULL(D76)"),
    ("CHECK", "이메일", "email과 email_hash는 함께 있거나 함께 NULL"),
    ("CHECK", "point_balance_amount", "282. 0 이상(D322)"),
    ("UK", "mobile_phone_hash", "한 휴대전화로 한 계정만 허용. NULL은 중복 허용(D76)"),
    ("규칙", "필수 입력", "아이디 가입은 회원명·이메일·생년월일 필수(애플리케이션). 소셜 가입은 휴대전화와 필수 약관만 필수(D74)"),
    ("규칙", "14세 미만", "가입 불가. 생년월일이 있으면 계산해 검사하고, 없으면 만 14세 이상 확인(terms의 AGE14) 동의를 받는다(개인정보 보호법 제22조의2, D78)"),
    ("규칙", "탈퇴 처리", "탈퇴할 때 아이디 회원은 비밀번호를 다시 확인(D263). 탈퇴하면 바로 WITHDRAWN으로 바꿔 로그인을 막음. 진행 중인 주문이 없으면 바로, 있으면 마지막 주문이 끝날 때 주문자 정보를 주문분리보관으로 복사하고 개인정보를 비움. 그 사이에는 같은 휴대전화로 다시 가입할 수 없음(애플리케이션, D102, D231)"),
    ("규칙", "로그인 유지", "로그인한 뒤 30분 동안 아무 요청이 없으면 로그아웃(애플리케이션, D263)"),
    ("규칙", "재가입", "탈퇴 후 30일 안에 같은 번호로 가입하면 withdrawn_phone_hash로 확인한다. 첫 구매 쿠폰 등 제한 방법은 혜택·이벤트 영역에서 정한다(D75)"),
    ("규칙", "거래기록 보존", "계약·청약철회 5년, 대금결제·공급 5년, 소비자 불만·분쟁 3년, 표시·광고 6개월 보존은 주문 이후 영역에서 분리 저장(전자상거래법 시행령 제6조)"),
    ("규칙", "암호화", "키는 DB 밖에 보관. 이름·연락처 암호화는 법정 의무 항목이 아니지만 보호를 위해 적용(안전성 확보조치 기준 제7조, D79)"),
    ("규칙", "코드 컬럼", "gender_code(GENDER)·member_status_code(MEMBER_STATUS)는 " + CODE),
    ("삭제", "member", "회원 행은 삭제하지 않고 WITHDRAWN으로 변경하며 개인정보를 비운다. 진행 중인 주문이 있으면 끝난 뒤 비운다(D75, D231)")],
  [("uk_member_phone", "mobile_phone_hash", "휴대전화 중복 검사와 아이디 찾기"),
   ("idx_member_email", "email_hash", "이메일로 아이디 찾기"),
   ("idx_member_grade", "member_grade_id", "등급별 회원 조회"),
   ("idx_member_rejoin", "withdrawn_phone_hash", "재가입 확인과 30일 경과 파기")])

table("member_login", "로그인수단", "로그인 수단", "파생(상세).\n회원이 로그인하는 방법(아이디·네이버·카카오·구글).\n회원 1명이 여러 개를 가지며 방법마다 1줄이다.\n같은 아이디·소셜 계정은 한 회원에게만 연결한다.\n탈퇴하지 않은 회원은 1개 이상 있어야 한다.\n생김: 가입하거나 소셜 계정을 연결할 때.\n지움: 탈퇴할 때(D74, D75)", [
    ("로그인수단번호", "member_login_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "로그인 수단을 식별하는 일련번호"),
    MID + ("이 수단으로 로그인하는 회원의 번호",),
    ("로그인수단코드", "login_method_code", "", "Y", "코드", "", "code(LOGIN_METHOD)", "로그인 수단. ID 아이디, NAVER 네이버, KAKAO 카카오, GOOGLE 구글 중 하나(D74)"),
    ("로그인식별값", "login_identifier", "", "Y", "명", "", "", "로그인 식별 값. ID는 회원이 정한 아이디(영문 소문자+숫자 4~16자), 소셜은 제공자가 부여한 고유 번호"),
    ("연결일시", "linked_at", "", "Y", "일시", "now()", "", "이 수단을 회원에 연결한 일시"),
], [("UK", "login_method_code, login_identifier", "같은 아이디·소셜 계정은 한 회원에만 연결"),
    ("UK", "member_id, login_method_code", "한 회원은 수단마다 하나만 연결"),
    ("CHECK", "login_identifier", "ID이면 영문 소문자와 숫자 4~16자. " + BLANK),
    ("규칙", "마지막 수단", "탈퇴하지 않은 회원은 로그인 수단이 1개 이상이어야 함(애플리케이션)"),
    ("규칙", "login_method_code", CODE),
    ("삭제", "member_id", WD)],
  [("uk_member_login_identifier", "login_method_code, login_identifier", "로그인할 때 회원 조회"),
   ("uk_member_login_method", "member_id, login_method_code", "회원의 로그인 수단 조회")])

table("member_password", "비밀번호", "비밀번호", "파생(상세).\n아이디로 로그인하는 회원의 비밀번호와 잠금 정보.\n비밀번호 원문은 저장하지 않고 해시만 저장한다.\n회원 1명에 1줄이며 소셜만 쓰는 회원은 줄이 없다.\n연속 실패 횟수와 잠금 종료 일시를 담는다(5번 틀리면 30분 잠금, D262).\n생김: 아이디로 가입하거나 비밀번호를 처음 정할 때.\n지움: 탈퇴할 때(D75)", [
    ("회원번호", "member_id", "PK,FK", "Y", "번호", "", "member.member_id", "비밀번호의 주인인 회원의 번호(1:1)"),
    ("비밀번호해시", "password_hash", "", "Y", "해시값", "", "", "비밀번호를 일방향 암호화한 값. 원문은 저장하지 않는다(안전성 확보조치 기준 제7조)"),
    ("비밀번호변경일시", "password_changed_at", "", "Y", "일시", "now()", "", "비밀번호를 마지막으로 설정하거나 변경한 일시"),
    ("로그인실패횟수", "login_failure_count", "", "Y", "수량", "0", "", "연속으로 로그인에 실패한 횟수. 로그인에 성공하면 0으로 되돌린다"),
    ("잠금종료일시", "locked_until_at", "", "", "일시", "", "", "로그인 잠금이 풀리는 일시. 잠기지 않았으면 비어 있다"),
], [("CHECK", "login_failure_count", ">= 0"),
    ("규칙", "비밀번호 규칙", "영문 대소문자·숫자·특수문자 중 2가지 이상, 10~16자(현행 키르시). 해시 전에 애플리케이션에서 검사"),
    ("규칙", "질문·답변", "비밀번호 확인 질문·답변은 저장하지 않고 인증요청으로 대신한다(D73)"),
    ("규칙", "행 존재", "member_login에 ID 수단이 있는 회원만 행을 가진다(애플리케이션)"),
    ("규칙", "잠금 기준", "연속 5번 틀리면 30분 잠금(locked_until_at = 5번째 실패 + 30분). 잠긴 동안은 맞는 비밀번호도 거부. 로그인에 성공하거나 잠금이 끝나면 실패 횟수를 0부터 다시 셈. 비회원 조회 잠금과 같은 기준(애플리케이션, D230, D262)"),
    ("삭제", "member_id", WD)], [])

table("member_verification", "인증요청", "인증 요청", "파생(상세).\n휴대전화·이메일로 보낸 인증번호나 링크의 요청 1건에 1줄.\n목적은 가입, 아이디 찾기, 비밀번호 재설정, 연락처 변경이며 다른 목적에는 쓸 수 없다.\n인증번호는 해시만 저장하고 틀린 횟수와 유효 기간을 담는다.\n가입 전이면 회원번호가 비어 있다.\n생김: 인증을 요청할 때마다.\n지움: 만료하고 3개월이 지나거나 탈퇴할 때(D73, D75, D76, D266)", [
    ("인증요청번호", "member_verification_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "인증 요청을 식별하는 일련번호"),
    ("회원번호", "member_id", "FK", "", "번호", "", "member.member_id", "인증을 요청한 회원의 번호. 가입 전이면 비어 있다"),
    ("인증목적코드", "verification_purpose_code", "", "Y", "코드", "", "code(VERIFY_PURPOSE)", "인증 목적. JOIN 회원가입, FIND_ID 아이디 찾기, RESET_PASSWORD 비밀번호 재설정, CHANGE_CONTACT 연락처 변경 중 하나"),
    ("인증매체코드", "verification_channel_code", "", "Y", "코드", "", "code(VERIFY_CHANNEL)", "인증 매체. SMS 문자, EMAIL 이메일 중 하나"),
    ("인증대상", "verification_target", "", "Y", "암호문", "", "", "인증번호·링크를 보낸 휴대전화 번호 또는 이메일. 암호화해 저장한다"),
    ("인증해시", "verification_hash", "", "Y", "해시값", "", "", "인증번호 또는 링크 값을 해시한 값. 원문은 저장하지 않는다"),
    ("시도횟수", "attempt_count", "", "Y", "수량", "0", "", "인증번호를 잘못 입력한 횟수. 무작위 대입을 막기 위해 사용한다(D79)"),
    ("만료일시", "expires_at", "", "Y", "일시", "", "", "인증번호·링크의 유효 기간이 끝나는 일시"),
    ("인증완료일시", "verified_at", "", "", "일시", "", "", "인증에 성공한 일시. 성공하지 않았으면 비어 있으며, 값이 있으면 다시 사용할 수 없다"),
], [("CHECK", "expires_at", "created_at보다 이후"),
    ("CHECK", "verified_at", "NULL이거나 expires_at 이하"),
    ("CHECK", "attempt_count", ">= 0"),
    ("규칙", "목적 일치", "한 목적으로 받은 인증을 다른 목적에 사용할 수 없음(애플리케이션)"),
    ("규칙", "유효 시간·횟수", "인증번호는 숫자 6자리이며 보낸 뒤 3분 안에 입력(expires_at = 등록일시 + 3분). 5번 틀리면 그 요청은 더 쓸 수 없고 새로 요청. 인증에 성공한 뒤 30분 안에 가입·변경을 마쳐야 함(애플리케이션, D263)"),
    ("규칙", "코드 컬럼", CODE),
    ("삭제", "member_verification", "만료일시부터 3개월이 지나면 매일 한 번 삭제. 탈퇴 시에도 삭제(애플리케이션, D75, D266)")],
  [("idx_member_verification_member", "member_id", "회원별 인증 요청 조회"),
   ("idx_member_verification_expiry", "expires_at", "만료된 요청 삭제")])

table("member_address", "배송지", "배송지", "파생(상세).\n회원이 주소록에 등록한 받는 사람과 주소.\n회원 1명에 10개까지이고 기본 배송지는 1개다.\n주문할 때 주문배송지에 복사하므로 고치거나 지워도 예전 주문은 바뀌지 않는다(D87).\n고정하면 최근 배송 주소로 자동 변경되지 않는다.\n생김: 가입 때 주소를 적거나 배송지를 등록할 때.\n지움: 회원이 지우거나 탈퇴할 때(D75, D77)", [
    ("배송지번호", "member_address_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "배송지를 식별하는 일련번호"),
    MID + ("배송지를 등록한 회원의 번호",),
    ("배송지명", "address_name", "", "Y", "명", "", "", "회원이 정한 배송지 이름(예: 집, 회사). 가입 때 입력한 주소는 '기본 배송지'로 저장한다"),
    ("수령인명", "recipient_name", "", "Y", "암호문", "", "", "받는 사람 이름. 암호화해 저장한다"),
    ("수령인휴대전화번호", "recipient_mobile_phone_number", "", "Y", "암호문", "", "", "받는 사람 휴대전화 번호. 하이픈 없이 암호화해 저장한다(D72)"),
    ("수령인전화번호", "recipient_phone_number", "", "", "암호문", "", "", "받는 사람 일반전화 번호. 선택 입력이며 암호화해 저장한다"),
    ("우편번호", "postal_code", "", "Y", "우편번호", "", "", "다섯 자리 우편번호(예: 06236). 앞자리 0을 지키기 위해 문자로 저장한다"),
    ("기본주소", "base_address", "", "Y", "암호문", "", "", "우편번호 검색으로 채워지는 주소. 암호화해 저장한다(Q5)"),
    ("나머지주소", "detail_address", "", "", "암호문", "", "", "동·호수 등 나머지 주소. 선택 입력이며 암호화해 저장한다(Q5)"),
    ("기본여부", "is_default", "", "Y", "여부", "false", "", "기본 배송지 여부. 회원마다 하나만 true"),
    ("고정여부", "is_fixed", "", "Y", "여부", "false", "", "고정 여부. true이면 최근 배송 주소로 자동 변경되지 않는다(현행 키르시의 주소록 고정)"),
], [("CHECK", "postal_code", "숫자 5자리"),
    ("CHECK", "address_name", BLANK),
    ("규칙", "최대 개수", "회원당 10개까지(애플리케이션, D77)"),
    ("규칙", "기본 배송지", "배송지가 있으면 1개는 기본. 기본을 삭제하면 남은 배송지 중 가장 최근에 등록한 것을 기본으로 지정(애플리케이션, D263)"),
    ("규칙", "주문", "주문할 때는 주소를 주문에 복사한다. 배송지를 수정·삭제해도 예전 주문은 바뀌지 않음(주문·배송 영역)"),
    ("삭제", "member_id", WD)],
  [("uk_member_address_default", "(CASE WHEN is_default THEN member_id END)", "함수 인덱스(D80, D267): 조건이 맞지 않는 줄은 NULL이 되어 고유 검사에서 빠짐. 회원마다 기본 배송지 하나만 허용"),
   ("idx_member_address_member", "member_id", "회원의 배송지 목록 조회")])

table("member_grade", "회원등급", "회원 등급", "핵심(유형·분류).\n회원 등급의 이름, 최소 구매 금액, 합산 개월 수, 추가 적립률.\n최소 구매 금액이 0인 기본 등급이 1개 있어야 한다.\n실제 등급과 기준 금액은 운영자가 정한다(미정).\n생김: 관리자가 등급을 등록할 때.\n쓰지 않으면 지우지 않고 사용여부를 끄며, 회원이나 이력이 가리키면 삭제 거부(D77)", [
    ("회원등급번호", "member_grade_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "회원 등급을 식별하는 일련번호"),
    ("회원등급명", "member_grade_name", "UK", "Y", "명", "", "", "화면에 표시되는 등급 이름(예: 일반, VIP)"),
    ("최소구매금액", "minimum_purchase_amount", "", "Y", "금액", "0", "", "이 등급이 되기 위한 최소 구매 금액(원). 기본 등급은 0"),
    ("산정개월수", "calculation_month_count", "", "", "수량", "", "", "구매 금액을 합산하는 최근 개월 수(예: 6). 비어 있으면 전체 기간을 합산한다"),
    ("추가적립률", "extra_point_rate", "", "Y", "율소수", "0", "", "구매 금액에 추가로 적립하는 비율(%, 예: 1.0). 쿠폰 등 다른 혜택은 혜택 영역에서 정한다"),
    ("정렬순번", "sort_sequence", "", "Y", "순번", "0", "", "등급의 높낮이 순서. 숫자가 클수록 높은 등급"),
    ("사용여부", "is_used", "", "Y", "여부", "true", "", "등급 사용 여부. 쓰지 않는 등급은 삭제하지 않고 false로 변경한다"),
], [("CHECK", "minimum_purchase_amount", ">= 0"),
    ("CHECK", "calculation_month_count", "NULL이거나 1 이상"),
    ("CHECK", "extra_point_rate", "0 ~ 100"),
    ("CHECK", "member_grade_name", BLANK),
    ("규칙", "기본 등급", "사용 중인 등급 중 최소 구매 금액이 0인 등급이 하나 있어야 함(애플리케이션)"),
    ("규칙", "등급 종류", "키르시 캡처에는 한 등급(추가 적립 1%)만 보임. 실제 등급과 기준 금액은 운영자가 정한다(미정)"),
    ("삭제", "member_grade", "회원이나 이력이 참조하면 삭제 거부(RESTRICT)")],
  [("uk_member_grade_name", "member_grade_name", "등급 이름 중복 방지")])

table("member_grade_history", "회원등급이력", "회원 등급 이력", "파생(이력).\n회원에게 어느 등급이 언제부터 언제까지 적용됐는지, 왜 바뀌었는지.\n종료 일시가 빈 줄이 현재 등급이며 회원마다 1줄이고 회원의 등급과 같아야 한다.\n같은 회원의 기간은 겹칠 수 없다.\n생김: 가입, 정기 산정, 관리자 조정 때마다.\n회원 줄을 지우지 않으므로 탈퇴해도 남는다.\n선분 이력(D77, D80)", [
    ("회원번호", "member_id", "PK,FK", "Y", "번호", "", "member.member_id", "등급이 적용된 회원의 번호"),
    ("등급시작일시", "grade_start_at", "PK", "Y", "정밀일시", "", "", "등급 적용을 시작한 일시"),
    ("등급종료일시", "grade_end_at", "", "", "정밀일시", "", "", "등급 적용이 끝난 일시(이 시각 전까지 적용). 현재 등급이면 비어 있다"),
    ("회원등급번호", "member_grade_id", "FK", "Y", "번호", "", "member_grade.member_grade_id", "해당 기간에 적용된 등급"),
    ("등급변경사유코드", "grade_change_reason_code", "", "Y", "코드", "", "code(GRADE_CHG_RSN)", "변경 사유. JOIN 가입, REGULAR 정기 산정, MANUAL 관리자 조정 중 하나. 조정한 관리자는 created_by에 남는다"),
], [("CHECK", "grade_end_at", "NULL이거나 grade_start_at보다 이후"),
    ("규칙", "member_id, 기간", "같은 회원의 기간은 겹칠 수 없음. MySQL에는 배제 제약이 없어 트리거나 애플리케이션에서 검증(D80)"),
    ("UK", "member_id", "회원마다 현재 등급(grade_end_at이 빈 줄)은 하나(uk_member_grade_current)"),
    ("규칙", "현재 등급", "현재 행의 등급은 member.member_grade_id와 일치. 한 트랜잭션에서 함께 변경"),
    ("규칙", "grade_change_reason_code", CODE),
    ("삭제", "member_id", "회원 행을 삭제하지 않으므로 이력도 유지(RESTRICT)")],
  [("uk_member_grade_current", "(CASE WHEN grade_end_at IS NULL THEN member_id END)", "함수 인덱스(D80, D267): 조건이 맞지 않는 줄은 NULL이 되어 고유 검사에서 빠짐. 현재 등급 한 행 보장"),
   ("idx_member_grade_history_grade", "member_grade_id", "등급별 이력 조회")])

table("member_status_history", "회원상태이력", "회원 상태 이력", "파생(이력).\n회원 상태(정상·정지·탈퇴)가 언제, 무엇에서 무엇으로, 왜 바뀌었는지 바뀔 때마다 1줄.\n정지하면 사유가 필수이고 개인정보는 적지 않는다.\n탈퇴는 되돌릴 수 없다.\n현재 상태는 회원에 있다.\n생김: 가입하거나 상태가 바뀔 때.\n회원 줄을 지우지 않으므로 탈퇴해도 남는다.\n점 이력(D75)", [
    ("회원번호", "member_id", "PK,FK", "Y", "번호", "", "member.member_id", "상태가 변경된 회원의 번호"),
    ("상태변경일시", "status_changed_at", "PK", "Y", "정밀일시", "now(6)", "", "상태가 변경된 일시"),
    ("이전상태코드", "previous_status_code", "", "", "코드", "", "code(MEMBER_STATUS)", "변경 전 회원 상태. 처음 가입한 경우 비어 있다"),
    ("이후상태코드", "changed_status_code", "", "Y", "코드", "", "code(MEMBER_STATUS)", "변경 후 회원 상태"),
    ("상태변경사유", "status_change_reason", "", "", "내용", "", "", "변경 사유(예: 부정 구매로 정지). 정지할 때는 필수이며 개인정보를 적지 않는다"),
], [("CHECK", "changed_status_code", "previous_status_code와 달라야 함"),
    ("CHECK", "status_change_reason", "SUSPENDED로 변경하면 NOT NULL. " + BLANK),
    ("CHECK", "previous_status_code", "WITHDRAWN이면 안 됨. 탈퇴는 되돌릴 수 없고 새로 가입함(D75)"),
    ("규칙", "코드 컬럼", "MEMBER_STATUS. " + CODE),
    ("삭제", "member_id", "회원 행을 삭제하지 않으므로 이력도 유지(RESTRICT)")], [])

table("terms", "약관", "약관", "핵심(업무규칙).\n이용약관·개인정보·14세 이상·비회원 개인정보·문자·이메일 수신 약관의 내용을 버전마다 1줄.\n같은 유형에서 시행일이 지난 가장 높은 버전이 현재 약관이다.\n시행한 내용은 고치지 않고 새 버전을 등록하므로 무엇에 동의했는지 증명할 수 있다.\n생김: 관리자가 새 버전을 등록할 때.\n동의한 기록이 있으면 삭제 거부(D78)", [
    ("약관번호", "terms_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "약관 버전을 식별하는 일련번호"),
    ("약관유형코드", "terms_type_code", "", "Y", "코드", "", "code(TERMS_TYPE)", "약관 유형. USE 이용약관, PRIVACY 개인정보 수집·이용, AGE14 만 14세 이상 확인, GUEST_PRIVACY 비회원 개인정보, SMS 문자 수신, EMAIL 이메일 수신 중 하나(D78)"),
    ("약관버전", "terms_version", "", "Y", "수량", "", "", "유형 안에서 1부터 증가하는 버전 번호"),
    ("약관제목", "terms_title", "", "Y", "명", "", "", "화면에 표시되는 약관 제목"),
    ("약관내용", "terms_content", "", "Y", "내용", "", "", "약관 전문. 시행 후에는 수정하지 않는다"),
    ("필수여부", "is_required", "", "Y", "여부", "", "", "필수 동의인지 여부. 가입의 USE·PRIVACY·AGE14와 비회원 주문의 USE·GUEST_PRIVACY·AGE14는 true, SMS·EMAIL은 false(D132)"),
    ("시행일시", "effective_at", "", "Y", "일시", "", "", "이 버전을 적용하기 시작한 일시. 같은 유형에서 시행일이 지난 가장 높은 버전이 현재 약관이다"),
], [("UK", "terms_type_code, terms_version", "유형마다 버전 중복 불가"),
    ("UK", "terms_type_code, effective_at", "같은 유형의 시행 일시 중복 불가"),
    ("CHECK", "terms_version", ">= 1"),
    ("CHECK", "is_required", "SMS·EMAIL은 false(선택 동의)"),
    ("CHECK", "terms_title, terms_content", BLANK),
    ("규칙", "terms_type_code", CODE),
    ("삭제", "terms", "동의 이력이 참조하면 삭제 거부(RESTRICT)")],
  [("uk_terms_version", "terms_type_code, terms_version", "유형별 현재 약관 조회")])

table("member_terms_agreement", "약관동의이력", "약관 동의 이력", "파생(이력).\n회원이 어느 약관 버전에 언제 동의하거나 철회했는지 의사를 표시할 때마다 1줄.\n가장 최근 줄이 현재 상태다.\n수신 동의는 처리 결과를 알린 일시와 2년마다 안내한 일시도 담고, 그 두 칸 말고는 고치지 않는다.\n필수 약관의 철회는 탈퇴로 처리한다.\n비회원의 동의는 주문약관동의에 둔다(D94).\n생김: 가입, 동의, 철회 때마다.\n탈퇴해도 회원번호로만 남는다.\n보관 기간은 미정(D78)", [
    ("동의이력번호", "member_terms_agreement_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "동의 이력을 식별하는 일련번호"),
    MID + ("동의하거나 철회한 회원의 번호",),
    ("약관번호", "terms_id", "FK", "Y", "번호", "", "terms.terms_id", "동의하거나 철회한 약관 버전의 번호"),
    ("동의여부", "is_agreed", "", "Y", "여부", "", "", "true 동의(유지 확인 포함), false 철회·거부. 가장 최근 행이 현재 상태다"),
    ("동의변경일시", "agreement_changed_at", "", "Y", "정밀일시", "now(6)", "", "동의·철회 의사를 표시한 일시. 같은 초에 두 번 바꿔도 고유 키가 부딪히지 않게 백만분의 1초까지 저장한다(D270)"),
    ("결과통지일시", "result_notified_at", "", "", "일시", "", "", "SMS·이메일 수신 동의·철회의 처리 결과를 회원에게 알린 일시. 의사 표시일부터 14일 이내. 수신 동의가 아닌 약관은 비어 있다(정보통신망법 시행령 제62조의2, D78)"),
    ("재확인일시", "reconfirmed_at", "", "", "일시", "", "", "수신 동의 여부를 2년마다 확인해 안내한 마지막 일시. 확인한 적이 없거나 수신 동의가 아니면 비어 있다(같은 영 제62조의3, D78)"),
], [("UK", "member_id, terms_id, agreement_changed_at", "같은 시각의 중복 기록 금지"),
    ("CHECK", "result_notified_at, reconfirmed_at", "NULL이거나 agreement_changed_at 이후"),
    ("규칙", "필수 약관 철회", "필수 약관의 철회는 회원 탈퇴로 처리(애플리케이션)"),
    ("규칙", "수신 철회", "마지막 동의가 false면 광고를 보내지 않음(정보통신망법 제50조 제2항)"),
    ("규칙", "야간 광고", "오후 9시~오전 8시 광고는 별도 동의가 필요하므로 보내지 않음(정보통신망법 제50조 제3항, D78)"),
    ("규칙", "수정", "result_notified_at·reconfirmed_at 외에는 수정하지 않음"),
    ("삭제", "member_id", "동의 증명을 위해 탈퇴 후에도 회원번호로만 유지. 보관 기간은 미정(RESTRICT)")],
  [("uk_member_terms_agreement", "member_id, terms_id, agreement_changed_at", "회원의 약관별 최근 동의 조회"),
   ("idx_member_terms_agreement_terms", "terms_id", "약관 버전별 동의 조회")])

table("member_change_history", "회원정보변경이력", "회원 정보 변경 이력", "파생(이력).\n이름·휴대전화·이메일·생년월일·성별·비밀번호가 언제, 무엇에서 무엇으로 바뀌었는지 항목마다 1줄.\n값은 암호화하고 비밀번호는 바뀐 사실만 남긴다.\n생김: 이 항목들이 바뀔 때마다.\n탈퇴하면 이전·이후 값을 비우고 바뀐 사실만 남긴다.\n점 이력(D75)", [
    ("회원변경번호", "member_change_history_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "회원 정보 변경 이력을 식별하는 일련번호"),
    MID + ("정보가 변경된 회원의 번호",),
    ("변경항목코드", "changed_item_code", "", "Y", "코드", "", "code(MEMBER_ITEM)", "변경한 항목. NAME 이름, MOBILE 휴대전화, EMAIL 이메일, BIRTH 생년월일, GENDER 성별, PASSWORD 비밀번호 중 하나"),
    ("이전값", "previous_value", "", "", "암호문", "", "", "변경 전 값. 암호화해 저장한다. 값이 없었거나 비밀번호이거나 탈퇴하면 비어 있다"),
    ("이후값", "changed_value", "", "", "암호문", "", "", "변경 후 값. 암호화해 저장한다. 값을 지웠거나 비밀번호이거나 탈퇴하면 비어 있다"),
    ("변경일시", "changed_at", "", "Y", "일시", "now()", "", "정보가 변경된 일시"),
], [("CHECK", "previous_value, changed_value", "PASSWORD이면 둘 다 NULL(비밀번호 값은 남기지 않음)"),
    ("규칙", "changed_item_code", CODE),
    ("규칙", "탈퇴", "탈퇴하면 이전값·이후값을 비우고 변경 사실만 남김(D75)"),
    ("삭제", "member_id", "회원 행을 삭제하지 않으므로 변경 사실은 유지(RESTRICT)")],
  [("idx_member_change_member", "member_id, changed_at", "회원의 변경 이력을 일시순으로 조회")])

table("login_history", "로그인이력", "로그인 이력", "파생(이력).\n로그인을 시도한 일시, 방법, 성공 여부, IP 주소와 기기 정보를 시도마다 1줄.\n남이 로그인했는지 확인할 때 쓰며 IP 주소는 개인정보로 다룬다.\n없는 아이디로 시도하면 회원번호가 비어 있다.\n생김: 로그인을 시도할 때마다.\n지움: 로그인일시부터 3개월이 지나면(D266)", [
    ("로그인이력번호", "login_history_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "로그인 이력을 식별하는 일련번호"),
    ("회원번호", "member_id", "FK", "", "번호", "", "member.member_id", "로그인을 시도한 회원의 번호. 없는 아이디로 시도하면 비어 있다"),
    ("로그인수단코드", "login_method_code", "", "Y", "코드", "", "code(LOGIN_METHOD)", "시도한 로그인 수단. ID, NAVER, KAKAO, GOOGLE 중 하나"),
    ("로그인일시", "login_at", "", "Y", "일시", "now()", "", "로그인을 시도한 일시"),
    ("성공여부", "is_success", "", "Y", "여부", "", "", "로그인에 성공하면 true, 실패하면 false"),
    ("IP주소", "ip_address", "", "Y", "IP주소", "", "", "접속한 IP 주소(IPv4·IPv6). 개인정보로 다룬다"),
    ("사용자환경", "user_agent", "", "", "내용", "", "", "접속한 브라우저·기기 정보. 제공되지 않으면 비어 있다"),
], [("CHECK", "is_success", "true이면 member_id NOT NULL"),
    ("규칙", "login_method_code", CODE),
    ("규칙", "보관 기간", "3개월 보관 후 삭제. 통신비밀보호법 시행령 제41조 ②항 2호는 전기통신사업자에게 로그기록·접속지 자료를 3개월 이상 보관하게 함. 우리가 그 대상인지는 법률 판단이 필요하나, 대상이어도 지키고 아니어도 필요한 만큼만 보관하는 기간(개인정보 보호법 제21조, D266)"),
    ("삭제", "login_history", "로그인일시부터 3개월이 지나면 매일 한 번 삭제. 탈퇴 회원도 같은 기준(애플리케이션, D266)")],
  [("idx_login_history_member", "member_id, login_at", "회원의 로그인 이력 조회"),
   ("idx_login_history_at", "login_at", "보관 기간이 지난 행 삭제")])

table("product_like", "좋아요", "좋아요", "파생(교차).\n회원이 어느 상품에 좋아요를 눌렀는지.\n회원 × 상품마다 1줄이며 줄이 있으면 누른 것이다.\n누른 일시는 등록일시를 쓰고, 상품의 좋아요 수는 줄을 세어 구한다.\n생김: 처음 누를 때.\n지움: 다시 누르거나 탈퇴할 때(D5, D75)", [
    ("회원번호", "member_id", "PK,FK", "Y", "번호", "", "member.member_id", "좋아요를 누른 회원의 번호"),
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "좋아요를 누른 상품의 번호. 누른 일시는 created_at을 사용한다"),
], [("규칙", "취소", "다시 누르면 행을 삭제한다(D5)"),
    ("규칙", "대상", "상품만 허용. 키르시는 상품분류에도 누를 수 있으나 D5에 따라 상품으로 한정"),
    ("삭제", "member_id", WD), ("삭제", "product_id", "상품 삭제 거부(RESTRICT)")],
  [("idx_product_like_product", "product_id", "상품의 좋아요 수 집계")])

table("wishlist", "위시리스트", "위시리스트", "파생(교차).\n회원이 나중에 보려고 담아 둔 상품.\n회원 × 상품마다 1줄이며 색상·사이즈와 수량은 담지 않는다.\n판매종료된 상품도 남기고 살 수 없음으로 표시한다.\n생김: 담을 때.\n지움: 빼거나 탈퇴할 때(D5, D75)", [
    ("회원번호", "member_id", "PK,FK", "Y", "번호", "", "member.member_id", "상품을 담은 회원의 번호"),
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "담은 상품의 번호. 색상·사이즈는 담지 않으며 담은 일시는 created_at을 사용한다(D5)"),
], [("규칙", "판매종료", "판매종료된 상품도 목록에 남기고 구매할 수 없음으로 표시(애플리케이션)"),
    ("삭제", "member_id", WD), ("삭제", "product_id", "상품 삭제 거부(RESTRICT)")],
  [("idx_wishlist_product", "product_id", "상품을 담은 회원 조회")])

table("restock_alert", "재입고알림", "재입고 알림", "파생(교차).\n품절된 단품이 다시 들어오면 알려 달라는 신청 1건에 1줄.\n회원만, 재고가 0인 단품만 신청할 수 있다.\n기다리는 신청은 회원 × 단품마다 1개이며, 알림을 받거나 취소한 뒤 다시 신청하면 새 줄이다.\n알린 일시와 취소한 일시를 담는다.\n생김: 품절 단품에 신청할 때.\n지움: 탈퇴할 때(D17, D75)", [
    ("재입고알림번호", "restock_alert_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "재입고 알림 신청을 식별하는 일련번호"),
    MID + ("알림을 신청한 회원의 번호. 회원만 신청할 수 있다(D17)",),
    ("단품번호", "product_variant_id", "FK", "Y", "번호", "", "product_variant.product_variant_id", "재입고를 기다리는 단품(색상×사이즈)의 번호"),
    ("신청일시", "requested_at", "", "Y", "일시", "now()", "", "재입고 알림을 신청한 일시"),
    ("알림일시", "notified_at", "", "", "일시", "", "", "재입고 알림을 보낸 일시. 아직 보내지 않았으면 비어 있다"),
    ("취소일시", "canceled_at", "", "", "일시", "", "", "회원이 신청을 취소한 일시. 취소하지 않았으면 비어 있다"),
], [("UK", "member_id, product_variant_id (대기 중)", "알림도 취소도 되지 않은 신청은 회원·단품마다 하나만 허용"),
    ("CHECK", "notified_at, canceled_at", "둘 다 값을 가질 수 없고, 값이 있으면 requested_at 이후"),
    ("규칙", "신청 조건", "팔 수 있는 개수(창고 − 잡아 둔 − 묶인)가 0 이하인 단품만 신청 가능(애플리케이션, D256)"),
    ("규칙", "재신청", "알림을 받거나 취소한 뒤 다시 품절되면 새 행으로 신청"),
    ("삭제", "member_id", WD), ("삭제", "product_variant_id", "단품 삭제 거부(RESTRICT)")],
  [("uk_restock_alert_waiting", "product_variant_id, (CASE WHEN notified_at IS NULL AND canceled_at IS NULL THEN member_id END)", "함수 인덱스(D80, D267): 조건이 맞지 않는 줄은 NULL이 되어 고유 검사에서 빠짐. 대기 중 신청 중복 방지"),
   ("idx_restock_alert_variant", "product_variant_id", "재입고 시 알림 대상 조회")])

table("point_history", "적립금변동이력", "적립금 변동 기록", "파생(이력).\n회원의 적립금이 늘거나 줄 때마다 1줄: 구매확정 적립, 주문에 사용, 사용 취소, 적립 취소(반품), 소멸, 관리자 조정.\n변동 뒤 잔액을 함께 남겨 이력만으로 그때의 잔액을 알 수 있다.\n고치거나 지우지 않는다.\n비회원은 적립금이 없어 줄이 없다(D105).\n생김: 적립금이 바뀔 때마다.\n회원 줄을 지우지 않으므로 탈퇴해도 남는다(D319~D323)", [
    ("적립금변동번호", "point_history_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "적립금 변동을 식별하는 일련번호"),
    MID + ("적립금이 바뀐 회원의 번호",),
    ("적립금변동유형코드", "point_change_type_code", "", "Y", "코드", "", "code(POINT_CHANGE_TYPE)", "바뀐 까닭의 종류. EARN 구매확정 적립, USE 주문에 사용, USE_CNCL 사용 취소(주문 취소·반품으로 돌려줌), EARN_CNCL 적립 취소(확정 뒤 반품), EXPIRE 소멸(탈퇴·3년), ADJ 관리자 조정 중 하나(D320, D323)"),
    ("적립금변동금액", "point_change_amount", "", "Y", "금액", "", "", "늘면 +, 줄면 −(원). 0은 남기지 않는다"),
    ("변동후적립금잔액", "point_balance_after_amount", "", "Y", "금액", "", "", "이 변동 뒤의 회원 적립금잔액(원)(D322)"),
    ("적립금변동일시", "point_changed_at", "", "Y", "일시", "now()", "", "적립금이 바뀐 일시. 3년 소멸은 이 회원의 마지막 EARN 줄의 이 일시로 센다(D320)"),
    ("주문번호", "order_id", "FK", "", "번호", "", "orders.order_id", "관련 주문. ADJ·EXPIRE 말고는 필수"),
    ("주문상품번호", "order_item_id", "FK", "", "번호", "", "order_item.order_item_id", "적립하거나 적립을 취소한 주문상품. EARN·EARN_CNCL에만 있고 그때는 필수"),
    ("적립금변동사유내용", "point_change_reason_content", "", "", "내용", "", "", "바뀐 까닭을 적은 글. ADJ는 필수. EARN_CNCL에서 잔액이 모자라 포기한 금액도 여기에 적는다(D323)"),
    ("작업자번호", "worker_id", "FK", "", "번호", "", "admin.admin_id", "ADJ를 한 관리자의 번호. 시스템·고객 행위면 비어 있다"),
], [("CHECK", "point_change_type_code", "283. EARN·USE·USE_CNCL·EARN_CNCL·EXPIRE·ADJ 중 하나"),
    ("CHECK", "point_change_amount", "284. 0이 아니고, EARN·USE_CNCL은 +, USE·EARN_CNCL·EXPIRE는 −, ADJ는 ±"),
    ("CHECK", "point_balance_after_amount", "285. 0 이상"),
    ("CHECK", "order_id", "286. ADJ·EXPIRE가 아니면 NOT NULL"),
    ("CHECK", "order_item_id", "287. EARN·EARN_CNCL이면 NOT NULL, 아니면 NULL"),
    ("UK", "order_item_id, point_change_type_code", "288. 같은 주문상품에 같은 유형은 한 번만(NULL은 중복 허용)"),
    ("CHECK", "point_change_reason_content, worker_id", "289. ADJ이면 둘 다 NOT NULL(사유는 빈 글 금지, D67)"),
    ("규칙", "수정", "290. 한번 남긴 줄은 고치거나 지우지 않음(애플리케이션)"),
    ("규칙", "잔액 맞춤", "291. 회원의 point_balance_amount는 늘 그 회원의 가장 최근 줄의 point_balance_after_amount와 같음. 둘을 한 트랜잭션에서 함께 바꿈(애플리케이션, D322)"),
    ("규칙", "탈퇴 소멸", "292. 탈퇴할 때 남은 잔액이 있으면 EXPIRE 한 줄로 남기고 0으로 만듦. 탈퇴 뒤 주문 취소·반품으로 + 변동(USE_CNCL 등)이 생기면 같은 트랜잭션에서 EXPIRE를 남겨 다시 0으로 만듦(애플리케이션, D320, D330)"),
    ("규칙", "3년 소멸", "293. 마지막 적립(EARN 또는 + 금액의 ADJ, 뒤에 후기 적립도) 뒤 적립금정책의 소멸개월수가 지나고 남은 잔액이 있으면 EXPIRE로 남김. 하루 한 번 확인. USE_CNCL은 새로 생긴 적립금이 아니라서 세지 않음(애플리케이션, D320, D331)"),
    ("규칙", "확정 뒤 반품", "294. EARN_CNCL은 그 주문상품의 EARN 금액만큼이되 잔액까지만. 모자란 금액은 포기하고 사유에 적음. 환불 금액은 깎지 않음(애플리케이션, D323)"),
    ("규칙", "point_change_type_code", "POINT_CHANGE_TYPE은 " + CODE),
    ("삭제", "member_id", "회원 행은 지우지 않으므로 함께 남음(RESTRICT)"),
    ("삭제", "order_id, order_item_id", "주문·주문상품 삭제 거부(RESTRICT)")],
  [("uk_point_history_earn", "order_item_id, point_change_type_code", "주문상품마다 적립·적립 취소 한 번(조건 288)"),
   ("idx_point_history_member", "member_id, point_changed_at", "회원의 적립금 내역, 가장 최근 줄, 마지막 적립일"),
   ("idx_point_history_order", "order_id", "주문의 적립금 변동 조회")])

table("point_policy", "적립금정책", "적립금 정책", "핵심(업무규칙).\n적립금에 적용하는 기준 값: 기본 적립률, 최소 사용 금액, 최대 사용 비율, 소멸 개월 수.\n바꿀 때 고치지 않고 적용 시작 일시를 정해 새 줄을 추가하므로 예전 값이 남고 예약도 된다.\n다른 테이블과 선으로 잇지 않고 일시로 찾는다(주문정책과 같은 방식, D321, D328)", [
    ("적립금정책번호", "point_policy_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "적립금 정책을 식별하는 일련번호"),
    ("정책시작일시", "policy_start_at", "UK", "Y", "일시", "", "", "이 기준을 적용하기 시작한 일시. 주문일시 이전의 가장 늦은 행이 그 주문의 정책이다"),
    ("기본적립률", "base_point_rate", "", "Y", "율소수", "", "", "모든 상품에 같은 기본 적립률(%, 예: 1.0). 등급 추가적립률과 따로 셈(D328)"),
    ("최소사용적립금액", "min_use_point_amount", "", "Y", "금액", "0", "", "한 번에 쓸 수 있는 가장 적은 적립금(원)(처음 값 0, D321)"),
    ("최대사용비율", "max_use_point_rate", "", "Y", "율", "100", "", "상품 금액 중 적립금으로 낼 수 있는 가장 큰 비율(%)(처음 값 100, D105, D321)"),
    ("적립금소멸개월수", "point_expire_month_count", "", "Y", "수량", "36", "", "마지막 적립 뒤 이 개월 수 동안 새 적립이 없으면 소멸(처음 값 36, D320)"),
], [("UK", "policy_start_at", "295. 중복 금지"),
    ("CHECK", "policy_start_at", "295. 등록일시보다 뒤"),
    ("CHECK", "비율·금액·개월", "296. base_point_rate·max_use_point_rate는 0~100, min_use_point_amount는 0 이상, point_expire_month_count는 1 이상"),
    ("규칙", "수정", "297. 적용을 시작한 행은 수정하지 않고 새 행을 추가. 쇼핑몰을 열기 전에 첫 정책을 등록(애플리케이션)"),
    ("규칙", "적립 예정 계산", "298. 주문상품의 상품적립예정금액 = 주문상품결제금액(이미 적립금사용금액을 뺀 금액, 조건 23) × 기본적립률, 회원적립예정금액 = 같은 기준 × 등급 추가적립률. 각각 원 미만 버림. 주문일시의 정책·등급을 씀(애플리케이션, D328, D329)"),
    ("규칙", "사용 한도", "299. 한 주문에 쓰는 적립금은 min_use_point_amount 이상(0원이면 쓰지 않음은 허용)이고 상품 금액 × max_use_point_rate 이하(애플리케이션, D105, D321)"),
    ("삭제", "point_policy", "적용한 정책은 삭제하지 않음")],
  [("uk_point_policy_start", "policy_start_at", "주문 시점의 정책 조회")])

if __name__ == "__main__":
    build(T, "고객_테이블")
