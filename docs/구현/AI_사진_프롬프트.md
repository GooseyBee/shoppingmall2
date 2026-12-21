# AI 사진·영상 만들기 프롬프트 (2026-12-21)

사용자 요청: "앤더슨벨과 비슷하게 디자인해줘. 사진이나 동영상도 만들어줘" → 사진은 "AI".
이 작업 환경에는 그림·영상을 만드는 AI 도구가 없으므로, 사용자가 쓰는 AI 도구(예: ChatGPT 이미지, Gemini, Midjourney / 영상은 Sora, Veo 등)에 아래 문장을 넣어 만듭니다.

- 앤더슨벨의 사진을 따라 하지 않습니다(CLAUDE.md: 로고·사진·문구는 베끼지 않음). 아래는 일반적인 패션 화보 문장입니다.
- 로고·글자가 옷에 찍히지 않게 `no logo, no text`를 넣었습니다. AI가 실제 브랜드 로고를 그리면 쓰지 않습니다.
- 사람은 AI가 지어낸 인물입니다. 실제 연예인·모델 이름을 넣지 않습니다.

## 저장 방법
- 폴더: `backend/src/main/resources/static/shop/img/`
- 이름: 상품 코드 + 순서. 예: `T1_1.jpg`(모델 착용), `T1_2.jpg`(옷만)
- 크기: 상품 사진은 세로 4:5(예: 1200×1500), 첫 화면은 가로 16:9(예: 1920×1080)
- 첫 화면 영상: `hero.mp4`(6~8초, 소리 없음, 처음과 끝이 이어지게)

## 공통 꼬리 문장 (모든 사진 끝에 붙임)
`editorial fashion photography, natural soft daylight, muted earthy color grading, 35mm film look, high detail fabric texture, no logo, no text, no watermark`

## 상품 사진 (상품마다 2장)

| 파일 | 상품 | 프롬프트 |
|---|---|---|
| T1_1 | 레이어드 후드(네이비) | A young East Asian man standing in a misty birch forest in late autumn, wearing a navy heavyweight cotton hoodie layered over a longer white t-shirt, dark trousers, hands in pockets, full body, 4:5 vertical |
| T1_2 | 레이어드 후드(네이비) | A navy heavyweight cotton hoodie hanging on a simple wooden hanger against a pale grey concrete wall, front view, soft shadow, 4:5 vertical |
| T2_1 | 소프트 자켓(그레이) | A young woman with short hair standing in front of an old white apartment building, wearing a soft light grey nylon jacket, relaxed fit, wide trousers, three-quarter body, 4:5 vertical |
| T2_2 | 소프트 자켓(그레이) | A light grey soft nylon jacket hanging from a thin steel chain in a studio with a blurred silver gradient background, front view, 4:5 vertical |
| T3_1 | 데님 팬츠(블랙) | A young man walking on a quiet city crosswalk in the morning, wearing straight-fit black denim jeans and a plain white shirt, full body focused on the jeans, 4:5 vertical |
| T3_2 | 데님 팬츠(블랙) | Straight-fit black denim jeans folded neatly on a white linen sheet, top-down view, 4:5 vertical |
| T4_1 | 볼캡(블랙) | Close portrait of a young woman wearing a plain black six-panel cotton baseball cap, short brim, standing near a window with soft light, chest up, 4:5 vertical |
| T4_2 | 볼캡(블랙) | A plain black six-panel baseball cap placed on a light oak wooden table, three-quarter view, 4:5 vertical |
| T5_1 | 플리스 아노락(핑크) | A young man on a windy grassy hill in early winter, wearing a dusty pink fleece half-zip anorak and black pants, full body, 4:5 vertical |
| T5_2 | 플리스 아노락(핑크) | A dusty pink fleece half-zip anorak laid flat on an off-white paper background, top-down view, 4:5 vertical |
| T6_1 | 니트(아이보리) | A young woman sitting on a wooden chair in a sunlit room, wearing an ivory chunky crew-neck wool knit sweater, relaxed fit, three-quarter body, 4:5 vertical |
| T6_2 | 니트(블랙) | A black crew-neck wool knit sweater folded inside an open red gift box with white tissue paper, top-down view, 4:5 vertical |
| T7_1 | 울 코트(블랙) | A tall young man walking along a foggy riverside in winter, wearing a black single-breasted wool coat above the knee, dark trousers, full body, 4:5 vertical |
| T7_2 | 울 코트(블랙) | A black single-breasted wool coat on a wooden hanger hooked on a white door, front view, soft window light, 4:5 vertical |
| T8_1 | 옥스포드 셔츠(화이트) | A young East Asian woman leaning on a white wall, wearing an oversized white cotton oxford shirt tucked into grey trousers, three-quarter body, 4:5 vertical |
| T8_2 | 옥스포드 셔츠(화이트) | A white cotton oxford button-down shirt hanging on a wooden hanger in front of sheer curtains, front view, 4:5 vertical |
| T9_1 | 머플러 | A young woman in a snowy street wearing a long oatmeal-colored wool muffler wrapped twice around her neck, chest up, 4:5 vertical |
| T10_1 | 레더 벨트(블랙) | A plain black leather belt with a simple silver buckle, coiled on a dark slate surface, top-down view, 4:5 vertical |

## 첫 화면

| 파일 | 프롬프트 |
|---|---|
| hero.jpg | Wide shot of two young models standing in a misty birch forest at dawn, wearing a black wool coat and a pink fleece anorak, calm mood, lots of empty space on the left side for text, 16:9 horizontal |
| holiday.jpg | Top-down view of an open deep red gift box with white tissue paper, inside a folded black knit sweater and a black baseball cap, on a beige textured paper background, 16:9 horizontal |
| hero.mp4 (영상) | Slow cinematic dolly shot through a misty birch forest at dawn, a young model in a black wool coat walks slowly toward the camera, fog drifting, muted earthy colors, 6 seconds, seamless loop, no text, no logo |
