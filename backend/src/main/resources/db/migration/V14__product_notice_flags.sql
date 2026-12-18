-- D294: 상품 고시 해당여부 칸 3개(설계 sql/테이블/상품_전시/01_product.sql, 조건 275)
ALTER TABLE product
  ADD COLUMN is_heeled_women_shoes BOOLEAN NOT NULL DEFAULT false
    COMMENT '굽사용여성화여부: 굽 재료를 사용하는 여성화이면 true. true면 상품고시에 굽높이(HEEL_HEIGHT) 줄이 있어야 한다(고시 제2022-15호 구두/신발, D294)'
    AFTER washing_method_content,
  ADD COLUMN is_functional_product BOOLEAN NOT NULL DEFAULT false
    COMMENT '기능성여부: 기능성(보온·방수 등)을 표시해 파는 상품이면 true. true면 상품고시에 기능성(FUNCTIONAL) 줄이 있어야 한다(D294)'
    AFTER is_heeled_women_shoes,
  ADD COLUMN is_kc_certification_target BOOLEAN NOT NULL DEFAULT false
    COMMENT 'KC인증대상여부: KC 인증·신고 대상이거나 개별법으로 면제된 품목이면 true. true면 상품고시에 인증(CERTIFICATION) 줄에 KC 마크와 식별부호, 또는 면제 사실을 적는다(고시 Ⅱ.6, D294)'
    AFTER is_functional_product;
