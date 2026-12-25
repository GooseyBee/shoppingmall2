"""관리자 화면과 컬럼 위치 PDF. 실행: python3 docs/generator/admin_screen_pdf.py 결과.pdf
관리자 화면 캡처는 없어(아더에러·앤더슨벨은 손님 화면만) 설계 규칙(D272~D281)만으로 새로 그린 와이어프레임.
화면 5개: 로그인(2단계 인증·비밀번호 변경), 관리자 목록·등록, 역할·권한, 권한변경이력, 접속기록 조회.
예시 값은 admin_example.py와 같은 지어낸 값."""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
import admin_tables as M
from screen_pdf import Doc, fr, sec

D = Doc("관리자 화면과 컬럼 위치", M.T, """
#admin|관리자 11번|2026-12-15 14:00>2026-12-17 09:02|3
admin_id|N|11|DB가 자동으로 붙임
admin_login_identifier|S|product11|등록 화면의 아이디 칸, 로그인 화면의 아이디 칸
admin_name|S|조신입|등록 화면의 이름 칸
admin_password_hash|C|ph11|임시 비밀번호·새 비밀번호를 해시. 원문은 저장 안 함
admin_password_changed_at|C|2026-12-17 09:00|발급하거나 새 비밀번호로 바꾼 일시
is_password_change_required|S|true|발급·초기화하면 true. 첫 로그인에 변경 화면이 나오고 바꾸면 false
admin_status_code|S|ACTIVE|목록의 상태, 중지 버튼
admin_suspended_at|C|NULL|중지 버튼을 누른 일시. 다시 사용하면 비움
login_failure_count|C|0|틀리면 1씩 늘어남, 성공하면 0
locked_until_at|S|NULL|5번 틀리면 로그인 화면에 풀리는 시각을 안내
two_factor_secret|C|enc:v1:otp11…|QR 코드로 등록한 비밀값을 암호화해 저장
two_factor_created_at|C|2026-12-17 09:01|등록 화면에서 인증번호를 처음 맞힌 일시
two_factor_last_used_step|C|59388434|맞힌 인증번호의 30초 단계. 같은 번호를 다시 넣으면 거절
last_login_at|S|2026-12-17 09:02|목록의 최근 로그인
personal_data_removed_at|N|NULL|중지 3년 뒤 이름을 지울 때(D279)
#admin_role|역할 2번|2019-12-01 09:00|NULL
admin_role_id|N|2|DB가 자동으로 붙임
admin_role_code|S|PRODUCT|역할 목록의 코드
admin_role_name|S|상품|역할 목록의 이름
admin_role_description|S|상품·전시·재고|역할 목록의 설명
is_used|S|true|사용 체크. 사용 중인 관리자가 있으면 끌 수 없음
#admin_permission|권한 1번|2019-12-01 09:00|NULL
admin_permission_id|N|1|DB가 자동으로 붙임
admin_permission_name|S|상품 보기|체크 칸에 마우스를 올리면 보이는 이름
admin_menu_code|S|PRODUCT|권한 표의 줄(메뉴)
admin_task_code|S|VIEW|권한 표의 칸(작업)
#admin_role_permission|역할 2 × 권한 1|2019-12-01 09:00|NULL
admin_role_id|C|2|왼쪽에서 고른 역할
admin_permission_id|S|1|체크한 칸의 권한. 체크를 풀면 줄을 지움
#admin_permission_change_history|이력 3번|2024-03-04 10:00|1
admin_permission_change_history_id|N|3|DB가 자동으로 붙임
permission_change_type_code|S|ROLE_ADD|유형 칸
target_admin_id|S|6|대상 관리자 칸
target_admin_role_id|S|2|대상 역할 칸. 발급할 때 준 역할, 더하거나 뺀 역할, 권한을 바꾼 역할
admin_permission_id|S|NULL|더하거나 뺀 권한 칸
permission_change_reason|S|출고에서 상품 등록으로 업무 변경|사유 칸. 바꿀 때 입력
permission_changed_at|S|2024-03-04 10:00|일시 칸
worker_id|S|1|바꾼 사람 칸
#admin_role_assignment|관리자 11 × 역할 2|2026-12-15 14:00|3
admin_id|C|11|발급한 계정, 또는 목록에서 고른 관리자
admin_role_id|S|2|역할 체크 칸. 체크를 풀면 줄을 지움(마지막 하나는 못 품)
#admin_access_log|기록 8번|2026-12-16 09:31|NULL
admin_access_log_id|N|8|DB가 자동으로 붙임
admin_id|S|3|관리자 칸. 없는 아이디로 실패하면 비어 있음
entered_login_identifier|S|manager03|입력한 아이디 칸
accessed_at|S|2026-12-16 09:31|일시 칸, 기간 조건
access_ip_address|S|203.0.113.13|IP 칸
admin_task_code|S|VIEW|작업 칸, 작업 조건
admin_menu_code|S|ORDER|메뉴 칸
data_subject_type_code|S|ARCHIVE|정보주체 칸, '누구의 정보' 조건
data_subject_id|S|8|정보주체 번호
lookup_condition_content|S|NULL|목록·내려받기일 때 조회 조건
target_quantity|S|NULL|목록·내려받기일 때 다룬 수
is_access_denied|S|false|거부 칸, '거부만' 조건
view_reason|S|분쟁 문의로 분리보관한 주문 기록 확인|분리보관을 열 때 묻는 사유(필수)
""")
h, i = D.hot, D.inp
CSS_NAV = ("주문", "결제", "배송", "반품", "상품", "전시", "재고", "회원", "상담", "관리자")


def adm(title, url, body, on="관리자"):
    """관리자 화면 틀(주소창·ADMIN 로고·메뉴, on 메뉴는 굵게) 안에 본문(body)을 넣은 와이어프레임 HTML을 돌려준다."""
    nav = " &nbsp; ".join(f"<b>{x}</b>" if x == on else x for x in CSS_NAV)
    return f'''<div class="wf"><div class="bar"><span class="dot"></span><span class="dot"></span><span class="dot"></span><span class="url">https://admin.shop.example.com/{url}</span></div>
<div class="top"><span class="logo">ADMIN</span><span class="nav">{nav}</span><span class="ut">서운영(전체 관리) &nbsp; 로그아웃</span></div>
<div class="pt"><span class="h">{title}</span></div>{body}</div>'''


# 표 머리 칸(<th>) HTML을 만든다. 컬럼(r)을 주면 핀을 붙인다.
def th(p, label, *r): return "<th>" + (h(p, label, *r) if r else label) + "</th>"


def account(p):
    """관리자 로그인(2단계 인증·비밀번호 변경)과 관리자 목록·등록 화면 와이어프레임 HTML을 만든다(admin 컬럼 핀)."""
    A = "admin."
    lg = f'<div class="box"><div class="sh">관리자 로그인</div>{fr("아이디", i(p, "product11", A + "admin_login_identifier", w=50))}{fr("비밀번호", i(p, "", A + "admin_password_hash", w=50, ph="••••••••••"))}'
    lg += f'<div class="row2" style="display:block"><span class="go blk2">로그인</span></div><div class="hint">' + h(p, "5번 틀리면 30분 잠김 · 12:30에 풀림", A + "login_failure_count", A + "locked_until_at") + '</div>'
    lg += f'<div class="sh" style="margin-top:4mm">2단계 인증</div><div class="hint">처음이면 QR 코드를 인증 앱으로 찍고 6자리를 넣음(늘 씀, D278)</div>'
    lg += fr("인증번호", i(p, "", A + "two_factor_secret", A + "two_factor_created_at", A + "two_factor_last_used_step", w=34, ph="6자리"))
    lg += f'<div class="sh" style="margin-top:4mm">' + h(p, "비밀번호 바꾸기 (첫 로그인)", A + "is_password_change_required") + '</div>'
    lg += fr("새 비밀번호", i(p, "", A + "admin_password_changed_at", w=50, ph="10~16자, 2종류 이상")) + '</div>'
    rows = "".join(f"<tr><td>{a}</td><td>{b}</td><td>{c}</td><td>{d}</td><td>{e}</td><td><span class='sb'>{f}</span></td></tr>" for a, b, c, d, e, f in (
        ("owner", "한대표", "전체 관리", "사용", "2026-12-16 09:00", "초기화 · 인증 초기화"), ("manager03", "서운영", "전체 관리", "사용", "2026-12-16 09:30", "초기화"),
        ("cs05", "배상담", "상담, 출고", "사용", "2026-12-16 10:10", "역할 · 중지"), ("cs09", "황퇴사", "상담", "중지", "2025-12-30 18:00", "다시 사용")))
    first = (f"<tr><td>{h(p, 'product11', A + 'admin_login_identifier')}</td><td>조신입</td><td>상품</td><td>{h(p, '사용', A + 'admin_status_code', A + 'admin_suspended_at')}</td>"
             f"<td>{h(p, '2026-12-17 09:02', A + 'last_login_at')}</td><td><span class='sb'>중지</span></td></tr>")
    lst = f'<table><tr><th>아이디</th><th>이름</th><th>역할</th><th>상태</th><th>최근 로그인</th><th></th></tr>{first}{rows}</table>'
    reg = fr("아이디", i(p, "product11", w=46)) + fr("이름", i(p, "조신입", A + "admin_name", w=46)) + fr("역할", h(p, '☐ 전체 관리 &nbsp; ☑ 상품 &nbsp; ☐ 상담 &nbsp; ☐ 출고', "admin_role_assignment.admin_role_id", "admin_role_assignment.admin_id"))
    reg += fr("임시 비밀번호", i(p, "", w=46, ph="자동 생성")) + '<div class="go blk2">계정 발급</div><div class="note">역할은 여러 개 고를 수 있고 1개 이상(조건 281). 발급·역할 더함·역할 뺌·중지·다시 사용은 권한변경이력에 1줄(조건 257). 전체 관리 역할만 보임.</div>'
    right = adm("관리자 계정", "admin/accounts", f'<div class="pad">{sec("관리자 목록", lst, "11명")}{sec("계정 발급", reg)}</div>')
    return f'<div class="two eq"><div>{adm("로그인", "login", f"<div class=pad>{lg}</div>", on="")}</div><div>{right}</div></div>'


def roles(p):
    """역할·권한 화면 와이어프레임 HTML을 만든다(역할 목록, 메뉴 × 작업 권한 표)."""
    R, P, RP = "admin_role.", "admin_permission.", "admin_role_permission."
    rl = "<table><tr>" + th(p, "코드", R + "admin_role_code") + th(p, "이름", R + "admin_role_name") + th(p, "설명", R + "admin_role_description") + th(p, "사용", R + "is_used") + "</tr>"
    rl += "".join(f"<tr><td>{a}</td><td>{b}</td><td>{c}</td><td>✓</td></tr>" for a, b, c in (("FULL", "전체 관리", "모든 메뉴"), ("PRODUCT", "상품", "상품·전시·재고"), ("CS", "상담", "회원·주문 상담"), ("SHIPPING", "출고", "송장·출고·검수"))) + "</table>"
    head = "<tr><th>" + h(p, "메뉴 \\ 작업", P + "admin_menu_code", P + "admin_task_code") + "</th>" + "".join(f"<th>{x}</th>" for x in ("보기", "등록수정", "삭제", "내려받기")) + "</tr>"
    give = {"상품": "VVV-", "전시": "VVV-", "재고": "VV--", "주문": "----", "회원": "----", "관리자": "----"}
    body = ""
    for n, (m, g) in enumerate(give.items()):
        cells = "".join(f"<td>{'☑' if c == 'V' else '☐'}</td>" for c in g)
        if n == 0: cells = "<td>" + h(p, "☑", RP + "admin_permission_id", RP + "admin_role_id", P + "admin_permission_name") + "</td>" + cells[cells.index("</td>") + 5:]
        body += f"<tr><td>{m}</td>{cells}</tr>"
    tbl = f"<table>{head}{body}</table>"
    return adm("역할과 권한", "admin/roles", f'<div class="pad"><div class="two eq"><div>{sec("역할", rl, "4개")}</div><div>{sec("상품 역할의 권한", tbl, "메뉴 × 작업")}<div class="go blk2">저장</div><div class="note">체크를 바꾸면 그 역할의 관리자 모두에게 바로 적용되고, 더하거나 뺀 권한마다 이력 1줄(PERMISSION_ADD·PERMISSION_REMOVE). FULL은 모두 체크된 채 바꿀 수 없음(조건 255).</div></div></div></div>')


def history(p):
    """권한변경이력 조회 화면 와이어프레임 HTML을 만든다(조회 조건과 이력 표)."""
    H = "admin_permission_change_history."
    head = "<tr>" + th(p, "일시", H + "permission_changed_at") + th(p, "유형", H + "permission_change_type_code") + th(p, "대상 관리자", H + "target_admin_id") + th(p, "대상 역할", H + "target_admin_role_id")
    head += th(p, "권한", H + "admin_permission_id") + th(p, "사유", H + "permission_change_reason") + th(p, "바꾼 사람", H + "worker_id") + "</tr>"
    rows = (("2026-12-15 14:00", "계정 발급", "product11", "상품", "", "", "manager03"), ("2026-12-01 09:00", "역할 더함", "cs05", "출고", "", "연말에 출고 일도 함께 맡음", "owner"), ("2026-09-01 10:00", "권한 뺌", "", "상담", "회원 삭제", "회원 삭제는 전체 관리만", "owner"),
            ("2026-06-01 09:00", "다시 사용", "shipping07", "", "", "복직", "owner"), ("2025-12-31 18:00", "중지", "cs09", "", "", "퇴사", "owner"),
            ("2024-03-04 10:00", "역할 뺌", "product06", "출고", "", "출고에서 상품 등록으로 업무 변경", "owner"), ("2024-03-04 10:00", "역할 더함", "product06", "상품", "", "출고에서 상품 등록으로 업무 변경", "owner"))
    body = "".join("<tr>" + "".join(f"<td>{x}</td>" for x in r) + "</tr>" for r in rows)
    cond = fr("기간", i(p, "2023-12-17 ~ 2026-12-17", w=60)) + fr("대상 관리자", i(p, "", w=40, ph="아이디"))
    return adm("권한변경이력", "admin/permission-history", f'<div class="pad">{sec("조회 조건", cond)}{sec("권한변경이력", f"<table>{head}{body}</table>", "3년 보관")}<div class="note">고치거나 지우는 버튼이 없음(더하기만, 조건 259). 3년이 지난 줄은 삭제 작업이 지움(고시 제5조 3항).</div></div>')


def access(p):
    """접속기록 조회 화면 와이어프레임 HTML을 만든다(조회 조건과 접속기록 표)."""
    L = "admin_access_log."
    cond = fr("기간", i(p, "2026-12-16 ~ 2026-12-16", L + "accessed_at", w=60)) + fr("작업", h(p, '<span class="sel" style="width:40mm">전체 ▾</span>', L + "admin_task_code"))
    cond += fr("누구의 정보", h(p, '<span class="sel" style="width:30mm">분리보관 ▾</span>', L + "data_subject_type_code") + i(p, "8", L + "data_subject_id", w=20)) + fr("거부만", "☐")
    head = "<tr>" + th(p, "일시", L + "accessed_at") + th(p, "관리자", L + "admin_id") + th(p, "입력 아이디", L + "entered_login_identifier") + th(p, "IP", L + "access_ip_address")
    head += th(p, "작업", L + "admin_task_code") + th(p, "메뉴", L + "admin_menu_code") + th(p, "정보주체", L + "data_subject_type_code", L + "data_subject_id") + th(p, "조회 조건 · 수", L + "lookup_condition_content", L + "target_quantity") + th(p, "거부", L + "is_access_denied") + th(p, "열람사유", L + "view_reason") + "</tr>"
    rows = (("09:00", "owner", "owner", "203.0.113.10", "로그인", "", "", "", "", ""), ("09:20", "owner", "owner", "203.0.113.10", "내려받기", "주문", "", "주문일 12-01~12-15 · 42", "", ""),
            ("09:31", "manager03", "manager03", "203.0.113.13", "보기", "주문", "분리보관 8", "", "", "분쟁 문의로 분리보관한 주문 기록 확인"),
            ("10:00", "", "shiping07", "203.0.113.17", "로그인 실패", "", "", "", "", ""), ("10:10", "cs05", "cs05", "203.0.113.15", "삭제", "회원", "회원 4", "", "거부", ""))
    body = "".join("<tr>" + "".join(f"<td>{x}</td>" for x in r) + "</tr>" for r in rows)
    pop = f'<div class="box"><div class="sh">분리보관 열기</div>{fr("열람사유", i(p, "분쟁 문의로 분리보관한 주문 기록 확인", L + "view_reason", w=90))}<div class="go blk2">확인</div></div>'
    return adm("접속기록", "admin/access-log", f'<div class="pad">{sec("조회 조건", cond)}{sec("접속기록", f"<table>{head}{body}</table>", "2년 보관")}{pop}<div class="note">아래 상자는 분리보관 주문을 열 때 먼저 묻는 창(조건 262). 접속기록은 고칠 수 없음(앱 DB 계정은 INSERT·SELECT만, 조건 263). 사람별 점검은 관리자, \'누가 이 사람 정보를 봤나\'는 정보주체 조건으로 찾음.</div></div>')


if __name__ == "__main__":
    D.save(sys.argv[1], [(["admin", "admin_role_assignment"], account), (["admin_role", "admin_permission", "admin_role_permission"], roles),
                         (["admin_permission_change_history"], history), (["admin_access_log"], access)],
           "", " &nbsp;·&nbsp; 관리자 화면 캡처가 없어 설계 규칙으로만 그림 · 예시는 암호화하기 전 값")
