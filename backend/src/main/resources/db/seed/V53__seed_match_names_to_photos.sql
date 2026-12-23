-- 사진과 이름의 옷 종류가 다른 예시 상품 20개를 사진에 맞게 고침(2026-12-23, 사용자 "ㅇ": "다른 상품도 사진과 이름을 맞춰 볼까요?").
-- 상품 792개의 첫 사진과 나머지 사진을 모두 보고 고름. 예: '데님 부츠컷 부츠'는 사진이 모두 부츠컷 청바지, '크로스백'은 레오파드 바지.
-- 이 컴퓨터에만 있는 예시 상품(V36·V39.1)이라 번호와 이전 이름이 둘 다 맞을 때만 바꿈. 지난 주문의 상품명·사이즈(order_item 복사본)는 그대로 둠.
-- ◆ 함께 맞춘 것(종류에 딸린 값): 카테고리(V51 규칙)·대표 카테고리, 설명·세탁 방법(같은 종류 상품이 이미 쓰는 글), 고시 종류(CLOTHING),
--   소재, 옷에 안 맞는 고시 항목(KIND·MATERIAL, 옷 상품에는 없는 항목), 신발 사이즈 230/240/250 → S/M/L, 실측(같은 종류 상품 복사), 신발 이야기 후기 2문장.
-- ◆ 단품코드는 D39(생성 후 변경 안 함)대로 그대로 둠.

CREATE TEMPORARY TABLE v53_fix (
  pid BIGINT PRIMARY KEY,
  old_name VARCHAR(100) COLLATE utf8mb4_0900_as_cs,
  new_name VARCHAR(100) COLLATE utf8mb4_0900_as_cs,
  new_en VARCHAR(100) COLLATE utf8mb4_0900_as_cs,
  cat_name VARCHAR(100) COLLATE utf8mb4_0900_as_cs,
  descr VARCHAR(500) COLLATE utf8mb4_0900_as_cs,
  wash VARCHAR(500) COLLATE utf8mb4_0900_as_cs,
  fiber VARCHAR(30) COLLATE utf8mb4_0900_as_cs,
  msr_ref BIGINT NULL,
  gid BIGINT NULL,
  old_type VARCHAR(30) COLLATE utf8mb4_0900_as_cs NULL,
  ok TINYINT NOT NULL DEFAULT 0
);

SET @shirt = '단정하게도, 풀어서 겉옷처럼도 입는 셔츠.';
SET @knit = '부드러운 실로 짠 니트. 혼자 입어도, 겹쳐 입어도 좋습니다.';
SET @sleeveless = '재킷 안에 받쳐 입기 좋은 민소매 톱.';
SET @tee = '매일 입기 좋은 기본 티셔츠. 목둘레가 쉽게 늘어나지 않습니다.';
SET @pants = '허리가 편하고 실루엣이 깔끔한 바지.';
SET @cord = '골이 굵은 코듀로이 팬츠.';
SET @denim = '입을수록 몸에 맞게 길이 드는 데님.';
SET @outer = '계절 사이에 걸치기 좋은 아우터. 어깨에 여유를 두어 겹쳐 입기 편합니다.';
SET @machine = '세탁기 사용 가능. 뒤집어서 세탁.';
SET @hand = '손세탁 권장. 눕혀서 말림.';
SET @dry = '드라이클리닝 권장.';

INSERT INTO v53_fix (pid, old_name, new_name, new_en, cat_name, descr, wash, fiber, msr_ref) VALUES
  (189, '스카프', '스카프 칼라 셔츠', 'SCARF COLLAR SHIRT', 'SHIRTS & BLOUSES', @shirt, @machine, 'CTN', NULL),
  (191, '레이어드 캡', '레이어드 숏슬리브 니트', 'LAYERED SHORT SLEEVE KNIT', 'KNITS & SWEATERS', @knit, @hand, 'WOOL', NULL),
  (192, '슬림 레이어드 캡', '슬림 레이어드 숏슬리브 니트', 'SLIM LAYERED SHORT SLEEVE KNIT', 'KNITS & SWEATERS', @knit, @hand, 'WOOL', NULL),
  (193, '스트라이프 헤어 액세서리', '스트라이프 니트 탱크톱', 'STRIPE KNIT TANK TOP', 'SLEEVELESS', @sleeveless, @hand, 'CTN', NULL),
  (194, '슬림 스트라이프 헤어 액세서리', '슬림 스트라이프 니트 탱크톱', 'SLIM STRIPE KNIT TANK TOP', 'SLEEVELESS', @sleeveless, @hand, 'CTN', NULL),
  (195, '헤어리 헤어 액세서리', '헤어리 튜브톱', 'HAIRY TUBE TOP', 'SLEEVELESS', @sleeveless, @hand, 'PES', NULL),
  (271, '스트라이프 칼라 헤어 액세서리', '스트라이프 칼라 니트', 'STRIPE COLLAR KNIT', 'KNITS & SWEATERS', @knit, @hand, 'CTN', NULL),
  (253, '프린트 집업', '프린트 하프집 저지', 'PRINTED HALF-ZIP JERSEY', 'T-SHIRTS', @tee, @machine, 'PES', NULL),
  (254, '프린트 레이싱 집업', '프린트 레이싱 저지', 'PRINTED RACING JERSEY', 'T-SHIRTS', @tee, @machine, 'PES', NULL),
  (446, '크로스백', '레오파드 팬츠', 'LEOPARD PANTS', 'PANTS', @pants, @machine, 'CTN', NULL),
  (452, '코듀로이 크로스백', '코듀로이 와이드 트라우저', 'CORDUROY WIDE TROUSERS', 'PANTS', @cord, @machine, 'CTN', NULL),
  (453, '슬림 코듀로이 크로스백', '슬림 코듀로이 와이드 트라우저', 'SLIM CORDUROY WIDE TROUSERS', 'PANTS', @cord, @machine, 'CTN', NULL),
  (476, '데님 부츠컷 부츠', '데님 부츠컷 진', 'DENIM BOOTCUT JEANS', 'JEANS', @denim, @machine, 'CTN', 323),
  (477, '체크 디스트레스드 부츠', '디스트레스드 부츠컷 진', 'DISTRESSED BOOTCUT JEANS', 'JEANS', @denim, @machine, 'CTN', 323),
  (478, '언밸런스 부츠컷 부츠', '언밸런스 부츠컷 팬츠', 'ASYMMETRIC BOOTCUT PANTS', 'PANTS', @pants, @machine, 'CTN', 83),
  (672, '레이어드 언밸런스 부츠', '레이어드 플레어 진', 'LAYERED FLARE JEANS', 'JEANS', @denim, @machine, 'CTN', 323),
  (673, '부츠', '워시드 프린트 진', 'WASHED PRINTED JEANS', 'JEANS', @denim, @machine, 'CTN', 323),
  (674, '데님 프린트 부츠', '데님 프린트 부츠컷 진', 'DENIM PRINTED BOOTCUT JEANS', 'JEANS', @denim, @machine, 'CTN', 323),
  (507, '소프트 셔츠', '소프트 프린트 탱크톱', 'SOFT PRINTED TANK TOP', 'SLEEVELESS', @sleeveless, @machine, 'CTN', NULL),
  (546, '원피스', '워크 롱 베스트', 'WORK LONG VEST', 'VESTS', @outer, @dry, 'CTN', NULL);

-- 새 카테고리 번호(이름이 같은 CAT 묶음이 하나일 때만)
UPDATE v53_fix f
JOIN (SELECT display_group_name, MIN(display_group_id) AS gid, COUNT(*) AS n
      FROM display_group WHERE display_type_code = 'CAT' GROUP BY display_group_name) g
  ON g.display_group_name = f.cat_name AND g.n = 1
SET f.gid = g.gid;

-- 번호와 이전 이름이 둘 다 맞는 상품만 고침
UPDATE v53_fix f JOIN product p ON p.product_id = f.pid AND p.product_name = f.old_name
SET f.ok = 1, f.old_type = p.notice_type_code
WHERE f.gid IS NOT NULL;

UPDATE display_product dp
JOIN v53_fix f ON f.pid = dp.product_id AND f.ok = 1
JOIN display_group g ON g.display_group_id = dp.display_group_id AND g.display_type_code = 'CAT'
SET dp.display_group_id = f.gid, dp.updated_at = '2026-12-23 22:00', dp.updated_by = 1;

UPDATE product p JOIN v53_fix f ON f.pid = p.product_id AND f.ok = 1
SET p.product_name = f.new_name, p.product_english_name = f.new_en,
    p.representative_display_group_id = f.gid,
    p.product_description = f.descr, p.washing_method_content = f.wash,
    p.notice_type_code = 'CLOTHING', p.is_heeled_women_shoes = FALSE,
    p.updated_at = '2026-12-23 22:00', p.updated_by = 1;

UPDATE product_material m JOIN v53_fix f ON f.pid = m.product_id AND f.ok = 1
SET m.fiber_code = f.fiber, m.material_rate = 100, m.updated_at = '2026-12-23 22:00', m.updated_by = 1;

-- 소품·신발 고시 항목(KIND·MATERIAL)은 옷 상품에 없는 항목이라 뺌
DELETE n FROM product_notice n JOIN v53_fix f ON f.pid = n.product_id AND f.ok = 1
WHERE f.old_type <> 'CLOTHING' AND n.notice_item_code IN ('KIND', 'MATERIAL');

-- 신발 사이즈를 옷 사이즈로(재고·주문 번호는 그대로)
UPDATE product_variant v JOIN v53_fix f ON f.pid = v.product_id AND f.ok = 1 AND f.old_type = 'SHOES'
SET v.size_code = CASE v.size_code WHEN '230' THEN 'S' WHEN '240' THEN 'M' WHEN '250' THEN 'L' ELSE v.size_code END,
    v.updated_at = '2026-12-23 22:00', v.updated_by = 1;

-- 실측이 없던 바지에 같은 종류 상품의 실측을 복사(가진 사이즈만)
INSERT INTO product_measurement (product_id, size_code, measurement_part_code, measurement_length, created_at, created_by, updated_at, updated_by)
SELECT f.pid, r.size_code, r.measurement_part_code, r.measurement_length, '2026-12-23 22:00', 1, '2026-12-23 22:00', 1
FROM v53_fix f
JOIN product_measurement r ON r.product_id = f.msr_ref
WHERE f.ok = 1
  AND NOT EXISTS (SELECT 1 FROM product_measurement x WHERE x.product_id = f.pid)
  AND EXISTS (SELECT 1 FROM product_variant v WHERE v.product_id = f.pid AND v.size_code = r.size_code);

-- 신발 이야기였던 후기 문장
UPDATE product_review r JOIN v53_fix f ON f.pid = r.product_id AND f.ok = 1
SET r.review_content = CASE r.review_content
      WHEN '정사이즈로 주문했는데 딱 맞아요. 발볼도 편합니다.' THEN '정사이즈로 주문했는데 딱 맞아요. 허리도 편합니다.'
      WHEN '굽이 있는데도 편하고 가죽이 부드러워요.' THEN '원단이 부드럽고 핏이 예뻐요.'
      ELSE r.review_content END,
    r.updated_at = '2026-12-23 22:00', r.updated_by = NULL
WHERE r.review_content IN ('정사이즈로 주문했는데 딱 맞아요. 발볼도 편합니다.', '굽이 있는데도 편하고 가죽이 부드러워요.');

DROP TEMPORARY TABLE v53_fix;
