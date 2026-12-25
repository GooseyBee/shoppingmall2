"""상품·전시 화면과 컬럼 위치 PDF. 실행: python3 docs/generator/product_screen_pdf.py 결과.pdf
화면은 캡처의 칸만 참고해 새로 그린 와이어프레임. 예시는 지어낸 값(상품 1번은 주문 예시의 레이어드 후드)."""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
import product_tables as M, common_tables as CM  # 코드 사전은 공통으로 옮겼지만(D175) 상품 화면의 코드 이름 설명에 함께 둠
from screen_pdf import Doc, PIC, fr, sec, shop
D = Doc("상품·전시 화면과 컬럼 위치", M.T + [t for t in CM.T if t["name"] != "holiday"], """
#product|상품 1번|2026-09-01 10:00|3
product_id|N|1|DB가 자동으로 붙임
product_code|S|T1|상품명 아래 품번
product_name|S|레이어드 후드|상품명
product_english_name|S|LAYERED HOODIE|영문 상품명
product_description|S|두 겹으로 보이는 후드|상품 설명
season_code|N|26FW|관리자가 고름. 분석용
sale_status_code|C|ON_SALE|판매중이면 구매 버튼이 켜짐
sale_start_at|N|2026-09-05 11:00|이 일시에 자동으로 판매중
sale_end_at|N|NULL|종료 예약이 없음
representative_display_group_id|C|12|경로의 대표 카테고리(후드)
max_purchase_quantity|C|10|수량 칸에서 넘지 못하게 함
notice_type_code|N|CLOTHING|어떤 고시 항목을 보일지 정함
manufacture_company_name|S|예시제조|고시의 제조사
importer_name|S|예시상사|고시의 수입자
manufacture_country_code|S|CN|고시의 제조국. 화면은 나라 이름
manufacture_year_month|S|202608|고시의 제조연월
washing_method_content|S|찬물 손세탁|고시의 세탁 방법
is_heeled_women_shoes|N|false|관리자 등록에서 고름. true면 고시에 굽높이 줄 필수
is_functional_product|N|false|관리자 등록에서 고름. true면 고시에 기능성 줄 필수
is_kc_certification_target|N|true|관리자 등록에서 고름. true면 고시에 인증 줄 필수
#product_variant|네이비 / S|2026-09-01 10:00>2026-11-25 11:10|3
product_variant_id|N|1|DB가 자동으로 붙임. 장바구니에 저장되는 값
product_id|N|1|product에서
color_code|S|NV|색상 버튼
size_code|S|S|사이즈 버튼
product_variant_code|N|T1NVS|상품코드+색상+사이즈로 자동
stock_quantity|C|12|창고에 있는 개수. 팔 수 있는 개수(창고−잡아 둔−묶인)가 0이면 품절
reserved_quantity|C|2|주문했지만 송장 전. 팔 수 있는 개수에서 뺌
held_quantity|C|1|검수 중 반품·불량. 팔 수 있는 개수에서 뺌
stock_alert_quantity|N|3|팔 수 있는 개수가 이하면 알림
is_variant_sale_stopped|S|true|사이즈 칸에 '판매중지'(품절과 다름), 고를 수 없음
#product_image|이미지 1번|2026-09-01 10:10|3
product_id|N|1|product에서
image_sequence|C|1|보이는 순서. 1번이 큰 사진
image_url|S|https://img.example.com/1/1.jpg|사진
color_code|C|NV|이 색을 고르면 보임
#product_price_history|지금 가격|2026-11-18 10:00|3
product_id|N|1|product에서
price_start_at|N|2026-11-20 00:00|이 기간의 가격을 보임
price_end_at|N|NULL|끝이 없으면 비어 있음
normal_price|S|79000|줄을 그은 정상가
discount_method_code|N|RATE|% 할인 또는 할인가
discount_rate|S|20|할인율. 판매가 63,200원은 계산
discount_price|N|NULL|할인가로 정할 때만
worker_id|N|3|가격을 정한 관리자
#product_measurement|S · 총장|2026-09-01 10:20|3
product_id|N|1|product에서
size_code|S|S|사이즈 표의 줄
measurement_part_code|S|TOTAL|사이즈 표의 칸. 화면은 '총장'
measurement_length|S|66.0|사이즈 표의 숫자(cm)
#product_material|겉감 · 면|2026-09-01 10:20|3
product_id|N|1|product에서
material_part_code|S|OUTER|소재의 부위. 화면은 '겉감'
fiber_code|S|CTN|섬유. 화면은 '면'
material_rate|S|100|비율(%)
#product_notice|인증|2026-09-01 10:20|3
product_id|N|1|product에서
notice_item_code|S|CERTIFICATION|고시 항목. 화면은 '인증'
notice_content|S|해당 없음|고시 내용
#product_link|후드 → 와이드 팬츠|2026-09-01 10:40|3
product_id|N|1|product에서(보고 있는 상품)
linked_product_id|S|4|함께 스타일링 칸의 상품
product_link_type_code|C|STYLING|칸 제목 '함께 스타일링'
link_sequence|C|1|칸 안의 순서(첫 번째)
#common_notice|1번(하나뿐)|2026-08-01 10:00|3
common_notice_id|N|1|항상 1
quality_warranty_standard_content|S|소비자분쟁해결기준에 따름|고시의 품질보증기준
as_manager_name|S|고객지원팀|고시의 A/S 책임자
as_phone_number|S|0200000000|고시의 A/S 전화
#display_group|후드|2026-08-01 10:00|3
display_group_id|N|12|DB가 자동으로 붙임
display_group_name|S|후드|메뉴 이름
display_type_code|C|CAT|카테고리 메뉴인지 기획전인지
parent_display_group_id|C|2|위의 큰 메뉴(상의)
display_start_at|N|NULL|기획전만
display_end_at|N|NULL|기획전만
sort_sequence|C|2|메뉴에서 보이는 순서
#display_product|후드의 첫 상품|2026-09-01 10:30|3
display_group_id|C|12|보고 있는 카테고리
product_id|C|1|목록의 상품
display_sequence|C|1|기본 정렬의 순서
#sale_status_history|상품 1번|2026-09-05 11:00|NULL
product_id|N|1|상태가 바뀐 상품
sale_status_changed_at|N|2026-09-05 11:00|바뀐 일시
previous_sale_status_code|N|READY|바뀌기 전. 처음이면 비어 있음
changed_sale_status_code|N|ON_SALE|바뀐 뒤
worker_id|N|NULL|관리자가 바꿨을 때만
#stock_change_history|주문 1번 송장 출력|2026-11-26 10:00|NULL
stock_change_id|N|21|DB가 자동으로 붙임
product_variant_id|N|1|재고가 바뀐 단품
stock_change_quantity|N|-1|창고 개수 ±
held_change_quantity|N|0|묶인 개수 ±
stock_change_reason_code|N|OUT|출고(송장 출력)
stock_changed_at|N|2026-11-26 10:00|바뀐 일시
order_id|N|1|주문 때문이면 그 주문
worker_id|N|NULL|관리자가 바꿨을 때만
#code_group|색상|2026-08-01 09:00|3
code_group_code|N|COLR|코드 묶음
code_group_name|N|색상|묶음의 이름
is_used|N|true|쓰지 않으면 false
#code|네이비|2026-08-01 09:00|3
code_group_code|N|COLR|속한 묶음
code|N|NV|다른 테이블에 저장되는 값
code_name|N|네이비|화면에 보이는 이름
sort_sequence|N|3|보이는 순서
is_used|N|true|쓰지 않으면 false
""")
h = D.hot
def detail(p):
    """상품 상세 화면 와이어프레임 HTML을 만든다(상품·단품·이미지·가격·실측·소재·고시 컬럼 핀)."""
    P, V, I, R, Q, A, N, C, K = (x + "." for x in ("product", "product_variant", "product_image", "product_price_history", "product_measurement", "product_material", "product_notice", "common_notice", "product_link"))
    g = f'{h(p, PIC, I + "image_url", I + "image_sequence", I + "color_code", cls="img")}<div class="ths">{PIC * 5}</div>'
    r = f'<div class="crumb">{h(p, "홈 › 상의 › 후드", P + "representative_display_group_id")}</div><div class="ttl">{h(p, "레이어드 후드", P + "product_name")}</div><div class="row2">{h(p, "LAYERED HOODIE", P + "product_english_name")} {h(p, "품번 T1", P + "product_code")}</div>'
    r += f'<div class="row2">{h(p, "<s>79,000원</s>", R + "normal_price")} <span class="big2">63,200원</span> {h(p, "20%", R + "discount_rate")}</div>'
    r += fr("색상", h(p, '<span class="opt on" style="margin:0">네이비</span>', V + "color_code") + '<span class="opt">그레이</span>') + fr("사이즈", h(p, '<span class="opt on" style="margin:0">S</span>', V + "size_code") + h(p, '<span class="opt out" style="margin:0">M 품절</span>', V + "stock_quantity", V + "reserved_quantity", V + "held_quantity") + h(p, '<span class="opt out" style="margin:0">L 판매중지</span>', V + "is_variant_sale_stopped"))
    r += fr("수량", h(p, '<span>−</span><span>1</span><span>＋</span>', P + "max_purchase_quantity", cls="step")) + '<div class="row2" style="justify-content:space-between"><b>총 상품금액</b><span class="big2">63,200원 (1개)</span></div>'
    r += f'<div class="row2">{h(p, "<span class=duo><span class=w>장바구니</span><span>바로구매</span></span>", P + "sale_status_code")}</div>'
    l = fr("설명", h(p, "두 겹으로 보이는 후드", P + "product_description")) + fr("소재", h(p, "겉감", A + "material_part_code") + h(p, "면", A + "fiber_code") + h(p, "100%", A + "material_rate"))
    l += f'<div class="fr" style="display:block"><label>실측 사이즈 (cm)</label><table style="margin-top:1.4mm"><tr><th></th><th>{h(p, "총장", Q + "measurement_part_code")}</th><th>어깨</th><th>가슴</th></tr><tr><td>{h(p, "S", Q + "size_code")}</td><td>{h(p, "66", Q + "measurement_length")}</td><td>54</td><td>58</td></tr><tr><td>M</td><td>68</td><td>56</td><td>60</td></tr></table></div>'
    l += fr(h(p, "함께 스타일링", K + "product_link_type_code"), h(p, "와이드 팬츠", K + "linked_product_id", K + "link_sequence") + " 니트 비니 · 데님 셔츠")
    rows = [("제조사", h(p, "예시제조", P + "manufacture_company_name")), ("수입자", h(p, "예시상사", P + "importer_name")), ("제조국", h(p, "중국", P + "manufacture_country_code")), ("제조연월", h(p, "2026년 8월", P + "manufacture_year_month")), ("세탁 방법", h(p, "찬물 손세탁", P + "washing_method_content")),
        (h(p, "인증", N + "notice_item_code"), h(p, "해당 없음", N + "notice_content")), ("품질보증기준", h(p, "소비자분쟁해결기준에 따름", C + "quality_warranty_standard_content")), ("A/S", h(p, "고객지원팀", C + "as_manager_name") + h(p, "02-0000-0000", C + "as_phone_number"))]
    n = "<table>" + "".join(f"<tr><th>{a}</th><td>{b}</td></tr>" for a, b in rows) + "</table>"
    return shop("상품 상세", "product/1", f'<div class="two eq"><div class="gal">{g}</div><div>{r}</div></div><div class="two eq"><div>{sec("상품 설명", l)}</div><div>{sec("상품정보 제공고시", n)}</div></div>')
def listing(p):
    """상품 목록 화면 와이어프레임 HTML을 만든다(카테고리 메뉴와 상품 칸, 전시그룹·전시상품 컬럼 핀)."""
    G, X = "display_group.", "display_product."
    m = [("아우터", "자켓", "집업", "코트"), ("상의", "티셔츠", "후드", "니트"), ("하의", "팬츠", "스커트", "데님"), ("기획전", "겨울 신상품", "아울렛", "&nbsp;")]
    def cell(x):
        """메뉴 글자 x를 칸 HTML로 바꾼다. '상의'와 '후드'에는 전시그룹 컬럼 핀을 붙인다."""
        if x == "상의": return f'<b>{h(p, x, G + "parent_display_group_id")}</b>'
        if x == "후드": return h(p, x, G + "display_group_name", G + "sort_sequence")
        return x
    menu = '<div class="menu">' + "".join("<div>" + "<br>".join((cell(x) if x == "상의" else f"<b>{x}</b>") if k == 0 else cell(x) for k, x in enumerate(c)) + "</div>" for c in m) + "</div>"
    it = [("레이어드 후드", 79000, 63200), ("집업 후드", 89000, 89000), ("기모 후드", 69000, 55200), ("크롭 후드", 59000, 59000), ("로고 후드", 75000, 75000), ("루즈핏 후드", 82000, 65600), ("베이직 후드", 49000, 49000), ("워싱 후드", 85000, 68000)]
    c = "".join(f'<div>{h(p, PIC, X + "product_id", X + "display_sequence", cls="img") if k == 0 else PIC}<div class="nm">{a}</div><div>{f"<s>{b:,}원</s> " if b != s else ""}<b>{s:,}원</b></div></div>' for k, (a, b, s) in enumerate(it))
    return shop("상품 목록", "category/12", f'<div class="pad"><div class="hint" style="margin-bottom:1mm">메뉴를 펼친 모습 {h(p, "카테고리 / 기획전", G + "display_type_code")}</div>{menu}<div class="row2" style="justify-content:space-between"><span class="ttl">{h(p, "상의 › 후드", X + "display_group_id")}</span><span class="sel" style="width:38mm">기본 정렬</span></div><div class="gridp">{c}</div><div class="note" style="margin-top:4mm">상품명·사진·가격은 product, product_image, product_price_history에서 읽음(1·2쪽). 목록은 진열순번이 기본 정렬이고 신상품·가격·인기순은 계산(PRD-07).</div></div>')
if __name__ == "__main__":
    D.save(sys.argv[1], [(["product", "product_variant"], detail), (["product_image", "product_price_history", "product_link"], detail), (["product_measurement", "product_material", "product_notice", "common_notice"], detail), (["display_group", "display_product"], listing),
        (["sale_status_history", "stock_change_history", "code_group", "code"], None)], '화면에 나오지 않고 시스템이 자동으로 남기거나 관리자가 넣는 테이블. 코드 이름(네이비, 면 등)은 code에서 읽어 화면에 보임. <b>관리자 화면은 캡처가 없어 그리지 않음</b>')
