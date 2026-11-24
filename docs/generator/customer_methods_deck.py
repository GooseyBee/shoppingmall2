"""고객 설계방법 정리 자료(17장)를 만들어 Keynote 파일(.key)로 저장한다.

실행: python customer_methods_deck.py <만들 pptx 경로> [만들 key 경로]   (python-pptx 필요)
key 경로를 주면 Keynote로 열어 발표자 노트를 넣고 저장한다. Keynote는 노트가 든 python-pptx 파일을 열지 못해서 노트를 따로 넣는다.
key 파일이 이미 있으면 멈춘다. Keynote에서는 이 문서 하나만 다루고 닫지 않는다.
한 번 만든 docs/설계방법/고객_설계방법.key 는 사용자가 직접 고치는 원본이므로 이 스크립트로 덮어쓰지 않는다.
다른 영역은 TOPICS 등 내용만 바꿔 같은 형식으로 만든다.
"""
import os
import subprocess
import sys
import time

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR, PP_ALIGN
from pptx.util import Inches, Pt

FONT = "Apple SD Gothic Neo"
INK, MUTED, LINE = RGBColor(0x1F, 0x29, 0x33), RGBColor(0x5F, 0x6B, 0x7A), RGBColor(0xC9, 0xD1, 0xDA)
ACCENT, ACCENT_BG = RGBColor(0x1F, 0x5F, 0x8B), RGBColor(0xE3, 0xEE, 0xF6)
NOTES = {}  # 슬라이드 번호 -> 발표자 노트
REC_BG, SOFT, WHITE = RGBColor(0xFF, 0xF4, 0xD6), RGBColor(0xF5, 0xF7, 0xF9), RGBColor(0xFF, 0xFF, 0xFF)

# 주제: name, q(질문=제목), methods[(방법, 모습, 장점, 단점)], rec(추천 방법 번호들, 1부터), rec_text,
#       ex(예시 제목, 머리글, 줄), chosen(이미 정한 것), basis(근거), notes(발표자 노트)
TOPICS = [
    dict(name="회원·비회원", q="회원과 비회원을 어떻게 나눌까?",
         methods=[("회원만 저장", "비회원 구매를 받지 않음", "구조가 가장 단순", "비회원 주문 불가"),
                  ("한 테이블 + 구분", "고객 테이블에 회원/비회원 구분 칸", "고객을 한 곳에서 조회", "비회원은 아이디·비밀번호가 빈칸"),
                  ("공통 + 회원·비회원", "고객 공통 테이블, 종류별 테이블", "빈칸이 적고 종류가 분명", "조회할 때 연결이 필요"),
                  ("비회원은 주문에만", "주문서에 이름·연락처를 저장", "회원 테이블이 깨끗함", "비회원의 여러 주문을 묶기 어려움")],
         rec=[4], rec_text="비회원은 주문에만 저장",
         ex=("비회원 주문을 주문에 저장한 모습", ["주문", "회원", "주문자"], [["1001", "1", "김하늘"], ["1002", "(없음)", "박바다"]]),
         chosen="비회원 주문 가능", basis="D2",
         notes="고르는 기준: 비회원을 '관리할 고객'으로 보는지, '주문 한 건의 정보'로 보는지.\n틀리기 쉬운 점: 비회원이 나중에 가입하면 예전 주문을 연결할지 정해야 한다.\n좋아요·위시리스트·재입고 알림은 회원만 쓴다(D5, D17)."),
    dict(name="고객 유형", q="개인 고객과 법인 고객을 어떻게 담을까?",
         methods=[("하나로 통합", "고객 테이블 + 유형 칸", "조회가 쉬움", "사업자번호 등 빈칸이 생김"),
                  ("유형별 분리", "개인 테이블, 법인 테이블", "빈칸 없음", "공통 칸 반복, 전체 조회가 번거로움"),
                  ("공통 + 유형별", "고객 공통 + 개인 상세 + 법인 상세", "중복과 빈칸이 모두 적음", "테이블이 늘고 연결이 필요")],
         rec=[1], rec_text="하나로 통합 (개인만 받으면 유형 칸도 불필요)",
         ex=("하나로 통합한 모습", ["고객", "이름", "유형"], [["1", "김하늘", "개인"], ["2", "하늘상사", "법인"]]),
         chosen="", basis="",
         notes="고르는 기준: 유형마다 다른 칸이 얼마나 많은지, 전체를 함께 조회하는 일이 많은지.\n교재의 '일반화·특수화', '슈퍼타입·서브타입'에 해당한다(50쪽, 67쪽)."),
    dict(name="식별자", q="회원 한 명을 무엇으로 구별할까?",
         methods=[("로그인 아이디", "아이디가 기본키", "따로 번호가 필요 없음", "아이디를 바꾸면 참조를 모두 수정"),
                  ("이메일·휴대전화", "연락처가 기본키", "손님이 기억하기 쉬움", "바뀌고, 번호는 재사용될 수 있음"),
                  ("자동 번호", "1, 2, 3… + 아이디는 중복 금지", "짧고 바뀌지 않음", "밖에 보이면 회원 수를 짐작 가능"),
                  ("UUID", "겹치지 않는 긴 문자열", "추측하기 어려움", "길어서 저장·조회가 무거움")],
         rec=[3], rec_text="자동 번호 + 아이디 중복 금지",
         ex=("자동 번호를 쓴 회원", ["번호", "아이디", "이름"], [["1", "haneul", "김하늘"], ["2", "bada", "박바다"]]),
         chosen="", basis="",
         notes="교재 54쪽: 식별자는 유일성·존재성·불변성·최소성을 만족해야 한다.\n본질 식별자 = 업무에 원래 있는 값, 인조 식별자 = 시스템이 만든 값.\n상품 영역은 DB 자동 번호로 정했다(D50). 고객은 아직 정하지 않았다."),
    dict(name="로그인 수단", q="아이디·소셜 로그인을 어떻게 담을까?",
         methods=[("회원 테이블의 칸", "아이디, 비밀번호 칸", "단순함", "소셜 로그인을 담을 곳이 없음"),
                  ("수단마다 칸", "카카오ID, 네이버ID 칸", "조회가 쉬움", "수단이 늘 때마다 칸 추가"),
                  ("로그인 수단 테이블", "회원 1 : 수단 여러 줄", "수단을 자유롭게 추가", "로그인할 때 연결이 필요"),
                  ("인증 서비스에 맡김", "외부 서비스의 회원 번호만 저장", "비밀번호를 직접 다루지 않음", "외부 서비스에 의존")],
         rec=[3], rec_text="로그인 수단 테이블",
         ex=("회원 한 명의 로그인 수단", ["회원", "수단", "로그인 값"], [["1", "아이디", "haneul"], ["1", "카카오", "kakao-901"]]),
         chosen="", basis="",
         notes="고르는 기준: 소셜 로그인을 쓰는지, 한 회원이 수단을 여러 개 쓰는지.\n아이디 로그인만 쓸 거라면 회원 테이블의 칸으로 충분하다.\n틀리기 쉬운 점: 마지막 로그인 수단을 끊으면 로그인할 방법이 없어진다."),
    dict(name="주소", q="주소와 배송지를 어디에 둘까?",
         methods=[("회원 테이블의 칸", "우편번호, 기본, 나머지 주소", "단순함", "주소를 하나만 저장"),
                  ("주소1·2·3 칸", "주소 칸을 여러 벌", "연결이 필요 없음", "개수가 고정되고 빈칸이 많음"),
                  ("배송지 테이블", "회원 1 : 배송지 여러 줄", "개수 제한 없음", "기본 배송지 관리가 필요"),
                  ("주문에 복사", "주문할 때 주소를 저장", "나중에 바꿔도 주문은 그대로", "같은 주소가 반복 저장됨")],
         rec=[3, 4], rec_text="배송지 테이블 + 주문에 복사",
         ex=("회원 한 명의 배송지", ["회원", "별칭", "기본"], [["1", "집", "예"], ["1", "회사", "아니오"]]),
         chosen="주소는 우편번호·기본·나머지로 나눠 저장", basis="Q5",
         notes="고르는 기준: 배송지를 여러 개 쓰는지.\n틀리기 쉬운 점: 주문이 배송지를 가리키기만 하면, 손님이 배송지를 고칠 때 예전 주문의 주소도 바뀐다."),
    dict(name="연락처", q="휴대전화와 이메일을 어디에 둘까?",
         methods=[("회원 칸(한 칸)", "01012345678", "검색·중복 검사가 쉬움", "화면에서 나눠 보여 줘야 함"),
                  ("회원 칸(나눈 칸)", "010 / 1234 / 5678", "입력 화면과 같음", "검색할 때 합쳐야 함"),
                  ("연락처 테이블", "회원 1 : 연락처 여러 줄", "집·회사 등 개수 제한 없음", "대표 연락처 관리가 필요")],
         rec=[1], rec_text="한 칸 (검색·본인 확인이 쉬움). Q5와 다르므로 다시 확인",
         ex=("한 칸으로 저장한 모습", ["회원", "휴대전화"], [["1", "01012345678"], ["2", "01087654321"]]),
         chosen="휴대전화는 나눠서 저장", basis="Q5",
         notes="Q5에서 '나눠서'라고 답했지만, 검색과 중복 검사를 생각하면 한 칸을 추천한다. 설계할 때 다시 정한다.\n휴대전화 번호는 주인이 바뀔 수 있다."),
    dict(name="회원 등급", q="회원 등급을 어떻게 관리할까?",
         methods=[("회원 테이블의 칸", "등급 이름을 직접 저장", "단순함", "등급 이름·혜택을 바꾸기 어려움"),
                  ("등급 테이블 참조", "등급 테이블 + 회원의 등급 번호", "이름·혜택을 한 곳에서 수정", "예전 등급을 알 수 없음"),
                  ("등급 이력", "회원, 등급, 시작~종료", "그때의 등급을 확인", "현재 등급을 찾는 조회가 필요"),
                  ("매번 계산", "최근 구매액으로 계산", "저장할 값이 없음", "느리고 수동 조정이 어려움")],
         rec=[2, 3], rec_text="등급 테이블 + 등급 이력",
         ex=("등급 이력", ["회원", "등급", "시작일"], [["1", "일반", "2026-01-01"], ["1", "VIP", "2026-07-01"]]),
         chosen="가입할 때 회원 등급을 저장", basis="Q5",
         notes="고르는 기준: 예전 등급을 확인할 일이 있는지, 관리자가 등급을 직접 바꾸는지.\n틀리기 쉬운 점: 주문 당시 등급 할인은 주문에 남겨야 한다."),
    dict(name="회원 상태", q="정상·휴면·정지·탈퇴를 어떻게 표시할까?",
         methods=[("상태 칸 하나", "정상 / 휴면 / 정지 / 탈퇴", "한 번에 한 상태만 가짐", "언제 바뀌었는지 모름"),
                  ("여부 칸 여러 개", "휴면 여부, 정지 여부…", "상태를 함께 표시", "서로 모순된 값이 생김"),
                  ("상태 이력", "바뀐 일시와 전후 상태", "변경 과정을 추적", "기록이 계속 쌓임"),
                  ("별도 테이블로 분리", "휴면·탈퇴 회원을 옮김", "개인정보를 따로 보호", "옮기고 되돌리는 처리가 필요")],
         rec=[1, 3], rec_text="상태 칸 + 상태 이력",
         ex=("상태 이력", ["회원", "이전", "이후"], [["1", "정상", "정지"], ["1", "정지", "정상"]]),
         chosen="가입할 때 회원 상태를 저장", basis="Q5",
         notes="고르는 기준: 상태가 동시에 둘일 수 있는지, 바뀐 이유를 확인할 일이 있는지.\n휴면 회원을 따로 보관하던 의무(유효기간제)는 2023년 9월 법 개정으로 없어졌다. 휴면을 둘지는 정책으로 정한다. 운영 전에 최신 법을 확인한다."),
    dict(name="탈퇴 처리", q="탈퇴한 회원의 데이터를 어떻게 할까?",
         methods=[("행 삭제", "회원 줄을 삭제", "개인정보가 남지 않음", "주문과 연결이 끊김"),
                  ("탈퇴 표시", "상태만 탈퇴로 변경", "되돌리기 쉬움", "개인정보가 계속 남음"),
                  ("익명화", "이름·연락처를 지우고 번호만 유지", "주문 통계가 유지됨", "본인을 다시 확인할 수 없음"),
                  ("법정 보존분 분리", "보존할 주문·결제 기록만 따로", "보존 의무를 지킴", "기간이 지난 뒤 파기 처리가 필요")],
         rec=[3, 4], rec_text="익명화 + 법정 보존분 분리",
         ex=("익명화한 회원", ["회원", "이름", "상태"], [["1", "(삭제됨)", "탈퇴"], ["2", "박바다", "정상"]]),
         chosen="", basis="",
         notes="전자상거래법상 계약·청약철회 기록과 대금결제·공급 기록은 5년, 소비자 불만·분쟁 처리 기록은 3년 보존한다. 운영 전에 최신 법을 확인한다.\n함께 정할 것: 재가입 제한 기간, 적립금·쿠폰 처리, 진행 중인 주문이 있을 때."),
    dict(name="변경 이력", q="회원 정보가 바뀐 기록을 남길까?",
         methods=[("안 남김", "새 값으로 덮어씀", "가장 단순", "예전 값을 알 수 없음"),
                  ("점 이력", "바뀐 일시 + 값", "바뀐 시점이 분명", "특정 날짜의 값을 찾기 번거로움"),
                  ("선분 이력", "시작~종료 + 값", "그날의 값을 바로 찾음", "기간이 겹치지 않게 관리"),
                  ("변경 로그", "항목, 이전 값, 이후 값", "모든 항목을 한 테이블에", "값의 형식을 검사하기 어려움")],
         rec=[4], rec_text="중요한 항목만 변경 로그",
         ex=("변경 로그", ["회원", "항목", "변경일"], [["1", "휴대전화", "2026-03-02"], ["1", "이메일", "2026-08-11"]]),
         chosen="", basis="",
         notes="교재 47쪽: 전체/일부, 점/선분, 최종 데이터 포함/미포함 중에서 고른다.\n틀리기 쉬운 점: 로그에 이전 전화번호를 그대로 남기면 그것도 보호할 개인정보가 된다. 비밀번호는 값을 남기지 않는다."),
    dict(name="약관 동의", q="약관 동의를 어떻게 남길까?",
         methods=[("회원 테이블의 칸", "동의 여부 칸 4개", "단순함", "약관이 늘면 칸 추가, 일시를 따로 둬야 함"),
                  ("동의 테이블", "회원, 약관 종류, 동의 일시", "약관을 자유롭게 추가", "어떤 내용에 동의했는지 모름"),
                  ("약관 버전 + 동의 이력", "약관 버전을 저장하고 동의·철회를 기록", "동의한 내용을 증명", "테이블이 늘어남")],
         rec=[3], rec_text="약관 버전 + 동의 이력",
         ex=("동의 이력", ["회원", "약관", "동의"], [["1", "이용약관 v2", "예"], ["1", "SMS 수신 v1", "철회"]]),
         chosen="동의와 동의 일시를 저장", basis="Q5",
         notes="회원가입 화면의 동의: 이용약관(필수), 개인정보 수집·이용(필수), SMS 수신(선택), 이메일 수신(선택).\n틀리기 쉬운 점: 철회할 때 동의 줄을 지우면 예전에 동의했다는 증거가 사라진다."),
    dict(name="개인정보 보호", q="개인정보를 어떻게 지킬까?",
         methods=[("한 테이블", "회원 정보를 모두 함께", "단순하고 빠름", "한 번에 모두 유출될 위험"),
                  ("개인정보 분리", "로그인 정보와 개인정보를 다른 테이블", "권한을 다르게 줄 수 있음", "연결이 필요"),
                  ("컬럼 암호화", "전화번호 등을 암호화해 저장", "유출돼도 바로 읽지 못함", "검색이 어렵고 키 관리가 필요")],
         rec=[3], rec_text="필요한 칸만 암호화, 비밀번호는 해시",
         ex=("암호화한 모습", ["회원", "휴대전화", "비밀번호"], [["1", "x8Fa…(암호화)", "$2b$…(해시)"], ["2", "q1Lz…(암호화)", "$2b$…(해시)"]]),
         chosen="", basis="",
         notes="암호화는 키로 되돌릴 수 있고, 해시는 되돌릴 수 없다. 비밀번호는 반드시 해시로 저장한다.\n비밀번호 확인 질문의 답변도 보호 대상이다. 어느 칸을 암호화해야 하는지는 운영 전에 최신 법으로 확인한다."),
]


def text(slide, x, y, w, h, value, size=14, bold=False, color=INK, align=None, anchor=MSO_ANCHOR.TOP):
    box = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = box.text_frame
    tf.word_wrap, tf.vertical_anchor = True, anchor
    for i, line in enumerate(value.split("\n")):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        r = p.add_run()
        r.text = line
        r.font.name, r.font.size, r.font.bold, r.font.color.rgb = FONT, Pt(size), bold, color
        if align:
            p.alignment = align
    return box


def table(slide, x, y, widths, rows, size=12, row_h=0.5, hl=()):
    """rows[0] = 머리글. hl = 강조할 줄 번호(1부터)."""
    shape = slide.shapes.add_table(len(rows), len(widths), Inches(x), Inches(y), Inches(sum(widths)), Inches(row_h * len(rows)))
    t = shape.table
    t.horz_banding = False
    for c, w in enumerate(widths):
        t.columns[c].width = Inches(w)
    for r, row in enumerate(rows):
        t.rows[r].height = Inches(0.4 if r == 0 else row_h)
        for c, value in enumerate(row):
            cell = t.cell(r, c)
            cell.margin_left = cell.margin_right = Inches(0.08)
            cell.margin_top = cell.margin_bottom = Inches(0.04)
            cell.vertical_anchor = MSO_ANCHOR.MIDDLE
            cell.fill.solid()
            cell.fill.fore_color.rgb = ACCENT if r == 0 else (REC_BG if r in hl else WHITE if r % 2 else SOFT)
            p = cell.text_frame.paragraphs[0]
            run = p.add_run()
            run.text = value
            run.font.name, run.font.size = FONT, Pt(size)
            run.font.bold = r == 0 or c == 0
            run.font.color.rgb = WHITE if r == 0 else INK
    return shape


def header(slide, kicker, title):
    text(slide, 0.6, 0.35, 12, 0.35, kicker, 13, True, ACCENT)
    text(slide, 0.6, 0.68, 12.1, 0.7, title, 28, True)


def bottom(slide, label, value, x, w, fill):
    s = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(x), Inches(6.2), Inches(w), Inches(0.85))
    s.fill.solid()
    s.fill.fore_color.rgb = fill
    s.line.color.rgb = LINE
    s.shadow.inherit = False
    text(slide, x + 0.1, 6.22, w - 0.2, 0.3, label, 11, True, MUTED)
    text(slide, x + 0.1, 6.5, w - 0.2, 0.5, value, 14, True)


def build(path):
    prs = Presentation()
    prs.slide_width, prs.slide_height = Inches(13.333), Inches(7.5)
    new = lambda: prs.slides.add_slide(prs.slide_layouts[6])

    s = new()
    text(s, 0.9, 2.3, 11, 0.5, "쇼핑몰 DB 설계방법 1", 18, True, ACCENT)
    text(s, 0.9, 2.8, 11.5, 1.1, "고객 설계방법", 48, True)
    text(s, 0.9, 4.0, 11, 1.0, "12가지 주제마다 어떤 방법이 있고, 무엇을 기준으로 고르는지 정리한 자료\n2026-11-24", 18, False, MUTED)

    s = new()
    header(s, "한눈에 보기", "고객은 12가지 주제마다 방법을 고른다")
    half = len(TOPICS) // 2
    for k, start in enumerate((0, half)):
        rows = [["#", "주제", "추천 (아직 확정 전)", "정한 것"]]
        for i, t in enumerate(TOPICS[start:start + half], start + 1):
            rows.append([str(i), t["name"], t["rec_text"].split(" (")[0].split(". ")[0], t["basis"] or "미정"])
        table(s, 0.6 + k * 6.15, 1.7, [0.45, 1.45, 3.05, 0.95], rows, 13, 0.68)
    text(s, 0.6, 6.5, 12, 0.5, "'정한 것'의 D·Q 번호는 설계 기록의 번호. 일부만 정한 주제도 있으므로 각 장에서 확인", 13, False, MUTED)

    s = new()
    header(s, "고르는 순서", "누구인지부터 정하고, 붙는 정보와 보호를 정한다")
    table(s, 0.6, 1.7, [0.7, 3.2, 3.9, 4.3],
          [["순서", "정할 것", "주제", "먼저 정하는 이유"],
           ["1", "고객은 누구인가", "1 회원·비회원, 2 고객 유형", "고객 테이블의 개수가 정해짐"],
           ["2", "무엇으로 구별하나", "3 식별자, 4 로그인 수단", "다른 테이블이 고객을 가리키는 방법이 정해짐"],
           ["3", "어떤 정보가 붙나", "5 주소, 6 연락처, 7 등급", "하나인지 여러 개인지에 따라 테이블이 나뉨"],
           ["4", "시간에 따라 어떻게 바뀌나", "8 상태, 9 탈퇴, 10 변경 이력", "남길 기록과 지울 정보가 정해짐"],
           ["5", "법과 보호", "11 약관 동의, 12 개인정보 보호", "앞에서 정한 모든 테이블에 적용"]], 15, 0.75)

    for n, t in enumerate(TOPICS, 1):
        s = new()
        header(s, f"{n}. {t['name']}", t["q"])
        rows = [["방법", "모습", "장점", "단점"]]
        for i, m in enumerate(t["methods"], 1):
            rows.append([("추천 · " if i in t["rec"] else "") + m[0], *m[1:]])
        table(s, 0.6, 1.65, [1.9, 2.3, 2.0, 2.2], rows, 13, 0.95, t["rec"])
        title, head, body = t["ex"]
        text(s, 9.3, 1.6, 3.5, 0.4, "예) " + title, 13, True, ACCENT)
        w = 3.45 / len(head)
        table(s, 9.35, 2.05, [w] * len(head), [head] + body, 12, 0.5)
        text(s, 9.3, 3.9, 3.5, 0.35, "메모", 13, True, ACCENT)
        memo = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(9.35), Inches(4.25), Inches(3.45), Inches(1.6))
        memo.fill.solid()
        memo.fill.fore_color.rgb = WHITE
        memo.line.color.rgb = LINE
        memo.shadow.inherit = False
        bottom(s, "정한 것", t["chosen"] or "미정", 0.6, 4.4, ACCENT_BG)
        bottom(s, "추천", t["rec_text"], 5.15, 5.6, REC_BG)
        bottom(s, "근거", t["basis"] or "-", 10.9, 1.9, SOFT)
        NOTES[len(prs.slides)] = t["notes"]

    s = new()
    header(s, "부록", "관심 정보: 좋아요·위시리스트·재입고 알림")
    table(s, 0.6, 1.7, [2.0, 2.9, 3.6, 3.6],
          [["기능", "담는 값", "이미 정한 규칙", "설계방법"],
           ["좋아요", "회원 + 상품", "회원만, 다시 누르면 취소 (D5)", "기능별 테이블 / 한 테이블 + 종류"],
           ["위시리스트", "회원 + 상품", "회원만, 상품 단위 (D5)", "기능별 테이블 / 한 테이블 + 종류"],
           ["재입고 알림", "회원 + 단품", "회원만 (D17)", "대상이 단품이므로 따로 두기"]], 15, 0.8)
    text(s, 0.6, 5.4, 12, 0.8, "추천: 기능별 테이블. 담는 대상과 규칙이 달라서 한 테이블로 합치면 빈칸과 예외가 생긴다.", 18, True)
    NOTES[len(prs.slides)] = "관심 정보는 고객 영역에 둔다(D24). 추천은 아직 확정하지 않았다."

    s = new()
    header(s, "수업 필기", "선생님이 설명한 고객 설계방법")
    table(s, 0.6, 1.7, [2.6, 3.2, 3.1, 3.2],
          [["주제", "수업에서 부른 이름", "이 자료의 방법", "메모"]] + [["", "", "", ""]] * 6, 15, 0.7)
    prs.save(path)
    return len(prs.slides)


def osa(script):
    r = subprocess.run(["osascript", "-e", script], capture_output=True, text=True, timeout=120)
    if r.returncode:
        sys.exit(r.stderr.strip())
    return r.stdout.strip()


def to_key(pptx, key):
    name = os.path.splitext(os.path.basename(pptx))[0]
    app = 'tell application "/Applications/Keynote.app"'
    if osa(f'{app} to count (documents whose name is "{name}")') != "0":
        sys.exit(f"Keynote에 '{name}' 문서가 이미 열려 있어 멈췄습니다.")
    subprocess.run(["open", "-a", "/Applications/Keynote.app", pptx], check=True)
    for _ in range(20):
        time.sleep(2)
        if osa(f'{app} to count (documents whose name is "{name}")') == "1":
            break
    else:
        sys.exit("Keynote가 pptx를 열지 못했습니다.")
    esc = lambda v: v.replace("\\", "\\\\").replace('"', '\\"').replace("\n", '" & linefeed & "')
    lines = "\n".join(f'set presenter notes of slide {n} of d to "{esc(v)}"' for n, v in NOTES.items())
    osa(f'''{app}
set d to first document whose name is "{name}"
{lines}
save d in POSIX file "{key}"
end tell''')


if __name__ == "__main__":
    if len(sys.argv) not in (2, 3) or any(os.path.exists(a) for a in sys.argv[1:]):
        sys.exit("아직 없는 pptx 경로(와 key 경로)를 지정하세요. 이미 있는 파일은 덮어쓰지 않습니다.")
    print(build(sys.argv[1]), "slides")
    if len(sys.argv) == 3:
        to_key(sys.argv[1], sys.argv[2])
        print("saved", sys.argv[2])
