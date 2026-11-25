"""고객 설계방법 정리 자료(19장)를 만들어 Keynote 파일(.key)로 저장한다.

실행: python customer_methods_deck.py <만들 pptx 경로> [만들 key 경로]   (python-pptx 필요)
key 경로를 주면 Keynote로 열어 저장한다. 발표자 노트는 쓰지 않는다(Keynote가 노트가 든 python-pptx 파일을 열지 못함).
key 파일이 이미 있으면 멈춘다. Keynote에서는 이 문서 하나만 다루고 닫지 않는다.
한 번 만든 docs/설계방법 정리노트 KEYNOTE/고객_설계방법.key 는 사용자가 직접 고치는 원본이므로 이 스크립트로 덮어쓰지 않는다.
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
REC_BG, SOFT, WHITE = RGBColor(0xFF, 0xF4, 0xD6), RGBColor(0xF5, 0xF7, 0xF9), RGBColor(0xFF, 0xFF, 0xFF)

# 주제: name, q(질문=제목), methods[(방법, 모습, 장점, 단점)], rec(추천 방법 번호들, 1부터), rec_text,
#       ex(예시 제목, 머리글, 줄), chosen(이미 정한 것), basis(근거), notes(오른쪽 설명)
TOPICS = [
    dict(name="회원·비회원", q="회원과 비회원을 어떻게 나눌까?",
         methods=[("회원만 저장", "비회원 구매를 받지 않음", "구조가 가장 단순", "비회원 주문 불가"),
                  ("한 테이블 + 구분", "고객 테이블에 회원/비회원 구분 칸", "고객을 한 곳에서 조회", "비회원은 아이디·비밀번호가 빈칸"),
                  ("공통 + 회원·비회원", "고객 공통 테이블, 종류별 테이블", "빈칸이 적고 종류가 분명", "조회할 때 연결이 필요"),
                  ("비회원은 주문에만", "주문서에 이름·연락처를 저장", "회원 테이블이 깨끗함", "비회원의 여러 주문을 묶기 어려움")],
         rec=[4], rec_text="비회원은 주문에만 저장",
         ex=("비회원 주문을 주문에 저장한 모습", ["주문", "회원", "주문자"], [["1001", "1", "김하늘"], ["1002", "(없음)", "박바다"]]),
         chosen="비회원 주문 가능", basis="D2",
         notes="기준: 비회원을 관리할 고객으로 보는지, 주문 한 건의 정보로 보는지\n주의: 비회원 주문 조회(주문번호+비밀번호)와, 가입한 뒤 예전 주문을 연결할지도 정한다"),
    dict(name="고객 유형", q="개인 고객과 법인 고객을 어떻게 담을까?",
         methods=[("하나로 통합", "고객 테이블 + 유형 칸", "조회가 쉬움", "사업자번호 등 빈칸이 생김"),
                  ("유형별 분리", "개인 테이블, 법인 테이블", "빈칸 없음", "공통 칸 반복, 전체 조회가 번거로움"),
                  ("공통 + 유형별", "고객 공통 + 개인 상세 + 법인 상세", "중복과 빈칸이 모두 적음", "테이블이 늘고 연결이 필요")],
         rec=[1], rec_text="하나로 통합 (개인만 받으면 유형 칸도 불필요)",
         ex=("하나로 통합한 모습", ["고객", "이름", "유형"], [["1", "김하늘", "개인"], ["2", "하늘상사", "법인"]]),
         chosen="", basis="",
         notes="기준: 유형마다 다른 칸이 많은지, 전체를 함께 조회하는 일이 많은지\n용어: 일반화·특수화, 슈퍼타입·서브타입이라고도 한다"),
    dict(name="식별자", q="회원 한 명을 무엇으로 구별할까?",
         methods=[("로그인 아이디", "아이디가 기본키", "따로 번호가 필요 없음", "아이디를 바꾸면 참조를 모두 수정"),
                  ("이메일·휴대전화", "연락처가 기본키", "손님이 기억하기 쉬움", "바뀌고, 번호는 재사용될 수 있음"),
                  ("자동 번호", "1, 2, 3… + 아이디는 중복 금지", "짧고 바뀌지 않음", "밖에 보이면 회원 수를 짐작 가능"),
                  ("UUID", "겹치지 않는 긴 문자열", "추측하기 어려움", "길어서 저장·조회가 무거움")],
         rec=[3], rec_text="자동 번호 + 아이디 중복 금지",
         ex=("자동 번호를 쓴 회원", ["번호", "아이디", "이름"], [["1", "haneul", "김하늘"], ["2", "bada", "박바다"]]),
         chosen="", basis="",
         notes="기준: 유일하고, 바뀌지 않고, 비지 않고, 짧아야 한다\n주의: 고객에게 보여 줄 회원번호는 내부 번호와 따로 둘 수 있다\n용어: 본질=업무에 있던 값, 인조=시스템이 만든 값"),
    dict(name="로그인 수단", q="아이디·소셜 로그인을 어떻게 담을까?",
         methods=[("회원 테이블의 칸", "아이디, 비밀번호 칸", "단순함", "소셜 로그인을 담을 곳이 없음"),
                  ("수단마다 칸", "카카오ID, 네이버ID 칸", "조회가 쉬움", "수단이 늘 때마다 칸 추가"),
                  ("로그인 수단 테이블", "회원 1 : 수단 여러 줄", "수단을 자유롭게 추가", "로그인할 때 연결이 필요"),
                  ("인증 서비스에 맡김", "외부 서비스의 회원 번호만 저장", "비밀번호를 직접 다루지 않음", "외부 서비스에 의존")],
         rec=[3], rec_text="로그인 수단 테이블",
         ex=("회원 한 명의 로그인 수단", ["회원", "수단", "로그인 값"], [["1", "아이디", "haneul"], ["1", "카카오", "kakao-901"]]),
         chosen="", basis="",
         notes="기준: 소셜 로그인을 쓰는지, 한 회원이 여러 수단을 쓰는지\n주의: 아이디 로그인만이면 회원 칸으로 충분. 마지막 수단을 끊으면 로그인할 수 없다"),
    dict(name="주소", q="주소와 배송지를 어디에 둘까?",
         methods=[("회원 테이블의 칸", "우편번호, 기본, 나머지 주소", "단순함", "주소를 하나만 저장"),
                  ("주소1·2·3 칸", "주소 칸을 여러 벌", "연결이 필요 없음", "개수가 고정되고 빈칸이 많음"),
                  ("배송지 테이블", "회원 1 : 배송지 여러 줄", "개수 제한 없음", "기본 배송지 관리가 필요"),
                  ("주문에 복사", "주문할 때 주소를 저장", "나중에 바꿔도 주문은 그대로", "같은 주소가 반복 저장됨")],
         rec=[3, 4], rec_text="배송지 테이블 + 주문에 복사",
         ex=("회원 한 명의 배송지", ["회원", "별칭", "기본"], [["1", "집", "예"], ["1", "회사", "아니오"]]),
         chosen="주소는 우편번호·기본·나머지로 나눠 저장", basis="Q5",
         notes="기준: 배송지를 여러 개 쓰는지\n주의: 주문이 배송지를 가리키기만 하면, 배송지를 고칠 때 예전 주문의 주소도 바뀐다"),
    dict(name="연락처", q="휴대전화와 이메일을 어디에 둘까?",
         methods=[("회원 칸(한 칸)", "01012345678", "검색·중복 검사가 쉬움", "화면에서 나눠 보여 줘야 함"),
                  ("회원 칸(나눈 칸)", "010 / 1234 / 5678", "입력 화면과 같음", "검색할 때 합쳐야 함"),
                  ("연락처 테이블", "회원 1 : 연락처 여러 줄", "집·회사 등 개수 제한 없음", "대표 연락처 관리가 필요")],
         rec=[1], rec_text="한 칸 (검색·본인 확인이 쉬움). Q5와 다르므로 다시 확인",
         ex=("한 칸으로 저장한 모습", ["회원", "휴대전화"], [["1", "01012345678"], ["2", "01087654321"]]),
         chosen="휴대전화는 나눠서 저장", basis="Q5",
         notes="기준: 검색과 중복 검사를 자주 하는지\n주의: Q5의 '나눠서'와 추천이 달라 다시 정한다. 휴대전화 번호는 주인이 바뀔 수 있다"),
    dict(name="회원 등급", q="회원 등급을 어떻게 관리할까?",
         methods=[("회원 테이블의 칸", "등급 이름을 직접 저장", "단순함", "등급 이름·혜택을 바꾸기 어려움"),
                  ("등급 테이블 참조", "등급 테이블 + 회원의 등급 번호", "이름·혜택을 한 곳에서 수정", "예전 등급을 알 수 없음"),
                  ("등급 이력", "회원, 등급, 시작~종료", "그때의 등급을 확인", "현재 등급을 찾는 조회가 필요"),
                  ("매번 계산", "최근 구매액으로 계산", "저장할 값이 없음", "느리고 수동 조정이 어려움")],
         rec=[2, 3], rec_text="등급 테이블 + 등급 이력",
         ex=("등급 이력", ["회원", "등급", "시작일"], [["1", "일반", "2026-01-01"], ["1", "VIP", "2026-07-01"]]),
         chosen="가입할 때 회원 등급을 저장", basis="Q5",
         notes="기준: 예전 등급을 확인하는지, 관리자가 직접 바꾸는지\n주의: 등급 기준(기간·금액)은 등급 테이블에 둔다. 주문 때의 등급 할인은 주문에 남긴다"),
    dict(name="회원 상태", q="정상·휴면·정지·탈퇴를 어떻게 표시할까?",
         methods=[("상태 칸 하나", "정상 / 휴면 / 정지 / 탈퇴", "한 번에 한 상태만 가짐", "언제 바뀌었는지 모름"),
                  ("여부 칸 여러 개", "휴면 여부, 정지 여부…", "상태를 함께 표시", "서로 모순된 값이 생김"),
                  ("상태 이력", "바뀐 일시와 전후 상태", "변경 과정을 추적", "기록이 계속 쌓임"),
                  ("별도 테이블로 분리", "휴면·탈퇴 회원을 옮김", "개인정보를 따로 보호", "옮기고 되돌리는 처리가 필요")],
         rec=[1, 3], rec_text="상태 칸 + 상태 이력",
         ex=("상태 이력", ["회원", "이전", "이후"], [["1", "정상", "정지"], ["1", "정지", "정상"]]),
         chosen="가입할 때 회원 상태를 저장", basis="Q5",
         notes="기준: 상태가 동시에 둘일 수 있는지, 바뀐 이유가 필요한지\n주의: 휴면을 둘지는 정책으로 정한다(휴면 분리 의무는 2023년 폐지, 운영 전 법 확인)"),
    dict(name="탈퇴 처리", q="탈퇴한 회원의 데이터를 어떻게 할까?",
         methods=[("행 삭제", "회원 줄을 삭제", "개인정보가 남지 않음", "주문과 연결이 끊김"),
                  ("탈퇴 표시", "상태만 탈퇴로 변경", "되돌리기 쉬움", "개인정보가 계속 남음"),
                  ("익명화", "이름·연락처를 지우고 번호만 유지", "주문 통계가 유지됨", "본인을 다시 확인할 수 없음"),
                  ("법정 보존분 분리", "보존할 주문·결제 기록만 따로", "보존 의무를 지킴", "기간이 지난 뒤 파기 처리가 필요")],
         rec=[3, 4], rec_text="익명화 + 법정 보존분 분리",
         ex=("익명화한 회원", ["회원", "이름", "상태"], [["1", "(삭제됨)", "탈퇴"], ["2", "박바다", "정상"]]),
         chosen="", basis="",
         notes="기준: 주문 기록을 남겨야 하는지\n주의: 계약·결제 기록 5년, 분쟁 기록 3년 보존(운영 전 법 확인). 재가입 제한에 쓸 최소 정보와 남은 적립금도 정한다"),
    dict(name="변경 이력", q="회원 정보가 바뀐 기록을 남길까?",
         methods=[("안 남김", "새 값으로 덮어씀", "가장 단순", "예전 값을 알 수 없음"),
                  ("점 이력", "바뀐 일시 + 값", "바뀐 시점이 분명", "특정 날짜의 값을 찾기 번거로움"),
                  ("선분 이력", "시작~종료 + 값", "그날의 값을 바로 찾음", "기간이 겹치지 않게 관리"),
                  ("변경 로그", "항목, 이전 값, 이후 값", "모든 항목을 한 테이블에", "값의 형식을 검사하기 어려움")],
         rec=[4], rec_text="중요한 항목만 변경 로그",
         ex=("변경 로그", ["회원", "항목", "변경일"], [["1", "휴대전화", "2026-03-02"], ["1", "이메일", "2026-08-11"]]),
         chosen="", basis="",
         notes="기준: 전체/일부, 점/선분, 현재 값 포함 여부를 고른다\n주의: 이전 전화번호도 개인정보다. 비밀번호 값은 로그에 남기지 않는다"),
    dict(name="약관 동의", q="약관 동의를 어떻게 남길까?",
         methods=[("회원 테이블의 칸", "동의 여부 칸 4개", "단순함", "약관이 늘면 칸 추가, 일시를 따로 둬야 함"),
                  ("동의 테이블", "회원, 약관 종류, 동의 일시", "약관을 자유롭게 추가", "어떤 내용에 동의했는지 모름"),
                  ("약관 버전 + 동의 이력", "약관 버전을 저장하고 동의·철회를 기록", "동의한 내용을 증명", "테이블이 늘어남")],
         rec=[3], rec_text="약관 버전 + 동의 이력",
         ex=("동의 이력", ["회원", "약관", "동의"], [["1", "이용약관 v2", "예"], ["1", "SMS 수신 v1", "철회"]]),
         chosen="동의와 동의 일시를 저장", basis="Q5",
         notes="기준: 어느 버전에 동의했는지 증명해야 하는지\n주의: 철회할 때 동의 줄을 지우면 증거가 사라진다. 14세 미만은 막거나 법정대리인 동의를 받는다(운영 전 법 확인)"),
    dict(name="개인정보 보호", q="개인정보를 어떻게 지킬까?",
         methods=[("한 테이블", "회원 정보를 모두 함께", "단순하고 빠름", "한 번에 모두 유출될 위험"),
                  ("개인정보 분리", "로그인 정보와 개인정보를 다른 테이블", "권한을 다르게 줄 수 있음", "연결이 필요"),
                  ("컬럼 암호화", "전화번호 등을 암호화해 저장", "유출돼도 바로 읽지 못함", "검색이 어렵고 키 관리가 필요")],
         rec=[3], rec_text="필요한 칸만 암호화, 비밀번호는 해시",
         ex=("암호화한 모습", ["회원", "휴대전화", "비밀번호"], [["1", "x8Fa…(암호화)", "$2b$…(해시)"], ["2", "q1Lz…(암호화)", "$2b$…(해시)"]]),
         chosen="", basis="",
         notes="기준: 유출됐을 때 피해가 큰 칸인지, 검색해야 하는지\n주의: 암호화는 되돌릴 수 있고 해시는 되돌릴 수 없다. 비밀번호는 해시로 저장한다"),
    dict(name="본인확인", q="같은 사람이 또 가입하는 것을 어떻게 막을까?",
         methods=[("안 함", "아이디 중복만 검사", "가입이 쉬움", "한 사람이 여러 번 가입"),
                  ("휴대전화·이메일 인증", "인증번호 확인, 중복 금지", "가입이 간단함", "번호가 바뀌거나 여러 개일 수 있음"),
                  ("본인인증값 저장", "인증기관이 준 CI·DI 저장", "같은 사람인지 확실함", "비용이 들고 절차가 늘어남")],
         rec=[2], rec_text="휴대전화 인증",
         ex=("인증한 회원", ["회원", "휴대전화", "인증일"], [["1", "01012345678", "2026-01-05"], ["2", "01087654321", "2026-02-11"]]),
         chosen="", basis="",
         notes="기준: 첫 구매 쿠폰을 여러 번 받는 것을 얼마나 막아야 하는지\n용어: CI=여러 사이트에서 같은 값, DI=사이트마다 다른 값\n주의: 성인 확인이 필요하면 본인인증을 쓴다"),
    dict(name="비밀번호 관리", q="비밀번호와 찾기 정보를 어떻게 관리할까?",
         methods=[("회원 테이블의 칸", "비밀번호, 질문, 답변 칸", "단순함", "회원을 조회할 때 함께 노출 위험"),
                  ("보안 테이블 분리", "비밀번호, 실패 횟수, 잠금", "접근 권한을 나눌 수 있음", "연결이 필요"),
                  ("이전 비밀번호 이력", "예전 해시를 여러 줄 저장", "재사용을 막음", "보호할 정보가 늘어남"),
                  ("질문 대신 인증 링크", "찾을 때 일회용 링크 발송", "질문·답변을 저장하지 않음", "메일·문자 발송이 필요")],
         rec=[2, 4], rec_text="보안 테이블 분리 + 인증 링크",
         ex=("보안 테이블", ["회원", "실패", "잠금"], [["1", "0", "아니오"], ["2", "5", "예"]]),
         chosen="비밀번호 확인 칸은 저장 안 함", basis="Q5",
         notes="기준: 소셜 로그인만 쓰는 회원도 있는지(비밀번호가 없음)\n주의: 질문 답변도 비밀번호처럼 보호한다. 현행 가입 화면에는 질문·답변이 있으므로 없앨지 정한다"),
    dict(name="부가정보", q="성별·생년월일 같은 정보를 어디에 둘까?",
         methods=[("회원 테이블의 칸", "성별, 생년월일 칸", "단순하고 조회가 쉬움", "선택 정보라 빈칸이 많음"),
                  ("프로필 테이블", "회원과 1:1로 따로", "회원 테이블이 가벼움", "연결이 필요"),
                  ("속성을 줄로(EAV)", "회원, 속성 이름, 값", "항목을 자유롭게 추가", "값 검사와 조회가 어려움"),
                  ("JSON 칸", "한 칸에 여러 항목", "구조를 바꾸기 쉬움", "규칙을 강제하기 어려움")],
         rec=[1], rec_text="회원 테이블의 칸 (항목이 2개뿐)",
         ex=("칸으로 저장한 모습", ["회원", "성별", "생년월일"], [["1", "여", "2001-04-09"], ["2", "(없음)", "(없음)"]]),
         chosen="", basis="",
         notes="기준: 항목이 몇 개인지, 자주 늘어나는지\n주의: 나이는 저장하지 않고 생년월일로 계산한다. 쓰지 않을 개인정보는 받지 않는다"),
    dict(name="로그인 기록", q="로그인한 기록을 얼마나 남길까?",
         methods=[("마지막 일시만", "회원 칸 하나", "단순함", "이상한 접속을 추적할 수 없음"),
                  ("로그인 이력 테이블", "일시, IP, 성공 여부", "추적과 실패 횟수 확인", "줄이 빠르게 쌓임"),
                  ("외부 로그", "DB 밖에 저장", "DB가 가벼움", "회원과 함께 조회하기 어려움")],
         rec=[1, 2], rec_text="마지막 일시 + 로그인 이력",
         ex=("로그인 이력", ["회원", "일시", "결과"], [["1", "11-24 09:10", "성공"], ["2", "11-24 09:12", "실패"]]),
         chosen="", basis="",
         notes="기준: 도용을 조사해야 하는지, 회원에게 접속 기록을 보여 주는지\n주의: 보관 기간을 정해 지운다(운영 전 법 확인). IP도 개인정보로 다룬다"),
    dict(name="회원과 관리자", q="회원과 관리자를 같은 테이블에 둘까?",
         methods=[("한 테이블 + 구분", "회원에 관리자 여부 칸", "로그인을 한 곳에서 처리", "실수로 권한이 새기 쉬움"),
                  ("따로", "회원 테이블, 관리자 테이블", "권한과 보안이 분명", "로그인 처리가 둘"),
                  ("공통 계정 + 역할", "계정, 역할, 계정별 역할", "역할을 여러 개 가짐", "테이블이 늘어남")],
         rec=[2], rec_text="따로 (손님 사이트와 관리자 사이트가 다름)",
         ex=("관리자 테이블", ["관리자", "이름", "역할"], [["1", "이사장", "전체"], ["2", "정담당", "상품"]]),
         chosen="", basis="",
         notes="기준: 관리자도 손님으로 구매하는지, 역할이 얼마나 나뉘는지\n주의: created_by·updated_by가 회원과 관리자 중 누구를 가리킬지 함께 정한다(시스템 컬럼)"),
]

# 고르는 순서(단계 이름, 주제). 슬라이드 순서와 번호도 이 순서를 따른다.
STAGES = [("1 누구인가", ["회원·비회원", "고객 유형", "회원과 관리자"]),
          ("2 무엇으로 구별", ["식별자", "로그인 수단", "본인확인", "비밀번호 관리"]),
          ("3 붙는 정보", ["주소", "연락처", "부가정보", "회원 등급"]),
          ("4 시간에 따라", ["회원 상태", "탈퇴 처리", "변경 이력", "로그인 기록"]),
          ("5 법과 보호", ["약관 동의", "개인정보 보호"])]
TOPICS = [next(t for t in TOPICS if t["name"] == n) for _, names in STAGES for n in names]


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


def build(path, area, topics, stages, appendix, headline=None, rec_head="추천 (확정 전)"):
    """area=영역 이름, appendix=(제목, 칸 너비, 줄들, 아래 글)"""
    prs = Presentation()
    prs.slide_width, prs.slide_height = Inches(13.333), Inches(7.5)
    new = lambda: prs.slides.add_slide(prs.slide_layouts[6])

    s = new()
    header(s, f"{area} 설계방법 · 한눈에 보기", headline or f"{area}은 {len(topics)}가지 주제를 위에서부터 차례로 고른다")
    rows, n = [], 0
    for stage, names in stages:
        for k, name in enumerate(names):
            t, n = topics[n], n + 1
            rows.append([stage if k == 0 else "", str(n), name, t["rec_text"].split(" (")[0], t["basis"] or "미정"])
    head = ["순서", "#", "주제", rec_head, "정한 것"]
    cut = 0  # 왼쪽 표는 단계를 자르지 않고 11줄까지
    for _, names in stages:
        if cut + len(names) > 11:
            break
        cut += len(names)
    for k, part in enumerate((rows[:cut], rows[cut:])):
        table(s, 0.6 + k * 6.15, 1.6, [1.4, 0.45, 1.35, 2.1, 0.7], [head] + part, 12, 0.4)
    text(s, 0.6, 6.7, 12, 0.4, "'정한 것'의 D·Q 번호는 설계 기록의 번호. 일부만 정한 주제도 있으므로 각 장에서 확인", 12, False, MUTED)

    for n, t in enumerate(topics, 1):
        s = new()
        header(s, f"{t.get('tag', '')}{n}. {t['name']}", t["q"])
        rows = [["방법", "모습", "장점", "단점"]]
        for i, m in enumerate(t["methods"], 1):
            rows.append([("추천 · " if i in t["rec"] else "") + m[0], *m[1:]])
        table(s, 0.6, 1.65, [1.9, 2.3, 2.0, 2.2], rows, 13, min(0.95, 3.8 / len(t["methods"])), t["rec"])
        title, head, body = t["ex"]
        text(s, 9.3, 1.6, 3.5, 0.4, "예) " + title, 13, True, ACCENT)
        w = 3.45 / len(head)
        table(s, 9.35, 2.05, [w] * len(head), [head] + body, 12, 0.5)
        text(s, 9.3, 3.6 + 0.5 * max(0, len(body) - 2), 3.5, 1.25, t["notes"], 12)
        memo = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(9.35), Inches(5.4), Inches(3.45), Inches(0.65))
        memo.fill.solid()
        memo.fill.fore_color.rgb = WHITE
        memo.line.color.rgb = LINE
        memo.shadow.inherit = False
        text(s, 9.35, 5.4, 1, 0.3, "메모", 10, True, MUTED)
        bottom(s, "정한 것", t["chosen"] or "미정", 0.6, 4.4, ACCENT_BG)
        bottom(s, "추천", t["rec_text"], 5.15, 5.6, REC_BG)
        bottom(s, "근거", t["basis"] or "-", 10.9, 1.9, SOFT)

    title, widths, rows, foot = appendix
    s = new()
    header(s, "부록", title)
    table(s, 0.6, 1.7, widths, rows, 15, 0.8)
    text(s, 0.6, 6.2, 12, 0.8, foot, 16, True)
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
    osa(f'''{app}
set d to first document whose name is "{name}"
save d in POSIX file "{key}"
end tell''')


APPENDIX = ("관심 정보: 좋아요·위시리스트·재입고 알림", [2.0, 2.9, 3.6, 3.6],
            [["기능", "담는 값", "이미 정한 규칙", "설계방법"],
             ["좋아요", "회원 + 상품", "회원만, 다시 누르면 취소 (D5)", "기능별 테이블 / 한 테이블 + 종류"],
             ["위시리스트", "회원 + 상품", "회원만, 상품 단위 (D5)", "기능별 테이블 / 한 테이블 + 종류"],
             ["재입고 알림", "회원 + 단품", "회원만 (D17)", "대상이 단품이므로 따로 두기"]],
            "추천: 기능별 테이블. 담는 대상과 규칙이 달라서 한 테이블로 합치면 빈칸과 예외가 생긴다.")


def main(area, topics, stages, appendix, headline=None, rec_head="추천 (확정 전)"):
    if len(sys.argv) not in (2, 3) or any(os.path.exists(a) for a in sys.argv[1:]):
        sys.exit("아직 없는 pptx 경로(와 key 경로)를 지정하세요. 이미 있는 파일은 덮어쓰지 않습니다.")
    print(build(sys.argv[1], area, topics, stages, appendix, headline, rec_head), "slides")
    if len(sys.argv) == 3:
        to_key(sys.argv[1], sys.argv[2])
        print("saved", sys.argv[2])


if __name__ == "__main__":
    main("고객", TOPICS, STAGES, APPENDIX)
