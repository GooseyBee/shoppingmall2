-- AI 에이전트 고침(2026-12-24, 설계창 검토 06edc7b ◆)
-- 1) 승인을 Anthropic 값에만 맡기지 않음: 우리가 지킨 권한(agent_tool_permission_code)과 Anthropic이 보낸 값을 따로 적음.
--    바꾸는 도구는 Anthropic이 allow라 해도 우리 쪽에서 승인 카드를 띄움. 이때 Anthropic은 승인을 기다리지 않으므로 허락하면 우리가 바로 실행함
-- 2) 하루 사용 한도를 세션 시작일이 아니라 말을 보낸 날로 셈: 세션마다 '센 날짜'와 '그날 보낸 말 수'

ALTER TABLE agent_tool_call
  ADD COLUMN agent_tool_remote_permission_code VARCHAR(30) NULL COMMENT 'Anthropic도구권한코드: Anthropic이 이벤트에 적어 보낸 값(allow·ask·deny). 없으면 비어 있음. ask일 때만 Anthropic에 승인을 보내고 메아리를 기다림'
    AFTER agent_tool_permission_code;

ALTER TABLE agent_session
  ADD COLUMN agent_message_counted_date DATE NULL COMMENT '에이전트메시지집계일자: 아래 그날 메시지 수를 센 날짜. 날이 바뀌면 1부터 다시 셈'
    AFTER agent_message_count,
  ADD COLUMN agent_daily_message_count INT NOT NULL DEFAULT 0 COMMENT '에이전트당일메시지수: 집계일자에 이 세션에서 보낸 말의 수. 하루 사용 한도(◆ 30번)는 회원·관리자의 모든 세션에서 오늘 것만 더해 셈'
    AFTER agent_message_counted_date,
  ADD CONSTRAINT ck_agent_session_daily_count CHECK (agent_daily_message_count >= 0);
