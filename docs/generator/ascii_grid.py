"""글자 그림을 칸(격자) 단위로 그리는 도구. 한글은 2칸을 차지한다.
PDF는 글자를 한 칸씩 위치를 정해 찍으므로 어떤 글꼴에서도 줄이 어긋나지 않는다.
쓰는 곳: product_relation_ascii.py (member_relation_ascii.py는 같은 방식을 안에 갖고 있음)
"""
import html, os, subprocess, tempfile, unicodedata

CONT = None  # 넓은 글자의 둘째 칸


def wide(ch):
    """글자 ch가 화면에서 2칸을 차지하는 넓은 글자(한글 등)인지 돌려준다."""
    return unicodedata.east_asian_width(ch) in ("W", "F")


def dw(s):
    """글 s가 차지하는 칸 수(넓은 글자는 2칸)를 돌려준다."""
    return sum(2 if wide(c) else 1 for c in s)


class Grid:
    """글자 그림 격자. 글·상자·선을 칸 단위로 그리고 txt와 PDF로 저장한다."""
    def __init__(self, w, h):
        """너비 w, 높이 h인 빈 격자를 만든다."""
        self.W, self.g = w, [[" "] * w for _ in range(h)]

    def put(self, x, y, s):
        """(x, y)부터 글 s를 한 글자씩 찍는다. 넓은 글자는 다음 칸을 CONT로 채운다. 다음 x 위치를 돌려준다."""
        for ch in s:
            self.g[y][x] = ch
            if wide(ch):
                self.g[y][x + 1] = CONT
                x += 2
            else:
                x += 1
        assert x <= self.W, s
        return x

    def box(self, x, y, w, lines):
        """(x, y)에 너비 w인 상자를 그리고 안에 lines를 한 줄씩 적는다."""
        self.put(x, y, "┌" + "─" * (w - 2) + "┐")
        for i, s in enumerate(lines):
            assert dw(s) <= w - 4, s
            self.put(x, y + 1 + i, "│ " + s + " " * (w - 4 - dw(s)) + " │")
        self.put(x, y + 1 + len(lines), "└" + "─" * (w - 2) + "┘")

    def hline(self, x1, x2, y):
        """y줄의 x1부터 x2까지 가로선(─)을 긋는다."""
        for x in range(x1, x2 + 1):
            self.g[y][x] = "─"

    def vline(self, x, y1, y2):
        """x칸의 y1부터 y2까지 세로선(│)을 긋는다."""
        for y in range(y1, y2 + 1):
            self.g[y][x] = "│"

    def rows(self):
        """글자가 있는 마지막 줄까지의 격자 줄들을 돌려준다(아래 빈 줄은 뺌)."""
        last = max(i for i, r in enumerate(self.g) if any(c not in (" ", CONT) for c in r))
        return self.g[:last + 1]

    def save(self, base, title, subtitle):
        """격자를 base.txt(글자)와 base.pdf(글자마다 위치를 정한 SVG를 PDF로)로 저장한다. title·subtitle은 머리 제목."""
        rows = self.rows()
        txt = "\n".join("".join(c for c in r if c is not CONT).rstrip() for r in rows) + "\n"
        open(base + ".txt", "w").write(txt)
        CW, LH = 7.2, 15
        svg = []
        for yy, r in enumerate(rows):
            for xx, c in enumerate(r):
                if c in (" ", CONT):
                    continue
                cx = xx * CW + (CW if wide(c) else CW / 2)
                svg.append(f'<text x="{cx:.1f}" y="{(yy + 1) * LH:.1f}">{html.escape(c)}</text>')
        sw, sh = self.W * CW, (len(rows) + 1) * LH
        page = f"""<!doctype html><meta charset="utf-8"><title>{html.escape(title)}</title>
<style>@page {{ size: A4 landscape; margin: 10mm; }} html, body {{ background: #fff; }} body {{ margin: 0; font-family: 'Apple SD Gothic Neo', sans-serif; }}
h1 {{ font-size: 16px; margin: 0 0 6px; }} p {{ font-size: 10px; color: #555; margin: 0 0 8px; }}
svg {{ display: block; width: 100%; height: 172mm; }} text {{ font-family: Menlo, 'Apple SD Gothic Neo', monospace; font-size: 12px; text-anchor: middle; fill: #111; }}</style>
<h1>{html.escape(title)}</h1><p>{html.escape(subtitle)}</p>
<svg viewBox="0 0 {sw:.0f} {sh:.0f}" preserveAspectRatio="xMinYMin meet" xmlns="http://www.w3.org/2000/svg">{''.join(svg)}</svg>"""
        h = os.path.join(tempfile.mkdtemp(), "g.html"); open(h, "w").write(page)
        subprocess.run(["/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "--headless", "--disable-gpu",
                        "--no-pdf-header-footer", f"--user-data-dir={tempfile.mkdtemp()}", f"--print-to-pdf={base}.pdf", "file://" + h],
                       check=True, stderr=subprocess.DEVNULL, timeout=90)
        return txt
