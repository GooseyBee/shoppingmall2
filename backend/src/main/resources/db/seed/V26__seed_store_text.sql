-- V26 예시 데이터 문구 정리(사용자 2026-12-21: 실제 쇼핑몰처럼 보이게, 브랜드 ORAE).
-- 규칙·숫자는 바꾸지 않고, 손님 화면에 보이는 '예시'·'지어낸 값' 글자만 고친다. 앞 시드 파일은 고치지 않는다.

UPDATE product SET product_description = CASE product_id
  WHEN 1 THEN '두 겹으로 겹쳐 입은 듯한 후드. 도톰한 면 소재라 한겨울 전까지 단독으로 입기 좋습니다.'
  WHEN 2 THEN '부드럽게 떨어지는 가벼운 자켓. 셔츠 위에도, 니트 위에도 편하게 걸칠 수 있습니다.'
  WHEN 3 THEN '곧게 떨어지는 기본 핏 데님. 입을수록 몸에 맞게 길이 듭니다.'
  WHEN 4 THEN '챙이 너무 길지 않은 6패널 볼캡. 뒤 조절끈으로 크기를 맞춥니다.'
  WHEN 5 THEN '보송한 플리스로 만든 반집업 아노락. 가볍고 따뜻해 가을부터 봄까지 입습니다.'
  WHEN 6 THEN '촘촘하게 짠 라운드넥 니트. 몸에 붙지 않는 여유 있는 핏입니다.'
  WHEN 7 THEN '울 함량이 높은 싱글 코트. 무릎 위 길이로 어떤 바지에도 잘 맞습니다.'
  WHEN 8 THEN '도톰한 옥스포드 원단의 기본 셔츠. 빨수록 부드러워집니다.'
  WHEN 9 THEN '목에 두 번 감기는 넉넉한 길이의 머플러.'
  WHEN 10 THEN '소가죽 한 장으로 만든 벨트. 쓸수록 색이 깊어집니다.'
  ELSE product_description END
WHERE product_description = '상품 설명(예시).';

UPDATE product SET manufacture_company_name = CASE manufacture_company_name
  WHEN '(주)예시봉제' THEN '(주)한결봉제'
  WHEN '예시가먼트' THEN '누리가먼트'
  WHEN '예시캡' THEN '단정모자'
  WHEN '(주)예시니트' THEN '(주)고운니트'
  WHEN '예시피혁' THEN '바른피혁'
  ELSE manufacture_company_name END
WHERE manufacture_company_name LIKE '%예시%';
UPDATE product SET importer_name = '(주)오래무역' WHERE importer_name = '(주)예시무역';

UPDATE product_notice SET notice_content = REPLACE(REPLACE(notice_content, '(지어낸 값)', ''), '(지어낸 예시)', '')
WHERE notice_content LIKE '%(지어낸 %';

UPDATE terms SET terms_content = CONCAT('제1조(목적) 이 약관은 ORAE 온라인 스토어에서 ', terms_title, '에 관한 사항을 정합니다.')
WHERE terms_content = '약관 전문(예시).';

-- 주소의 '예시로' → '중앙로'(번지는 그대로)
UPDATE member_address SET base_address = REPLACE(base_address, '예시로', '중앙로') WHERE base_address LIKE '%예시로%';
UPDATE order_address SET base_address = REPLACE(base_address, '예시로', '중앙로') WHERE base_address LIKE '%예시로%';
UPDATE order_archive SET base_address = REPLACE(base_address, '예시로', '중앙로') WHERE base_address LIKE '%예시로%';
UPDATE return_request SET pickup_base_address = REPLACE(pickup_base_address, '예시로', '중앙로') WHERE pickup_base_address LIKE '%예시로%';
UPDATE delivery SET base_address = REPLACE(base_address, '예시로', '중앙로') WHERE base_address LIKE '%예시로%';
UPDATE delivery_archive SET base_address = REPLACE(base_address, '예시로', '중앙로') WHERE base_address LIKE '%예시로%';

UPDATE order_item_status_history SET change_reason_content = '기타 사유' WHERE change_reason_content = '기타 사유(구현 예시 보정)';
