-- 개발용 예시(D294, 설계 docs/generator/customer_product_example.py): 기능성 상품 5, KC 대상 2·4·6·7·10. 굽 사용 여성화는 없음
SET NAMES utf8mb4;
UPDATE product SET is_functional_product = TRUE WHERE product_id = 5;
UPDATE product SET is_kc_certification_target = TRUE WHERE product_id IN (2, 4, 6, 7, 10);
UPDATE product_notice SET notice_content = 'KC 마크, 안전확인 신고번호 EX-20-0002(지어낸 값)' WHERE product_id = 2 AND notice_item_code = 'CERTIFICATION';
UPDATE product_notice SET notice_content = 'KC 마크, 안전확인 신고번호 EX-20-0004(지어낸 값)' WHERE product_id = 4 AND notice_item_code = 'CERTIFICATION';
UPDATE product_notice SET notice_content = '개별법에 따라 KC 인증 면제 품목(지어낸 예시)' WHERE product_id = 6 AND notice_item_code = 'CERTIFICATION';
UPDATE product_notice SET notice_content = 'KC 마크, 안전확인 신고번호 EX-26-0007(지어낸 값)' WHERE product_id = 7 AND notice_item_code = 'CERTIFICATION';
UPDATE product_notice SET notice_content = 'KC 마크, 안전확인 신고번호 EX-26-0010(지어낸 값)' WHERE product_id = 10 AND notice_item_code = 'CERTIFICATION';
