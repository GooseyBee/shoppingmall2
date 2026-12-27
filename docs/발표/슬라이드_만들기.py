"""ORAE 발표 덱 만들기 (python-pptx). 원고: ~/shoppingmall2/docs/발표/발표_원고.md"""
import sys
from pptx import Presentation
from pptx.util import Inches, Pt, Emu
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE, MSO_CONNECTOR
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.chart.data import CategoryChartData
from pptx.enum.chart import XL_CHART_TYPE, XL_LABEL_POSITION
from pptx.oxml.ns import qn
from lxml import etree

OUT = sys.argv[1]
DOCS = '/Users/koalaah/shoppingmall2/docs'
IMG = {
    'mobile': f'{DOCS}/구현/검증_사진/01_손님_상품상세_휴대폰.png',
    'home': f'{DOCS}/[-벤치마킹]/우리_지금_첫화면.jpg',
    'resend': f'{DOCS}/구현/검증_사진/07_관리자_다시보냄_송장_생김.png',
    'demo1': f'{DOCS}/[-벤치마킹]/시연/01.png',
    'demo4': f'{DOCS}/[-벤치마킹]/시연/04.png',
    'demo5': f'{DOCS}/[-벤치마킹]/시연/05.png',
}
FONT = 'Apple SD Gothic Neo'
INK, OLIVE, SAGE, GRAY, LINE, RED, GREEN, WHITE, MUTE, SOFT = (RGBColor.from_string(h) for h in
    ['111827', '3F4A2B', 'EEF1E8', '6B7280', 'E5E7EB', 'B91C1C', '15803D', 'FFFFFF', '9CA3AF', 'F3F4F6'])
LIGHT_OLIVE = RGBColor.from_string('C9D3B4')

prs = Presentation()
prs.slide_width, prs.slide_height = Inches(13.333), Inches(7.5)
BLANK = prs.slide_layouts[6]
TOTAL = 15


def font(run, size, bold=False, color=INK):
    f = run.font
    f.size, f.bold, f.color.rgb, f.name = Pt(size), bold, color, FONT
    rpr = run._r.get_or_add_rPr()
    for tag in ('a:ea', 'a:cs'):
        el = rpr.find(qn(tag))
        if el is None:
            el = etree.SubElement(rpr, qn(tag))
        el.set('typeface', FONT)


def text(slide, x, y, w, h, lines, size=16, bold=False, color=INK, align=PP_ALIGN.LEFT, anchor=MSO_ANCHOR.TOP, space=0, name=None):
    """lines: str | [str | [(text, {size,bold,color})]]"""
    tb = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    if name: tb.name = name
    tf = tb.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_right = tf.margin_top = tf.margin_bottom = 0
    tf.vertical_anchor = anchor
    if isinstance(lines, str): lines = [lines]
    for i, line in enumerate(lines):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.alignment = align
        if space: p.space_after = Pt(space)
        runs = line if isinstance(line, list) else [(line, {})]
        for t, o in runs:
            r = p.add_run(); r.text = t
            font(r, o.get('size', size), o.get('bold', bold), o.get('color', color))
    return tb


def box(slide, x, y, w, h, fill=SOFT, line=None, radius=True, name=None):
    s = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE if radius else MSO_SHAPE.RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(h))
    if radius: s.adjustments[0] = 0.08
    s.fill.solid(); s.fill.fore_color.rgb = fill
    if line is None: s.line.fill.background()
    else: s.line.color.rgb = line; s.line.width = Pt(1)
    s.shadow.inherit = False
    if name: s.name = name
    return s


def label_box(slide, x, y, w, h, t, fill=SOFT, color=INK, size=18, bold=True, line=None):
    s = box(slide, x, y, w, h, fill, line)
    tf = s.text_frame; tf.margin_left = tf.margin_right = Inches(0.1)
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE; tf.word_wrap = True
    lines = t if isinstance(t, list) else [t]
    for i, ln in enumerate(lines):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.alignment = PP_ALIGN.CENTER
        r = p.add_run(); r.text = ln
        font(r, size if i == 0 else size - 5, bold if i == 0 else False, color if i == 0 else (GRAY if fill != INK else LIGHT_OLIVE))
    return s


def arrow(slide, x1, y1, x2, y2, color=OLIVE, width=2):
    c = slide.shapes.add_connector(MSO_CONNECTOR.STRAIGHT, Inches(x1), Inches(y1), Inches(x2), Inches(y2))
    c.line.color.rgb = color; c.line.width = Pt(width)
    ln = c.line._get_or_add_ln()
    tail = etree.SubElement(ln, qn('a:tailEnd')); tail.set('type', 'triangle'); tail.set('w', 'med'); tail.set('len', 'med')
    return c


def bg(slide, color):
    f = slide.background.fill; f.solid(); f.fore_color.rgb = color


def frame(n, section, title, sub=None, dark=False):
    s = prs.slides.add_slide(BLANK)
    bg(s, INK if dark else WHITE)
    c1, c2 = (LIGHT_OLIVE, MUTE) if dark else (OLIVE, MUTE)
    text(s, 0.6, 0.38, 8, 0.3, [[('ORAE', {'bold': True, 'color': c1}), ('   /   ' + section, {'color': c1})]], size=12)
    text(s, 11.2, 0.38, 1.53, 0.3, f'{n:02d} / {TOTAL}', size=12, color=c2, align=PP_ALIGN.RIGHT)
    if title:
        text(s, 0.6, 0.85, 12.1, 0.8, title, size=34, bold=True, color=WHITE if dark else INK, name='Title')
    if sub:
        text(s, 0.6, 1.62, 12.1, 0.45, sub, size=16, color=MUTE if dark else GRAY)
    return s


def source(s, t, dark=False):
    text(s, 0.6, 6.95, 12.1, 0.3, t, size=11, color=MUTE)


def band(s, y, parts, h=0.75, fill=INK):
    b = box(s, 0.6, y, 12.13, h, fill)
    tf = b.text_frame; tf.margin_left = Inches(0.35); tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    p = tf.paragraphs[0]
    for t, o in parts:
        r = p.add_run(); r.text = t
        font(r, o.get('size', 18), o.get('bold', True), o.get('color', WHITE))
    return b


def pic(s, path, x, y, w=None, h=None, crop=None, name=None, border=True):
    p = s.shapes.add_picture(path, Inches(x), Inches(y), Inches(w) if w else None, Inches(h) if h else None)
    if crop:
        p.crop_left, p.crop_top, p.crop_right, p.crop_bottom = crop
        if w and h: p.width, p.height = Inches(w), Inches(h)
    if border: p.line.color.rgb = LINE; p.line.width = Pt(0.75)
    if name: p.name = name
    return p


def card(s, x, y, w, h, kicker, head, body, fill=SOFT, kcolor=OLIVE, hsize=24):
    box(s, x, y, w, h, fill)
    text(s, x + 0.3, y + 0.28, w - 0.6, 0.3, kicker, size=13, bold=True, color=kcolor)
    text(s, x + 0.3, y + 0.68, w - 0.6, 0.7, head, size=hsize, bold=True)
    text(s, x + 0.3, y + 1.45, w - 0.6, h - 1.6, body, size=15, color=GRAY)


# 1 ─ 표지
s = prs.slides.add_slide(BLANK); bg(s, INK)
text(s, 0.75, 0.6, 8, 0.3, [[('ORAE', {'bold': True, 'color': LIGHT_OLIVE}), ('   /   FASHION COMMERCE        2026. 12. 28', {'color': LIGHT_OLIVE})]], size=13)
text(s, 0.75, 1.9, 7.6, 2.2, ['재발송 요청 8건,', '새 송장은 한 장만'], size=52, bold=True, color=WHITE, name='Title')
text(s, 0.75, 4.25, 7.6, 0.5, '패션 자사몰을 설계하고, 시험하며 찾은 문제들', size=20, color=RGBColor.from_string('D1D5DB'))
text(s, 0.75, 6.55, 9, 0.35, 'DB 모델링   /   동시성 제어   /   무중단 배포   /   에이전트와 배포 검증', size=14, bold=True, color=LIGHT_OLIVE)
for i in range(8):
    y = 1.75 + i * 0.5
    box(s, 8.9, y, 1.2, 0.28, RGBColor.from_string('4B5563'))
    arrow(s, 10.2, y + 0.14, 11.35, 3.66, color=RGBColor.from_string('6B8F4E'), width=1.25)
label_box(s, 11.4, 3.3, 1.3, 0.72, '1건', fill=LIGHT_OLIVE, color=INK, size=24)
text(s, 8.9, 5.85, 1.6, 0.3, '동시 요청 8건', size=12, bold=True, color=WHITE)
text(s, 11.4, 4.15, 1.3, 0.3, '결과는 한 번', size=12, bold=True, color=LIGHT_OLIVE, align=PP_ALIGN.CENTER)
_note = '같은 요청이 여러 번 와도 결과는 한 번이어야 한다는 문제를 끝까지 따라가 본 이야기입니다. (15초)'

# 2 ─ 목차
s = frame(2, 'CONTENTS', '같은 요청, 한 번의 결과를 따라가는 순서')
items = [('01', '벤치마킹', '무엇을 보고 만들었나'), ('02', '데이터 모델', '송장을 덮어쓰지 않는 설계'), ('03', '제품과 업무 흐름', '고객과 관리자가 함께 처리'),
         ('04', '동시성', '8번 요청에 송장 1장'), ('05', '무중단 배포와 장애', 'Blue-Green · 세션 · Redis'), ('06', '에이전트와 배포 검증', 'Shadow + 미스터리 쇼퍼'), ('07', '검증 방식과 다음 질문', '')]
for i, (n, t, d) in enumerate(items):
    y = 2.0 + i * 0.66
    text(s, 0.6, y, 0.7, 0.5, n, size=20, bold=True, color=OLIVE)
    text(s, 1.35, y, 3.4, 0.5, t, size=20, bold=True)
    text(s, 4.6, y + 0.04, 3.2, 0.5, d, size=15, color=GRAY)
box(s, 8.2, 2.0, 4.53, 4.6, SAGE)
text(s, 8.5, 2.25, 4, 0.35, '핵심 기술 6개가 나오는 장', size=15, bold=True, color=OLIVE)
techs = [('Shadow Deployment', '12'), ('Blue-Green Deployment', '8'), ('비즈니스 로직 비교', '12'), ('데이터 정합성', '5 · 14'), ('동시성 제어', '7'), ('디지털 트윈 (일부)', '12')]
for i, (t, n) in enumerate(techs):
    y = 2.8 + i * 0.6
    text(s, 8.5, y, 3.0, 0.4, t, size=16, bold=True)
    text(s, 11.4, y, 1.0, 0.4, n, size=16, bold=True, color=OLIVE, align=PP_ALIGN.RIGHT)
text(s, 8.5, 6.15, 4, 0.3, '디지털 트윈: 회원 로그인 흐름은 아직 비교 못 함', size=11, color=GRAY)
_note = '오른쪽 표는 핵심 기술 6개가 어느 장에 나오는지입니다. 디지털 트윈은 일부만 됐다고 먼저 말합니다. (45초)'

# 3 ─ 벤치마킹
s = frame(3, '01  BENCHMARK', '화면은 보고 배우고, 데이터는 내 설계대로', '쇼핑몰 네 곳은 직접 열어 보고, 관리자 두 곳은 공개 도움말로 업무 흐름을 확인했습니다')
shops = [('Our Legacy', '1순위', '상세에서 정보는 왼쪽, 사진은 오른쪽 세로. 정보 칸은 하나를 열면 나머지가 닫힘'),
         ('The Row', '상세', '사이즈를 글자로 고르고, 품절은 줄을 그음'),
         ('아더에러', '정보·정책', '사이즈 가이드·소재·취급안내, 교환·반품 기간 비교'),
         ('앤더슨벨', '분류', '카테고리 구조 그대로 상품 789개를 만들어 시험')]
text(s, 0.6, 2.3, 7, 0.3, '쇼핑몰 4곳 · 손님 화면', size=14, bold=True, color=GRAY)
for i, (n, k, d) in enumerate(shops):
    x, y = 0.6 + (i % 2) * 3.62, 2.7 + (i // 2) * 1.72
    box(s, x, y, 3.47, 1.57, SOFT)
    text(s, x + 0.25, y + 0.2, 2.2, 0.4, n, size=19, bold=True)
    text(s, x + 2.2, y + 0.24, 1.05, 0.3, k, size=12, bold=True, color=OLIVE, align=PP_ALIGN.RIGHT)
    text(s, x + 0.25, y + 0.68, 3.0, 0.85, d, size=14, color=GRAY)
text(s, 8.0, 2.3, 4.7, 0.3, '관리자 2곳 · 판매 업무', size=14, bold=True, color=GRAY)
admins = [('카페24', '홈에 할 일 + 매출 요약 + 주문 처리 현황. 출고는 줄마다 송장 입력 → 골라서 한 번에 저장. 반품은 상태별 탭'),
          ('스마트스토어센터', '주문을 일하는 순서의 단계 탭으로. 발송기한 지난 주문만 골라 보기')]
for i, (n, d) in enumerate(admins):
    y = 2.7 + i * 1.72
    box(s, 8.0, y, 4.73, 1.57, SAGE)
    text(s, 8.25, y + 0.2, 4.2, 0.4, n, size=19, bold=True, color=OLIVE)
    text(s, 8.25, y + 0.66, 4.25, 0.9, d, size=14, color=INK)
band(s, 6.2, [('다르게 한 것   ', {'color': LIGHT_OLIVE}), ('두 쇼핑몰은 색마다 상품이 따로지만, 색은 옵션 · 가격은 상품 하나에 두는 설계를 지킴', {'size': 16})], h=0.62)
source(s, '로고·사진·문구는 쓰지 않음 · 관리자 화면 배치는 로그인이 필요해 보지 못하고 흐름만 가져옴(2026-12-27 공개 도움말)')
_note = '보기 좋은 곳은 따라 했지만, 데이터 구조는 바꾸지 않았습니다. 앤더슨벨은 색마다 상품이 따로지만, 저는 가격을 상품 하나에 두는 설계를 지켰습니다. 관리자 화면은 카페24와 스마트스토어의 일하는 순서를 가져왔습니다. (2분)'

# 4 ─ 데이터 모델
s = frame(4, '02  DATA MODEL', '송장을 덮어쓰면 첫 배송의 흔적이 사라집니다', '재발송한 뒤에도 고객과 관리자가 원래 송장을 찾아볼 수 있게 설계했습니다')
label_box(s, 0.6, 2.9, 2.8, 0.95, '주문 1건', fill=INK, color=WHITE, size=20)
label_box(s, 5.0, 2.9, 3.0, 0.95, '원래 송장 111', fill=SOFT, size=20)
label_box(s, 9.73, 2.9, 3.0, 0.95, '재발송 송장 333', fill=SAGE, size=20)
arrow(s, 3.45, 3.375, 4.95, 3.375)
arrow(s, 9.68, 3.375, 8.05, 3.375)
text(s, 8.1, 2.45, 1.6, 0.35, '원래 송장 참조', size=13, bold=True, color=OLIVE, align=PP_ALIGN.CENTER)
for x, h, d in [(0.6, '무엇을 샀나', '주문 내역과 금액'), (5.0, '처음 보낸 상자', '기존 송장과 배송 이력 그대로'), (9.73, '다시 보낸 상자', '새 송장과 처리 이력 추가')]:
    text(s, x, 4.15, 3.0, 0.4, h, size=18, bold=True)
    text(s, x, 4.6, 3.0, 0.4, d, size=15, color=GRAY)
band(s, 5.75, [('12월 23일 설계 집계    ', {'color': LIGHT_OLIVE}), ('테이블 79개 · 컬럼 960개   /   주요 설계 결정 15개 재검토', {})])
source(s, '설계_되짚기.md · README  /  그림의 송장 번호는 설명용 예시')
_note = '재발송할 때 송장 번호를 바꿔 쓰면 처음 보낸 상자의 기록이 사라집니다. 그래서 새 송장이 원래 송장을 가리키게 했습니다. (1분)'

# 5 ─ 제품 화면
s = frame(5, '03  PRODUCT', '고객의 상품 상세에서 관리자의 재발송까지', '손님 화면(PC·휴대폰)과 관리자 배송 화면')
pic(s, IMG['mobile'], 0.6, 2.25, w=2.1, h=4.45, crop=(0, 0, 0, 0.62))
pic(s, IMG['home'], 2.95, 2.25, w=4.75, h=2.97, crop=(0, 0, 0, 1 - (1425 * 2.97 / 4.75) / 5208))
pic(s, IMG['resend'], 7.95, 2.25, w=4.78, h=2.97, crop=(0, 0, 0, 0.12))
text(s, 2.95, 5.4, 4.75, 1.2, [[('손님', {'bold': True, 'color': OLIVE})], 'PC 첫 화면과 휴대폰 상품 상세. 상품·옵션·가격은 내 설계 그대로'], size=15, color=GRAY, space=4)
text(s, 7.95, 5.4, 4.78, 1.2, [[('관리자', {'bold': True, 'color': OLIVE})], '재발송하면 새 송장이 생기고, 원래 송장 번호가 함께 보임'], size=15, color=GRAY, space=4)
source(s, '검증 사진 01 · 07(2026-12-22~23 브라우저 확인, 시험용 데이터) · 손님 첫 화면 캡처')
_note = '왼쪽이 손님 화면, 오른쪽이 관리자 재발송 결과입니다. (1분)'

# 6 ─ 업무 흐름
s = frame(6, '03  WORKFLOW', '주문 한 건을 고객과 관리자가 함께 처리합니다', '주문이 끝난 뒤에도 배송 문제, 반품, 환불이 원래 거래와 이어집니다')
steps = ['주문', '결제 확인', '출고', '배송 문제', '재발송']
for i, t in enumerate(steps):
    x = 0.6 + i * 2.5
    label_box(s, x, 2.55, 2.13, 0.85, t, fill=INK if t == '재발송' else SOFT, color=WHITE if t == '재발송' else INK, size=18)
    if i: arrow(s, x - 0.33, 2.975, x - 0.04, 2.975)
back = ['환불 처리', '반품 검수 · 배송비', '반품 신청']
xs = [3.1, 6.42, 10.6]; ws = [2.9, 3.4, 2.13]
for x, w, t in zip(xs, ws, back):
    label_box(s, x, 4.0, w, 0.85, t, fill=SAGE, size=18)
arrow(s, 11.665, 3.45, 11.665, 3.95)
arrow(s, 10.55, 4.425, 9.87, 4.425)
arrow(s, 6.37, 4.425, 6.05, 4.425)
text(s, 0.6, 4.25, 2.3, 0.4, '재발송 뒤 반품 예', size=14, bold=True, color=OLIVE)
band(s, 5.55, [('검증 기준    ', {'color': LIGHT_OLIVE}), ('같은 요청이 여러 번 들어와도 송장 생성과 재고 차감은 각각 한 번', {})])
source(s, '검증 사진 03~11  /  토스페이먼츠 테스트 환경과 모의 결제사로 확인')
_note = '주문부터 환불까지 한 거래로 이어집니다. 이 흐름의 어디서든 같은 요청이 두 번 오면 안 되는 지점이 있습니다. (1분 30초)'

# 7 ─ 동시성
s = frame(7, '04  CONCURRENCY', '동시에 8번 요청하자 새 송장도 8개 생겼습니다', '관리자 재발송 요청을 스레드 8개로 동시에 보내고, 처리 건수와 실제 재고를 함께 확인했습니다')
cards = [('01  처음 결과', '재발송 8건', '이미 처리된 요청인지 보는 조회가, 잠금을 기다리기 전의 상태를 읽었습니다', SOFT, RED),
         ('02  바꾼 것', 'READ COMMITTED', '주문 잠금은 그대로 두고, 잠금 뒤 다시 읽을 때 앞 거래가 확정한 내용을 보게 했습니다', SOFT, INK),
         ('03  다시 시험', '재발송 1건', '성공 1건, 원래 송장에 이어진 새 송장 1장, 창고 재고 10 → 9', SAGE, GREEN)]
for i, (k, h, d, f, hc) in enumerate(cards):
    x = 0.6 + i * 4.12
    box(s, x, 2.35, 3.88, 3.0, f)
    text(s, x + 0.3, 2.6, 3.3, 0.3, k, size=13, bold=True, color=OLIVE)
    text(s, x + 0.3, 3.0, 3.3, 0.6, h, size=28, bold=True, color=hc)
    text(s, x + 0.3, 3.8, 3.3, 1.5, d, size=15, color=GRAY)
band(s, 5.65, [('원인    ', {'color': LIGHT_OLIVE}), ('REPEATABLE READ에서 앞선 일반 조회의 스냅샷을 잠금 뒤에도 다시 썼습니다', {'size': 17})])
source(s, '6단계_추가_점검.md · ConcurrencyTest.java  /  같은 시점의 요청을 재현한 자동 시험')
_note = '잠금을 걸었는데도 8건이 생긴 이유는 격리 수준이었습니다. 잠금 전에 읽은 스냅샷을 잠금 뒤에도 그대로 봤기 때문입니다. (2분)'

# 8 ─ Blue-Green
s = frame(8, '05  BLUE-GREEN', '서버가 바뀌면 로그인은 어디에 남을까요?', '실험 복사본에서 HAProxy가 요청을 보낼 서버를 바꾸고, 두 서버가 세션 저장소를 함께 씁니다')
label_box(s, 0.6, 3.25, 2.0, 0.9, '고객', size=20)
label_box(s, 3.4, 3.25, 2.4, 0.9, 'HAProxy', fill=INK, color=WHITE, size=20)
label_box(s, 6.9, 2.35, 2.8, 0.9, ['Blue', '기존 버전'], size=20)
label_box(s, 6.9, 4.15, 2.8, 0.9, ['Green', '새 버전'], fill=SAGE, size=20)
label_box(s, 10.73, 3.25, 2.0, 0.9, 'Redis 세션', fill=SAGE, size=19)
arrow(s, 2.65, 3.7, 3.35, 3.7); arrow(s, 5.85, 3.6, 6.85, 2.85); arrow(s, 5.85, 3.8, 6.85, 4.55)
arrow(s, 9.75, 2.85, 10.68, 3.55); arrow(s, 9.75, 4.55, 10.68, 3.85)
band(s, 5.65, [('읽기 부하 초당 50건 × 90초    |    전환 중 4,500건 실패 0건    |    p95 6.4ms', {})])
source(s, '무중단배포/README.md · 격리 환경에서 1번  /  데이터베이스와 따로인 로그인 세션 경로만 그림')
_note = '버전을 바꿔도 손님 로그인이 풀리지 않으려면 세션이 서버 밖에 있어야 합니다. (1분)'

# 9 ─ 공유 세션 (막대 차트)
s = frame(9, '05  SESSION TEST', '공유 세션으로 전환 중 인증 실패 34.45% → 0%', '로그인한 가상 사용자 20명이 80초 동안 요청. 막대는 전체 요청 중 401 응답의 비율')
cd = CategoryChartData(); cd.categories = ['서버 메모리', 'Redis 공유']; cd.add_series('401 비율(%)', (34.45, 0))
gf = s.shapes.add_chart(XL_CHART_TYPE.BAR_CLUSTERED, Inches(0.6), Inches(2.3), Inches(8.2), Inches(3.6), cd)
ch = gf.chart; ch.has_legend = False; ch.has_title = False
pl = ch.plots[0]; pl.gap_width = 90; pl.has_data_labels = True
dl = pl.data_labels; dl.number_format = '0.00"%"'; dl.number_format_is_linked = False; dl.position = XL_LABEL_POSITION.OUTSIDE_END
dl.font.size = Pt(16); dl.font.bold = True; dl.font.name = FONT
ser = pl.series[0]
for i, c in enumerate([RED, GREEN]):
    pt = ser.points[i]; pt.format.fill.solid(); pt.format.fill.fore_color.rgb = c
ca = ch.category_axis; ca.tick_labels.font.size = Pt(16); ca.tick_labels.font.name = FONT; ca.format.line.color.rgb = LINE; ca.reverse_order = True
va = ch.value_axis; va.maximum_scale = 40; va.minimum_scale = 0; va.has_major_gridlines = True
va.major_gridlines.format.line.color.rgb = LINE; va.tick_labels.font.size = Pt(12); va.tick_labels.font.color.rgb = GRAY; va.format.line.fill.background()
box(s, 9.2, 2.3, 3.53, 1.65, SOFT)
text(s, 9.45, 2.5, 3.1, 1.3, [[('서버 메모리', {'bold': True, 'color': RED})], '56,570건 중 19,489건'], size=16, space=6)
box(s, 9.2, 4.2, 3.53, 1.65, SAGE)
text(s, 9.45, 4.4, 3.1, 1.3, [[('Redis 공유', {'bold': True, 'color': GREEN})], '53,640건 중 0건'], size=16, space=6)
source(s, '무중단배포/README.md · 공유 세션 시험과 서버 메모리 대조 시험 각 1번 · 요청 수가 달라 비율로 비교')
_note = '두 실험은 요청 수가 달라 비율로 비교했습니다. 다음 질문은 Redis 자체가 멈췄을 때입니다. (1분)'

# 10 ─ Redis 장애
s = frame(10, '05  REDIS OUTAGE', 'Redis가 멈춰도 상품은 볼 수 있게', 'Redis를 20초 멈추고, 로그인 사용자 20명과 초당 50건 읽기 부하로 바꾸기 전후를 봤습니다')
cards = [('H1  처음', '상품 조회 실패 601건', '프록시가 서버 전체를 빼서 상품 조회가 약 12초 막힘', SOFT, RED),
         ('H1b  준비 검사에서 Redis 분리', '상품 조회 4,480건 성공', '로그인 관련 요청에는 500 오류 100건이 남음', SOFT, INK),
         ('H1c  대기 단축 + 오류 처리', '상품 조회 4,488건 성공', '500 오류 0건. 대신 397건에 503과 재시도 안내', SAGE, GREEN)]
for i, (k, h, d, f, hc) in enumerate(cards):
    x = 0.6 + i * 4.12
    box(s, x, 2.35, 3.88, 3.0, f)
    text(s, x + 0.3, 2.6, 3.3, 0.3, k, size=13, bold=True, color=OLIVE)
    text(s, x + 0.3, 3.0, 3.3, 0.9, h, size=22, bold=True, color=hc)
    text(s, x + 0.3, 3.95, 3.3, 1.3, d, size=15, color=GRAY)
band(s, 5.65, [('남은 한계    ', {'color': LIGHT_OLIVE}), ('Redis를 아예 재시작하면 로그인 사용자 20명 모두 세션을 잃음', {})])
source(s, '무중단배포/README.md · H1 / H1b / H1c 각 1번 · 재시작(H2)은 따로 한 실험')
_note = '세션 저장소가 멈췄을 때 쇼핑까지 멈추면 안 됩니다. 준비 상태 검사에서 Redis를 떼어 상품 조회는 살렸습니다. (1분 30초)'

# 11 ─ 에이전트 3개
s = frame(11, '06  AGENTS', '사람이 승인하고, 기록이 남고, 배포 전에 막는다', '에이전트 3개 — 지금 판단은 규칙으로 합니다(AI 에이전트 구조, 모델 연결 전)')
rows = [('손님 상담', '내 주문·배송·적립금 조회, 입금 전 주문 취소', '바꾸는 일은 승인 카드에서 허락해야 한 번 실행. 남의 주문·입금된 주문 취소는 카드 없이 이유를 말함'),
        ('관리자 업무', '오늘 할 일, 주문 찾기, 재고 부족, 적립금 조정', '실행할 때마다 역할 권한을 DB에서 다시 확인. 권한이 없거나 0원·없는 회원이면 카드를 안 띄움'),
        ('배포 검증', '새 버전을 Shadow · 미스터리 쇼퍼 · Canary로 검증', '하나라도 어긋나면 자동 보류. 손님은 기존 버전 그대로')]
text(s, 0.6, 2.3, 2.6, 0.3, '에이전트', size=13, bold=True, color=GRAY)
text(s, 3.4, 2.3, 4.0, 0.3, '하는 일', size=13, bold=True, color=GRAY)
text(s, 7.6, 2.3, 5.1, 0.3, '지키는 장치', size=13, bold=True, color=GRAY)
for i, (a, b, c) in enumerate(rows):
    y = 2.7 + i * 1.12
    box(s, 0.6, y, 12.13, 1.0, SOFT if i < 2 else SAGE)
    o = s.shapes.add_shape(MSO_SHAPE.OVAL, Inches(0.85), Inches(y + 0.25), Inches(0.5), Inches(0.5))
    o.fill.solid(); o.fill.fore_color.rgb = INK if i < 2 else OLIVE; o.line.fill.background()
    tf = o.text_frame; tf.margin_left = tf.margin_right = 0; p = tf.paragraphs[0]; p.alignment = PP_ALIGN.CENTER
    r = p.add_run(); r.text = str(i + 1); font(r, 16, True, WHITE)
    text(s, 1.55, y + 0.3, 1.8, 0.45, a, size=18, bold=True, anchor=MSO_ANCHOR.MIDDLE)
    text(s, 3.4, y + 0.18, 4.0, 0.7, b, size=15, anchor=MSO_ANCHOR.MIDDLE)
    text(s, 7.6, y + 0.12, 4.95, 0.8, c, size=14, color=GRAY, anchor=MSO_ANCHOR.MIDDLE)
text(s, 0.6, 6.08, 12.1, 0.3, [[('감사 지킴이(에이전트 아님)  ', {'bold': True, 'color': OLIVE}), ('모든 도구 호출을 규칙으로 다시 검사 — 승인 없이 실행 · 입력 바뀜 · 남의 주문을 찾아냄', {})]], size=14)
text(s, 0.6, 6.45, 12.1, 0.3, [[('실제 서버에 말 27가지 → 27가지 기대대로, 감사 지킴이 지적 0 (각 1번)', {'bold': True})]], size=14)
source(s, 'AI에이전트/17_에이전트_보완_2026-12-27.md · 유료 AI API는 아직 쓰지 않음')
_note = 'AI가 직접 돈과 주문을 바꾸지 않습니다. 바꾸는 일은 사람이 허락해야 한 번만 실행되고, 처음부터 할 수 없는 요청은 승인 카드도 만들지 않습니다. 모델 없이 규칙으로 판단한다는 점은 숨기지 않고 먼저 말합니다. (2분)'

# 12 ─ Shadow + 미스터리 쇼퍼
s = frame(12, '06  SHADOW + MYSTERY SHOPPER', 'HTTP 200만 보면 통과, 가상 고객은 막았다', '같은 행동 계획을 지금 버전과 새 버전(Shadow)에 똑같이 재생하고, 결과와 규칙을 비교합니다')
hdr = ['배포한 버전', '응답 비교(Shadow)', '미스터리 쇼퍼가 본 것', '판정']
cols = [0.6, 3.5, 6.55, 11.1]; widths = [2.8, 2.95, 4.45, 1.63]
for x, w, t in zip(cols, widths, hdr):
    text(s, x + 0.15, 2.3, w, 0.3, t, size=13, bold=True, color=GRAY)
data = [('금액 100원 결함', '1,203건 모두 일치', '미리 본 금액 170,000원 ≠ 주문 금액 170,100원', 'BLOCK'),
        ('취소한 척 결함', '기록 못 남김', '취소 뒤에도 입금 전 상태, 취소 이력 0줄', 'BLOCK'),
        ('재고 두 번 잡기 결함', '4,721건 중 4,720건 일치', '잡아 둔 재고가 주문 하나에 2씩 늚', 'BLOCK'),
        ('정상 빌드', '통과', 'Canary 1 → 10 → 50% → 100%', 'PASS')]
for i, (a, b, c, d) in enumerate(data):
    y = 2.7 + i * 0.8
    box(s, 0.6, y, 12.13, 0.7, SOFT if d == 'BLOCK' else SAGE)
    for x, w, t, bold in [(cols[0], widths[0], a, True), (cols[1], widths[1], b, False), (cols[2], widths[2], c, False)]:
        text(s, x + 0.15, y + 0.12, w - 0.2, 0.5, t, size=15, bold=bold, anchor=MSO_ANCHOR.MIDDLE)
    label_box(s, cols[3] + 0.15, y + 0.13, 1.33, 0.44, d, fill=RED if d == 'BLOCK' else GREEN, color=WHITE, size=15)
text(s, 0.6, 5.98, 7.4, 0.6, [[('가상 고객 5명  ', {'bold': True, 'color': OLIVE}), ('둘러보기 · 첫 주문 · 입금 전 취소 · 마지막 재고 6명 동시 주문 · 주문 버튼 두 번', {})]], size=14)
box(s, 8.3, 5.9, 4.43, 0.8, INK)
text(s, 8.5, 5.97, 4.1, 0.66, [[('15 / 15 PASS  ', {'bold': True, 'color': LIGHT_OLIVE, 'size': 20}), ('정상 빌드 연속, 오탐 0', {'color': WHITE})]], size=14, anchor=MSO_ANCHOR.MIDDLE)
source(s, '무중단배포/미스터리쇼퍼/README.md · 결함 배포는 결함마다 1번 · 응답 비교기는 읽기 요청만 비교 · 디지털 트윈은 회원 로그인 흐름 비교 전')
_note = '응답 비교는 세 결함 모두 일치였습니다. 손님 요청에 주문 같은 쓰기가 없었기 때문입니다. 그래서 배포 전에 가상 고객이 주문·취소·재고 경쟁을 직접 해 보고, 두 버전 결과가 다르거나 규칙이 깨지면 배포를 멈춥니다. (2분 30초)'

# 13 ─ 시연
s = frame(13, 'DEMO', '관리자 홈에서 출고까지 한 흐름으로', '출고 담당(ship1) 화면 · 복사본 DB 서버에서 촬영')
for i, (k, t) in enumerate([('demo1', '① 홈: 처리할 일이 맨 위'), ('demo4', '② 줄마다 송장번호 → 저절로 골라짐'), ('demo5', '③ 고른 2건을 한 번에 저장')]):
    x = 0.6 + i * 4.12
    pic(s, IMG[k], x, 2.35, w=3.88, h=2.43)
    text(s, x, 4.95, 3.88, 0.4, t, size=16, bold=True)
text(s, 0.6, 5.6, 12.1, 0.9, ['카페24의 \'배송 준비 중\' 흐름(줄마다 입력 → 골라서 처리)과 스마트스토어의 \'발송기한 초과 조회\'를 우리 권한 구조 위에 올렸습니다.',
     '출고 권한이 없는 역할(상담)에게는 입력칸이 보이지 않습니다.'], size=15, color=GRAY, space=4)
source(s, '시연 화면 6장: docs/[-벤치마킹]/시연/ · 2건 저장 결과 "송장 2건을 만들었습니다"(2026-12-27)')
_note = '시간이 있으면 시연 화면 6장을 차례로 넘깁니다. 없으면 이 한 장으로 설명합니다. (2분)'

# 14 ─ 검증 방식
s = frame(14, '07  VERIFICATION', 'AI가 제안한 설계는 어떻게 검증했나', '결정의 출처를 남기고, 반례를 찾고, 결과를 데이터로 다시 확인했습니다')
for i, (k, h, d) in enumerate([('01  기록', '누가 결정했나', 'AI 제안과 직접 정한 규칙을 나눠 적고, 중요한 결정 15개를 다시 검토'),
                               ('02  반례', '배송이 두 번 된다면?', '기존 송장 번호를 바꾸면 첫 배송 이력이 사라짐 → 원래 송장과 새 송장의 관계로'),
                               ('03  확인', 'DB에 무엇이 남았나', '성공 응답 수만이 아니라 새 송장 수와 창고 재고를 조회해 중복을 확인')]):
    card(s, 0.6 + i * 4.12, 2.3, 3.88, 2.85, k, h, d)
box(s, 0.6, 5.45, 12.13, 1.25, INK)
for x, big, small in [(0.95, '287', '전체 자동 시험'), (3.95, '0', '실패'), (6.25, '8', '미실행')]:
    text(s, x, 5.55, 2.2, 0.7, big, size=36, bold=True, color=LIGHT_OLIVE if big != '0' else WHITE)
    text(s, x, 6.25, 2.6, 0.35, small, size=13, color=RGBColor.from_string('D1D5DB'))
text(s, 8.6, 5.6, 3.9, 0.95, ['2026-12-27 · 복사본 DB에서 1번', '일반 기능을 포함한 회차 결과이며, 전체 보안 인증을 뜻하지 않음'], size=13, color=RGBColor.from_string('D1D5DB'), space=4)
source(s, '설계_되짚기.md · AI에이전트/17_에이전트_보완_2026-12-27.md')
_note = '응답이 성공이라는 것만 믿지 않고, DB에 실제로 몇 개가 남았는지를 봤습니다. (1분)'

# 15 ─ 마무리
s = frame(15, 'NEXT', None, dark=True)
text(s, 0.75, 1.3, 11.8, 1.8, ['한 번만 처리하기,', [('그다음 질문', {'color': LIGHT_OLIVE})]], size=46, bold=True, color=WHITE, name='Title')
qs = [('01', '중복 방지', '돈이 오가는 요청을 다시 보내도 한 번만 처리되는가?'),
      ('02', '검산', '잔액과 거래 기록의 합계가 언제나 맞는가?'),
      ('03', '장애 범위', '검색이나 세션이 멈춰도 거래 결과는 지켜지는가?')]
for i, (n, h, q) in enumerate(qs):
    y = 3.55 + i * 0.85
    line = s.shapes.add_connector(MSO_CONNECTOR.STRAIGHT, Inches(0.75), Inches(y - 0.15), Inches(12.58), Inches(y - 0.15))
    line.line.color.rgb = RGBColor.from_string('374151'); line.line.width = Pt(1)
    text(s, 0.75, y, 0.8, 0.5, n, size=18, bold=True, color=LIGHT_OLIVE)
    text(s, 1.6, y, 3.2, 0.5, h, size=20, bold=True, color=WHITE)
    text(s, 5.2, y + 0.02, 7.4, 0.5, q, size=18, color=RGBColor.from_string('D1D5DB'))
text(s, 0.75, 6.55, 6, 0.4, '감사합니다', size=18, bold=True, color=LIGHT_OLIVE)
_note = '같은 요청에 결과를 한 번만 남기는 문제는 돈이 오가는 곳에서 더 중요해집니다. 다음에 풀 질문 세 가지로 마칩니다. (30초)'

prs.core_properties.title = 'ORAE 패션 자사몰 — 재발송 요청 8건, 새 송장은 한 장만'
prs.core_properties.author = 'ORAE'
prs.save(OUT)
print('saved', OUT, len(prs.slides), 'slides')
