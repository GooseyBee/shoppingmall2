-- 비회원 주문 비밀번호 재설정(2026-12-28 사용자 "반영해", 설계 필요 → 방법 ① 휴대전화 인증 후 새 비밀번호).
-- 인증목적코드에 GUEST_PASSWORD를 더함. 칸 설명도 5개로 고침(V1은 이미 적용돼 손대지 않음).
INSERT INTO code (code_group_code, code, code_name, sort_sequence, is_used, created_at, updated_at) VALUES
('VERIFY_PURPOSE', 'GUEST_PASSWORD', '비회원주문비밀번호재설정', 5, 1, '2026-12-28 00:00:00', '2026-12-28 00:00:00');

ALTER TABLE member_verification MODIFY verification_purpose_code VARCHAR(30) NOT NULL
  COMMENT '인증목적코드: 인증 목적. JOIN 회원가입, FIND_ID 아이디 찾기, RESET_PASSWORD 비밀번호 재설정, CHANGE_CONTACT 연락처 변경, GUEST_PASSWORD 비회원 주문 비밀번호 재설정 중 하나';
