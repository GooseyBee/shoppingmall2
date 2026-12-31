"""7. 물리 모델링 — 모든 영역이 함께 쓰는 공통 테이블(코드 사전)을 xlsx로 만들고 Numbers로 바꿈.
실행: python3 docs/generator/common_tables.py  → docs/design/tables/공통_테이블.numbers
상품 설계 때 만든 코드 사전(D45)을 공통으로 옮김(D175). 초기 데이터는 code_data.py
"""
from table_builder import SYS, build

T = []
def table(name, kor, ent, desc, cols, checks, idx):
    """테이블 하나를 목록 T에 더한다. 컬럼 끝에 시스템 컬럼(SYS)을 붙이고, 무결성 조건·인덱스도 함께 담는다."""
    T.append(dict(name=name, kor=kor, ent=ent, desc=desc, cols=cols + SYS, checks=checks, idx=idx))

table("code_group", "코드그룹", "코드 사전", "핵심(유형·분류).\n코드를 종류별로 묶는 이름표(예: SALE_STAT 판매상태, COLR 색상).\n상품·고객·주문 등 모든 영역이 함께 쓴다.\n생김: 관리자가 미리 등록할 때.\n쓰지 않으면 지우지 않고 사용여부를 끈다.\n코드가 있는 그룹은 삭제 거부(D45)", [
    ("코드그룹코드", "code_group_code", "PK", "Y", "코드", "", "", "코드 그룹을 식별하는 코드(예: SALE_STAT, COLR, SIZE)"),
    ("코드그룹명", "code_group_name", "", "Y", "명", "", "", "코드 그룹의 한글 이름(예: 판매상태, 색상, 사이즈)"),
    ("사용여부", "is_used", "", "Y", "여부", "true", "", "코드 그룹 사용 여부. 더 이상 쓰지 않는 그룹은 삭제하지 않고 false로 변경한다"),
], [], [])

table("code", "코드", "코드 사전", "핵심(유형·분류).\n화면에서 고르는 값과 이름(예: ON_SALE 판매중, BK 블랙, M).\n코드그룹 안에 1줄씩 있고 이름도 겹치지 않는다.\n다른 테이블의 코드 컬럼은 여기 등록된 값만 쓰며 앱이 검사한다.\n생김: 관리자가 미리 등록할 때.\n이미 쓴 코드는 지우지 않고 사용여부를 꺼서 선택 목록에서 숨긴다(D45)", [
    ("코드그룹코드", "code_group_code", "PK,FK", "Y", "코드", "", "code_group.code_group_code", "코드가 속한 코드 그룹"),
    ("코드", "code", "PK", "Y", "코드", "", "", "그룹 안에서 값을 식별하는 코드(예: ON_SALE, BK, M)"),
    ("코드명", "code_name", "", "Y", "명", "", "", "화면에 표시되는 코드 이름(예: 판매중, 블랙). 그룹 안에서 중복될 수 없다"),
    ("정렬순번", "sort_sequence", "", "Y", "순번", "0", "", "그룹 안에서 코드가 표시되는 순서(예: S < M < L)"),
    ("사용여부", "is_used", "", "Y", "여부", "true", "", "코드 사용 여부. 이미 쓰인 코드는 삭제하지 않고 false로 변경해 선택 목록에서만 숨긴다"),
], [("UK", "code_group_code, code_name", "같은 그룹 안에서 코드 이름 중복 불가"),
    ("삭제", "code_group_code", "코드가 있는 그룹은 삭제 거부(RESTRICT)")], [])

table("holiday", "휴일", "휴일", "핵심(업무규칙, 공통).\n공휴일·대체공휴일·회사 휴무. 토·일은 넣지 않고 계산으로 뺀다.\n출고 3영업일(DLV-01), 환불 3영업일(RFD-08)을 셀 때 결제·주문·배송이 함께 쓴다.\n관리자가 해마다 미리 등록한다(D193)", [
    ("휴일일자", "holiday_date", "PK", "Y", "일자", "", "", "쉬는 날짜"),
    ("휴일명", "holiday_name", "", "Y", "명", "", "", "쉬는 날 이름(예: 설날)"),
    ("휴일유형코드", "holiday_type_code", "", "Y", "코드", "", "code(HOLIDAY_TYPE)", "PUBLIC 공휴일, SUBSTITUTE 대체공휴일, COMPANY 회사 휴무"),
], [("PK", "holiday_date", "201. 날짜 중복 금지(식별자)"), ("CHECK", "holiday_name", "201. 빈 글자 금지"), ("규칙", "채우기", "277. 관리자가 매년 12월에 다음 해 공휴일·대체공휴일·회사 휴무를 넣음. 2주 뒤의 해에 휴일이 하나도 없으면 관리자 화면에 안내(애플리케이션, D299)")], [])

if __name__ == "__main__":
    build(T, "공통_테이블")
