"""고객 화면과 컬럼 위치 PDF. 실행: python3 docs/generator/customer_screen_pdf.py 결과.pdf
화면은 캡처의 칸만 참고해 새로 그린 와이어프레임. 예시 값은 이 그림에서만 쓰는 지어낸 값(회원 1번은 주문 예시의 김하늘)."""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
import customer_tables as M
from screen_pdf import Doc, PIC, fr, sec, shop
D = Doc("고객 화면과 컬럼 위치", M.T, """
#member|회원 1번|2026-01-05 10:00>2026-11-25 09:20|NULL
member_id|N|1|DB가 자동으로 붙임
member_name|S|김하늘|이름 칸. 암호화해 저장
mobile_phone_number|S|01000000001|휴대전화 칸을 이어 붙임. 암호화해 저장
mobile_phone_hash|C|mh01|휴대전화를 해시. 중복 가입 검사
mobile_phone_verified_at|C|2026-01-05 09:58|인증번호를 확인한 일시
email|S|user01@example.com|이메일 칸. 암호화해 저장
email_hash|C|eh01|이메일을 해시. 아이디 찾기
birth_date|S|2001-04-09|생년월일 칸
gender_code|S|F|성별(선택)
member_status_code|N|ACTIVE|가입하면 정상
member_grade_id|N|1|가입하면 기본 등급
joined_at|C|2026-01-05 10:00|가입하기를 누른 일시
last_login_at|N|2026-11-25 09:20|마지막 로그인 성공 일시
withdrawn_at|N|NULL|탈퇴할 때
withdrawn_phone_hash|N|NULL|탈퇴할 때. 30일 뒤 비움
personal_data_removed_at|N|NULL|탈퇴 뒤 개인정보를 비울 때. 진행 중 주문이 있으면 끝난 뒤(D231)
#member_password|회원 1번|2026-01-05 10:00|NULL
member_id|N|1|member에서
password_hash|C|ph01|비밀번호 칸을 해시. 원문은 저장 안 함
password_changed_at|N|2026-01-05 10:00|비밀번호를 정한 일시
login_failure_count|N|0|로그인에 실패할 때마다 1 늘어남
locked_until_at|N|NULL|로그인이 잠겼을 때만
#member_login|회원 1번|2026-01-05 10:00|NULL
member_login_id|N|1|DB가 자동으로 붙임
member_id|N|1|member에서
login_method_code|C|ID|아이디면 ID, 소셜이면 그 이름
login_identifier|S|haneul01|아이디 칸. 소셜은 제공자의 고유 번호
linked_at|N|2026-01-05 10:00|가입하거나 연결한 일시
#member_verification|아이디 찾기|2026-11-25 09:15>2026-11-25 09:16|NULL
member_verification_id|N|1|DB가 자동으로 붙임
member_id|N|1|찾은 회원. 가입 전이면 비어 있음
verification_purpose_code|C|FIND_ID|어느 화면에서 인증했나
verification_channel_code|S|SMS|이메일·휴대전화 고르기
verification_target|S|01000000001|휴대전화 칸. 암호화해 저장
verification_hash|C|vh01|인증번호를 해시
attempt_count|N|0|틀리게 넣을 때마다 1 늘어남
expires_at|N|2026-11-25 09:18|보낸 때 + 유효 시간
verified_at|C|2026-11-25 09:16|확인에 성공한 일시
#login_history|회원 1번|2026-11-25 09:20|NULL
login_history_id|N|1|DB가 자동으로 붙임
member_id|N|1|없는 아이디면 비어 있음
login_method_code|C|ID|누른 로그인 방법
login_at|C|2026-11-25 09:20|로그인을 누른 일시
is_success|N|true|성공했는지
ip_address|N|192.0.2.1|접속한 주소를 자동 저장
user_agent|N|Chrome / Windows|접속한 브라우저를 자동 저장
#terms|약관 1번|2025-12-20 10:00|3
terms_id|N|1|DB가 자동으로 붙임
terms_type_code|C|USE|약관 줄마다 하나
terms_version|N|1|같은 유형 안에서 1부터 늘어남
terms_title|S|이용약관|약관 줄의 제목
terms_content|S|제1조(목적) …|보기를 누르면 나오는 글
is_required|S|true|[필수]·[선택]
effective_at|N|2026-01-01 00:00|관리자가 정한 시행 일시
#member_terms_agreement|문자 수신|2026-01-05 10:00>2026-01-05 10:01|NULL
member_terms_agreement_id|N|4|DB가 자동으로 붙임
member_id|N|1|member에서
terms_id|C|4|체크한 약관의 그때 버전
is_agreed|S|true|체크 칸
agreement_changed_at|N|2026-01-05 10:00|동의한 일시
result_notified_at|N|2026-01-05 10:01|수신 동의 결과를 알린 일시
reconfirmed_at|N|NULL|2년마다 다시 확인할 때
#member_change_history|이메일 변경|2026-11-20 15:00|NULL
member_change_history_id|N|1|DB가 자동으로 붙임
member_id|N|1|로그인한 회원
changed_item_code|C|EMAIL|바꾼 칸
previous_value|C|old01@example.com|바꾸기 전 값. 암호화해 저장
changed_value|S|user01@example.com|새로 넣은 값. 암호화해 저장
changed_at|C|2026-11-20 15:00|수정하기를 누른 일시
#member_grade|등급 1번|2025-12-20 10:00|3
member_grade_id|N|1|DB가 자동으로 붙임
member_grade_name|S|일반|등급 안내
minimum_purchase_amount|N|0|관리자가 정한 등급 기준
calculation_month_count|N|6|관리자가 정한 합산 기간
extra_point_rate|S|1.0|등급 안내의 추가 적립
sort_sequence|N|1|등급의 높낮이
is_used|N|true|쓰지 않으면 false
#member_address|배송지 1번|2026-01-05 10:00|NULL
member_address_id|N|1|DB가 자동으로 붙임
member_id|N|1|로그인한 회원
address_name|S|집|배송지명
recipient_name|S|김하늘|받는 분. 암호화해 저장
recipient_mobile_phone_number|S|01000000001|휴대전화. 암호화해 저장
recipient_phone_number|S|NULL|일반전화(선택). 암호화해 저장
postal_code|S|06236|우편번호
base_address|S|서울 강남구 예시로 1|기본주소. 암호화해 저장
detail_address|S|101호|나머지주소(선택). 암호화해 저장
is_default|S|true|기본 배송지 체크
is_fixed|S|false|주소록 고정 체크
#product_like|회원 1번|2026-11-24 20:00|NULL
member_id|N|1|로그인한 회원
product_id|C|1|좋아요를 누른 상품
#wishlist|회원 1번|2026-11-24 20:01|NULL
member_id|N|1|로그인한 회원
product_id|C|1|위시리스트를 누른 상품
#restock_alert|회원 1번|2026-11-24 20:02|NULL
restock_alert_id|N|1|DB가 자동으로 붙임
member_id|N|1|로그인한 회원
product_variant_id|C|10|고른 품절 색상·사이즈의 단품
requested_at|C|2026-11-24 20:02|알림 신청을 누른 일시
notified_at|N|NULL|입고 알림을 보낸 일시
canceled_at|N|NULL|신청을 취소한 일시
#member_grade_history|회원 1번|2026-01-05 10:00|NULL
member_id|N|1|등급이 적용된 회원
grade_start_at|N|2026-01-05 10:00|이 등급이 시작된 일시
grade_end_at|N|NULL|지금 등급이면 비어 있음
member_grade_id|N|1|적용된 등급
grade_change_reason_code|N|JOIN|가입·정기 산정·관리자 조정
#member_status_history|회원 1번|2026-01-05 10:00|NULL
member_id|N|1|상태가 바뀐 회원
status_changed_at|N|2026-01-05 10:00|바뀐 일시
previous_status_code|N|NULL|처음 가입이면 비어 있음
changed_status_code|N|ACTIVE|바뀐 뒤 상태
status_change_reason|N|NULL|정지할 때는 꼭 남김
""")
h, i = D.hot, D.inp
# 휴대전화 입력칸(010-0000-0000) 모양 HTML을 만들고 컬럼 핀(r)을 붙인다.
def tel(p, *r): return h(p, '<span class="sel" style="width:15mm">010</span>-<span class="el inp" style="width:15mm">0000</span>-<span class="el inp" style="width:15mm">0001</span>', *r, cls="grp")
Q = " <q>*</q>"
def terms_box(p):
    """회원가입의 약관 동의 상자 HTML을 만든다(필수 3개·선택 2개, 약관·약관동의 컬럼 핀)."""
    r = ""
    for n, (req, t) in enumerate((("필수", "이용약관"), ("필수", "개인정보 수집·이용"), ("필수", "만 14세 이상 확인"), ("선택", "문자 수신"), ("선택", "이메일 수신"))):
        a = ["terms.is_required"], ["terms.terms_title", "terms.terms_type_code"], ["terms.terms_content"]
        f, s = n == 0, n == 3
        box = '<span class="cb on"></span>' if n < 4 else '<span class="cb"></span>'
        r += f'<div class="ck">{h(p, box, *(["member_terms_agreement.is_agreed", "member_terms_agreement.terms_id"] if s else []))}{h(p, f"[{req}]", *(a[0] if f else []))}&nbsp;{h(p, t, *(a[1] if f else []))}<span class="more">{h(p, "보기", *(a[2] if f else []))}</span></div>'
    return f'<div class="box"><div class="sh">약관 동의</div><div class="ck all"><span class="cb"></span><b>모두 동의</b></div>{r}</div>'
def join(p):
    """회원가입 화면 와이어프레임 HTML을 만든다(기본 정보·추가 정보·약관 동의, 회원 컬럼 핀)."""
    l = fr("아이디" + Q, i(p, "haneul01", "member_login.login_identifier", w=56)) + fr("비밀번호" + Q, i(p, "", "member_password.password_hash", w=56, ph="••••••••••"))
    l += fr("비밀번호 확인" + Q, i(p, "", w=56, ph="한 번 더 입력")) + fr("이름" + Q, i(p, "김하늘", "member.member_name", w=56))
    l += fr("주소", i(p, "06236", w=24) + '<span class="sb">우편번호 찾기</span>') + fr("", i(p, "서울 강남구 예시로 1", w=80)) + fr("", i(p, "101호", w=80))
    l += fr("휴대전화" + Q, tel(p, "member.mobile_phone_number", "member.mobile_phone_hash") + '<span class="sb">인증번호 받기</span>')
    l += fr("인증번호" + Q, i(p, "", "member.mobile_phone_verified_at", w=34, ph="6자리 입력") + '<span class="sb">확인</span>')
    l += fr("이메일" + Q, i(p, "user01@example.com", "member.email", "member.email_hash", w=62))
    e = fr("성별", h(p, '<span class="rad" style="margin:0"><span class="ro"></span>남자 &nbsp;&nbsp;<span class="ro on"></span>여자</span>', "member.gender_code"))
    e += fr("생년월일" + Q, h(p, '<span class="el inp" style="width:17mm">2001</span>년<span class="el inp" style="width:12mm">4</span>월<span class="el inp" style="width:12mm">9</span>일', "member.birth_date", cls="grp"))
    return shop("회원가입", "member/join", f'<div class="two"><div>{sec("기본 정보", l)}{sec("추가 정보", e)}</div><div>{terms_box(p)}<div class="row2" style="display:block">{h(p, "가입하기", "member.joined_at", cls="go blk2")}</div><div class="note">주소를 넣으면 member_address에 기본 배송지로 저장(5쪽). 아이디는 member_login(2쪽), 동의는 member_terms_agreement(3쪽).</div></div></div>', "로그인")
def login(p):
    """로그인·아이디 찾기 화면 와이어프레임 HTML을 만든다(회원로그인·로그인이력·본인인증 컬럼 핀)."""
    a = f'<div class="box"><div class="sh">{h(p, "아이디 로그인", "member_login.login_method_code", "login_history.login_method_code")}</div>{fr("아이디", i(p, "haneul01", "member_login.login_identifier", w=50))}{fr("비밀번호", i(p, "", w=50, ph="••••••••••"))}<div class="row2">{h(p, "로그인", "login_history.login_at", cls="go blk2")}</div><div class="hint" style="text-align:center;margin:2mm 0">회원가입 &nbsp;|&nbsp; 아이디 찾기 &nbsp;|&nbsp; 비밀번호 찾기</div>'
    a += "".join(f'<div class="row2">{h(p, x + " 로그인", cls="go w blk2")}</div>' for x in ("네이버", "카카오", "구글")) + '<div class="go w blk2" style="margin:3mm 0 0">비회원 주문조회</div></div>'
    b = f'<div class="box"><div class="sh">{h(p, "아이디 찾기", "member_verification.verification_purpose_code")}</div>'
    b += fr("찾는 방법", h(p, '<span class="rad" style="margin:0"><span class="ro"></span>이메일 &nbsp;&nbsp;<span class="ro on"></span>휴대전화</span>', "member_verification.verification_channel_code")) + fr("이름", i(p, "김하늘", w=40))
    b += fr("휴대전화", tel(p, "member_verification.verification_target")) + fr("", '<span class="sb">인증번호 받기</span>') + fr("인증번호", i(p, "", "member_verification.verification_hash", w=34, ph="6자리 입력"))
    b += f'<div class="row2">{h(p, "확인", "member_verification.verified_at", cls="go blk2")}</div></div><div class="note">비밀번호 찾기·회원가입·연락처 변경도 같은 테이블에 인증 목적만 다르게 저장. 찾는 방법이 휴대전화면 SMS, 이메일이면 EMAIL.</div>'
    return shop("로그인 · 아이디 찾기", "member/login", f'<div class="two eq"><div>{a}</div><div>{b}</div></div>', "로그인")
MENU = lambda on: '<div class="mn">' + "<br>".join(f"<b>{x}</b>" if x == on else x for x in ("주문 조회", "적립금", "쿠폰", "관심 상품", "회원정보 수정", "배송지 관리", "로그아웃")) + "</div>"
def modify(p):
    """회원정보 수정 화면 와이어프레임 HTML을 만든다(회원등급·회원변경이력 컬럼 핀)."""
    g = f'<div class="box" style="font-size:10.6pt">김하늘 님은 [{h(p, "일반", "member_grade.member_grade_name")}] 회원입니다. 구매 금액의 {h(p, "1.0%", "member_grade.extra_point_rate")} 를 추가로 적립합니다.</div>'
    l = fr("아이디", '<span class="el inp" style="width:56mm;background:#f3f4f6">haneul01</span>') + fr("새 비밀번호", i(p, "", w=56, ph="바꿀 때만 입력")) + fr("비밀번호 확인", i(p, "", w=56, ph="한 번 더 입력")) + fr("이름" + Q, i(p, "김하늘", w=56))
    l += fr("휴대전화" + Q, tel(p) + '<span class="sb">인증번호 받기</span>') + fr("문자 수신", '<span class="rad" style="margin:0"><span class="ro on"></span>받음 &nbsp;&nbsp;<span class="ro"></span>받지 않음</span>')
    l += fr(h(p, "이메일", "member_change_history.changed_item_code"), h(p, "<s>old01@example.com</s>", "member_change_history.previous_value") + "→ " + i(p, "user01@example.com", "member_change_history.changed_value", w=52))
    l += fr("이메일 수신", '<span class="rad" style="margin:0"><span class="ro"></span>받음 &nbsp;&nbsp;<span class="ro on"></span>받지 않음</span>') + fr("성별", '<span class="rad" style="margin:0"><span class="ro"></span>남자 &nbsp;&nbsp;<span class="ro on"></span>여자</span>') + fr("생년월일", '<span class="el inp">2001-04-09</span>')
    return shop("회원정보 수정", "member/modify", f'<div class="side">{MENU("회원정보 수정")}<div>{g}{sec("기본 정보", l)}<div class="row2">{h(p, "수정하기", "member_change_history.changed_at", cls="go blk2")}</div><div class="hint">취소 &nbsp;|&nbsp; 회원탈퇴</div><div class="note" style="margin-top:3mm">바꾼 칸마다 한 줄. 줄을 그은 예전 값은 설명하려고 그린 것이며 실제 화면에는 새 값만 보임. 비밀번호는 바꾼 사실만 남기고 값은 비움.</div></div></div>')
def address(p):
    """배송지 관리 화면 와이어프레임 HTML을 만든다(배송지 목록·수정, 회원배송지 컬럼 핀)."""
    A = "member_address."
    t = f'<table><tr><th>배송지명</th><th>받는 분</th><th>휴대전화</th><th>주소</th><th></th></tr><tr><td>집 <span class="sb">기본</span></td><td>김하늘</td><td>010-0000-0001</td><td>(06236) 서울 강남구 예시로 1 101호</td><td><span class="sb">수정</span></td></tr><tr><td>회사</td><td>김하늘</td><td>010-0000-0001</td><td>(04524) 서울 중구 예시로 2 3층</td><td><span class="sb">수정</span></td></tr></table>'
    l = fr("배송지명" + Q, i(p, "집", A + "address_name", w=46)) + fr("받는 분" + Q, i(p, "김하늘", A + "recipient_name", w=46)) + fr("주소" + Q, i(p, "06236", A + "postal_code", w=26) + '<span class="sb">우편번호 찾기</span>')
    l += fr("", i(p, "서울 강남구 예시로 1", A + "base_address", w=84)) + fr("", i(p, "101호", A + "detail_address", w=84)) + fr("일반전화", h(p, '<span class="sel" style="width:15mm">선택</span>-<span class="el inp" style="width:15mm">&nbsp;</span>-<span class="el inp" style="width:15mm">&nbsp;</span>', A + "recipient_phone_number", cls="grp")) + fr("휴대전화" + Q, tel(p, A + "recipient_mobile_phone_number"))
    l += fr("", h(p, '<span class="cb on" style="vertical-align:-.5mm"></span>기본 배송지로 저장', A + "is_default")) + fr("", h(p, '<span class="cb" style="vertical-align:-.5mm"></span>주소록 고정', A + "is_fixed") + '<span class="hint">최근 배송 주소로 바뀌지 않게 함</span>')
    return shop("배송지 관리", "myshop/addr", f'<div class="side">{MENU("배송지 관리")}<div>{sec("배송지 목록", t, "10개까지")}{sec("배송지 수정", l)}<div class="go blk2">저장</div></div></div>')
def detail(p):
    """상품 상세 화면 가운데 고객 영역 기능(재입고 알림·좋아요·위시리스트) 와이어프레임 HTML을 만든다."""
    r = '<div class="crumb">홈 › 상의 › 후드</div><div class="ttl">레이어드 후드</div><div class="row2"><s>79,000원</s> <span class="big2">63,200원</span> 20%</div>'
    r += fr("색상", '<span class="opt on">네이비</span><span class="opt">그레이</span>') + fr("사이즈", '<span class="opt">S</span><span class="opt">M</span>' + h(p, '<span class="opt out" style="margin:0">L 품절</span>', "restock_alert.product_variant_id"))
    r += f'<div class="row2">{h(p, "재입고 알림 신청", "restock_alert.requested_at", cls="go w blk2")}</div><div class="row2"><span class="go w" style="flex:1">장바구니</span><span class="go" style="flex:1">바로구매</span></div>'
    r += f'<div class="row2" style="margin-top:5mm;gap:6mm;font-size:11pt">{h(p, "♡ 좋아요 3", "product_like.product_id")}{h(p, "☆ 위시리스트", "wishlist.product_id")}</div>'
    return shop("상품 상세", "product/1", f'<div class="two eq"><div class="gal">{PIC}<div class="ths">{PIC * 5}</div></div><div>{r}</div></div><div class="pad"><div class="note"><b>♡ 3 = 이 상품의 product_like 행 수</b>(저장하지 않고 셈). 세 기능 모두 회원만 사용(D5, D17). 한 번 더 누르면 좋아요·위시리스트 행을 지움. 재입고 알림은 우리 요구사항이며 캡처 화면에는 없음.</div></div>')
if __name__ == "__main__":
    D.save(sys.argv[1], [(["member", "member_password"], join), (["member_login", "member_verification", "login_history"], login), (["terms", "member_terms_agreement"], join), (["member_change_history", "member_grade"], modify), (["member_address"], address),
        (["product_like", "wishlist", "restock_alert"], detail), (["member_grade_history", "member_status_history"], None)],
        '화면에 나오지 않고 시스템이 자동으로 남기는 테이블. <b>관리자 화면은 캡처가 없어 그리지 않음</b>', ' &nbsp;·&nbsp; 예시는 암호화하기 전 값')
