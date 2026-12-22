-- 점검 5단계(2026-12-23) 설계 무결성 조건 대조에서 찾음:
-- 설계(D48)는 상품이미지·실측·소재·고시정보의 product_id를 '상품 삭제 시 함께 삭제(CASCADE)'로 정했는데 V1이 RESTRICT로 만듦.
-- 상품은 지우지 않고 판매종료로 바꾸므로(D33) 지금 동작은 같지만, 설계와 맞춤. 상품 자체는 단품·주문 등이 가리키면 여전히 삭제 거부.
-- 같은 이름의 FK를 한 ALTER에서 지우고 다시 만들 수 없어(MySQL 1826) 두 문장으로 나눔.
ALTER TABLE product_image DROP FOREIGN KEY fk_product_image_product_id;
ALTER TABLE product_image ADD CONSTRAINT fk_product_image_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE product_measurement DROP FOREIGN KEY fk_product_measurement_product_id;
ALTER TABLE product_measurement ADD CONSTRAINT fk_product_measurement_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE product_material DROP FOREIGN KEY fk_product_material_product_id;
ALTER TABLE product_material ADD CONSTRAINT fk_product_material_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE product_notice DROP FOREIGN KEY fk_product_notice_product_id;
ALTER TABLE product_notice ADD CONSTRAINT fk_product_notice_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE ON UPDATE RESTRICT;

-- 같은 대조에서 찾은 빠진 유일 키 2개(설계 code·terms 표의 UK가 V1에 없었음). 지금 자료에 겹치는 줄 없음(2026-12-23 확인)
ALTER TABLE code ADD UNIQUE KEY uk_code_name (code_group_code, code_name);
ALTER TABLE terms ADD UNIQUE KEY uk_terms_effective (terms_type_code, effective_at);
