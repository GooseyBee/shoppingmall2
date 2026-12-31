"""영역 설계방법 Keynote를 docs/design/methods/ 의 노트에서 만든다(D171). 글은 노트에 있는 것만 쓴다(D168).

실행: python customer_methods_deck.py <만들 pptx 경로> [만들 key 경로]   (python-pptx 필요)
다른 영역은 price_·order_·payment_·delivery_methods_deck.py 를 같은 방법으로 실행한다.
key 경로를 주면 Keynote로 열어 저장한다. 발표자 노트는 쓰지 않는다(Keynote가 노트가 든 python-pptx 파일을 열지 못함).
파일이 이미 있으면 멈춘다. docs/design/keynote/ 의 파일은 사용자가 고치는 원본이라 묻지 않고 덮어쓰지 않는다.
"""
import os
import re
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
REC_BG, SOFT, WHITE = RGBColor(0xFF, 0xF4, 0xD6), RGBColor(0xF5, 0xF7, 0xF9), RGBColor(0xFF, 0xFF, 0xFF)

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def read_note(note, only=None):
    """노트의 주제 표, 읽은 자료, 근거 없는 주제를 읽는다."""
    s = open(os.path.join(ROOT, "design", "methods", note + "_설계방법.md"), encoding="utf-8").read()
    topics = []
    body = s[s.index("## 주제와 방법"):].split("\n## ")[0]
    for num, name, cell in re.findall(r"^\|\s*(\d+)\s*\|\s*(.+?)\s*\|\s*(.+?)\s*\|\s*$", body, re.M):  # 편집기가 칸을 공백으로 맞춰도 읽음
        methods = []
        for m in cell.split("<br>"):
            got = re.fullmatch(r"(?:\d+\) )?(.+?) \[(.+)\]( \(.+\))?", m)  # 출처 뒤 꼬리말(예: (이름으로 이해))도 읽음
            assert got, m
            methods.append((got[1], got[2].replace("`", "") + (got[3] or "")))
        if only is None or name in only:
            topics.append((name, methods))
    src = []
    for line in s[s.index("## 읽은 자료"):].split("\n## ")[0].splitlines():
        c = [x.strip() for x in line.strip("|").split("|")]
        if line.startswith("|") and not set(c[0]) <= set("-: "):  # 결제 노트는 커밋이 따로 한 칸이다
            src.append((c[0], f"{c[1]} {c[2]}" if len(c) == 4 and c[2] != "-" else c[1]))
    used = " ".join(x for _, ms in topics for _, x in ms)
    src = [(a, b) for a, b in src if a != "이름" and not a.startswith("-") and (a in used or (a == "수업 자료" and "자료 " in used))]
    over = []  # "한눈에 보기" 표가 여러 개인 노트도 있음(관리자: 계정, 권한)
    for m in re.finditer(r"^## (.+?) \(한눈에 보기.*?$(.*?)(?=^## )", s, re.M | re.S):
        rows = [[c.strip() for c in l.strip().strip("|").split("|")] for l in m[2].splitlines() if l.startswith("|")]
        rows = [r for r in rows if r[0] != "방법" and not set(r[0]) <= set("-: ")]
        notes = [l[2:] for l in m[2].splitlines() if l.startswith("- ")]
        over.append((m[1], rows, notes))
    day = re.search(r"읽은 날 (\d{4}-\d{2}-\d{2})", s)
    return topics, src, over, (day[1] if day else "2026-11-25")


def text(slide, x, y, w, h, value, size=14, bold=False, color=INK, align=None, anchor=MSO_ANCHOR.TOP):
    """슬라이드에 글상자를 하나 놓고 글(value)을 줄마다 넣는다(위치·크기는 인치, 글자 크기·굵기·색·정렬을 정함)."""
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
    """슬라이드 위쪽에 작은 머리말(kicker)과 큰 제목(title)을 놓는다."""
    text(slide, 0.6, 0.35, 12, 0.35, kicker, 13, True, ACCENT)
    text(slide, 0.6, 0.68, 12.1, 0.7, title, 28, True)



def build(path, area, note, only=None):
    """설계방법 노트(note)를 읽어 영역(area)의 설계방법 슬라이드를 만들고 path에 pptx로 저장한다. 만든 슬라이드 수를 돌려준다."""
    topics, src, over, day = read_note(note, only)
    total = sum(len(m) for _, m in topics)
    prs = Presentation()
    prs.slide_width, prs.slide_height = Inches(13.333), Inches(7.5)
    new = lambda: prs.slides.add_slide(prs.slide_layouts[6])

    s = new()
    header(s, f"{area} 설계방법 · 한눈에 보기", f"읽은 자료에서 찾은 주제 {len(topics)}개, 방법 {total}개")
    rows = [[str(n), name, str(len(m))] for n, (name, m) in enumerate(topics, 1)]
    half = (len(rows) + 1) // 2 if len(rows) > 9 else len(rows)
    for k, part in enumerate((rows[:half], rows[half:])):
        if part:
            table(s, 0.6 + k * 6.15, 1.5, [0.6, 4.2, 1.0], [["#", "주제", "방법 수"]] + part, 12, 0.36)
    text(s, 0.6, 6.75, 12.1, 0.6, "자료에 있다는 뜻이며 전부가 아니고, 우리에게 맞는지 시험한 것도 아니다. 주제 이름과 나눔은 Claude가 했다. 고른 방법은 다시 검토한 뒤 적는다.", 12, False, MUTED)

    for title, rows, notes in over:  # 노트 맨 앞의 "한눈에 보기" 표(Q98)
        s = new()
        header(s, f"{area} 설계방법 · 테이블을 설계하는 방법", title)
        table(s, 0.6, 1.45, [2.7, 3.6, 2.95, 2.85], [["방법", "구조", "장점", "단점"]] + rows, 11, min(0.6, 4.4 / len(rows)))
        text(s, 0.6, 6.35, 12.1, 0.9, "\n".join(notes + ["장단점은 Claude 판단, 괄호는 쓰는 곳 수"]), 11, False, MUTED)

    for n, (name, methods) in enumerate(topics, 1):
        s = new()
        header(s, f"{n} / {len(topics)}", f"{n}. {name}")
        rows = [["#", "방법", "출처"]] + [[str(i), *m] for i, m in enumerate(methods, 1)]
        table(s, 0.6, 1.6, [0.5, 4.1, 4.2], rows, 13, min(0.85, 4.9 / len(methods)))
        memo = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(9.75), Inches(1.6), Inches(3.0), Inches(5.2))
        memo.fill.solid()
        memo.fill.fore_color.rgb = WHITE
        memo.line.color.rgb = LINE
        memo.shadow.inherit = False
        text(s, 9.85, 1.65, 1.5, 0.3, "메모", 11, True, MUTED)

    s = new()
    header(s, "부록", f"읽은 자료 (읽은 날 {day})")
    table(s, 0.6, 1.6, [2.6, 9.4], [["이름", "저장소와 커밋"]] + [[a, b] for a, b in src], 13, 0.4)
    text(s, 0.6, 6.4, 12.1, 0.8, f"파일 이름과 하지 못한 것은 docs/design/methods/{note}_설계방법.md 에 있다.", 13)
    prs.save(path)
    return len(prs.slides)


def osa(script):
    """AppleScript 글을 osascript로 실행해 결과 글자를 돌려준다. 실패하면 오류를 보이고 멈춘다."""
    r = subprocess.run(["osascript", "-e", script], capture_output=True, text=True, timeout=120)
    if r.returncode:
        sys.exit(r.stderr.strip())
    return r.stdout.strip()


def to_key(pptx, key):
    """pptx 파일을 Keynote로 열어 key 파일로 저장한다. 같은 이름 문서가 이미 열려 있으면 멈춘다."""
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
    osa(f'''{app}
set d to first document whose name is "{name}"
save d in POSIX file "{key}"
end tell''')


def main(area, note=None, only=None):
    """명령줄 인자로 받은 pptx 경로(와 key 경로)가 아직 없는지 확인하고, 슬라이드를 만든 뒤 key 경로가 있으면 Keynote 파일로도 저장한다."""
    if len(sys.argv) not in (2, 3) or any(os.path.exists(a) for a in sys.argv[1:]):
        sys.exit("아직 없는 pptx 경로(와 key 경로)를 지정하세요. 이미 있는 파일은 덮어쓰지 않습니다.")
    print(build(sys.argv[1], area, note or area, only), "slides")
    if len(sys.argv) == 3:
        to_key(sys.argv[1], sys.argv[2])
        print("saved", sys.argv[2])


if __name__ == "__main__":
    main("고객")
