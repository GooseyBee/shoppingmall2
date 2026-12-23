-- AI 에이전트(에이전트 구현 플랜 2~5단계, 2026-12-24 사용자 "일단 내 대답없이 추천대로 에이전트 구현 끝내줘. 다 하고나서 점검같이해").
-- ◆ 설계창 설계 전이라 표·칸·규칙은 모두 Claude 추천(점검 때 사용자와 확인). 칸 이름은 표 단어를 붙이고 끝에 시스템 칼럼 4개(D153).
-- 1) agent_session: 우리 쪽 대화 세션 ↔ Anthropic 세션 번호. 누가(회원·관리자) 언제 썼는지, 개인정보 국외 이전 동의 시각, 지운 시각
-- 2) agent_tool_call: 에이전트가 부른 도구 한 번 = 한 줄. 같은 호출을 두 번 실행하지 않게 Anthropic 이벤트 번호에 UNIQUE,
--    승인(ask)은 사람이 고른 답을 먼저 적고 보냄(안내: 'record your user's answer before you send it')
-- 보관 ◆: 마지막으로 쓴 뒤 30일이 지나면 Anthropic 세션을 지우고 도구 호출 줄(입력·결과에 개인정보가 있을 수 있음)을 지움. 세션 줄은 지운 시각만 남김

CREATE TABLE agent_session (
  agent_session_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '에이전트세션번호: 우리 쪽 AI 상담 대화 하나를 식별하는 일련번호',
  anthropic_session_identifier VARCHAR(100) NOT NULL COMMENT 'Anthropic세션식별자: Claude Managed Agents 세션 번호(sesn_…). 지운 뒤에도 무엇을 지웠는지 알도록 남김',
  agent_kind_code VARCHAR(30) NOT NULL COMMENT '에이전트종류코드: CUSTOMER 손님 상담, ADMIN 관리자 도우미(에이전트를 따로 두어 손님 글로 관리자 도구가 불리지 않게 함)',
  member_id BIGINT NULL COMMENT '회원번호: 손님 상담의 회원. 도구는 이 번호의 정보만 봄(도구 입력의 번호는 믿지 않음)',
  admin_id BIGINT NULL COMMENT '관리자번호: 관리자 도우미를 쓴 관리자. 도구마다 이 관리자의 권한을 다시 확인함',
  agent_consented_at DATETIME NOT NULL COMMENT '개인정보이전동의일시: 대화 내용이 Anthropic(미국)으로 전송·처리된다는 안내에 동의한 일시(◆ 법 확인은 설계 필요)',
  agent_message_count INT NOT NULL DEFAULT 0 COMMENT '에이전트메시지수: 이 세션에서 보낸 말의 수. 하루 사용 한도를 셀 때 씀(◆ 하루 30번)',
  agent_session_last_used_at DATETIME NOT NULL COMMENT '에이전트세션마지막사용일시: 마지막으로 말을 보내거나 승인한 일시. 보관 기간(◆ 30일)은 여기서 셈',
  agent_session_deleted_at DATETIME NULL COMMENT '에이전트세션삭제일시: Anthropic 세션을 지우고 도구 호출 기록을 지운 일시. 비어 있으면 아직 보관 중',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (agent_session_id),
  UNIQUE KEY uk_agent_session_anthropic (anthropic_session_identifier),
  KEY ix_agent_session_member (member_id, created_at),
  KEY ix_agent_session_admin (admin_id, created_at),
  KEY ix_agent_session_last_used (agent_session_deleted_at, agent_session_last_used_at),
  CONSTRAINT fk_agent_session_member FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_agent_session_admin FOREIGN KEY (admin_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_agent_session_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_agent_session_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_agent_session_kind CHECK ((agent_kind_code = 'CUSTOMER' AND member_id IS NOT NULL AND admin_id IS NULL)
                                       OR (agent_kind_code = 'ADMIN' AND admin_id IS NOT NULL AND member_id IS NULL)),
  CONSTRAINT ck_agent_session_count CHECK (agent_message_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='에이전트세션: AI 상담 대화 하나와 그 Anthropic 세션 번호, 쓴 사람, 동의·사용·삭제 시각을 저장한다';

CREATE TABLE agent_tool_call (
  agent_tool_call_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '에이전트도구호출번호: 에이전트가 부른 도구 한 번을 식별하는 일련번호',
  agent_session_id BIGINT NOT NULL COMMENT '에이전트세션번호: 이 호출이 나온 대화',
  anthropic_event_identifier VARCHAR(100) NOT NULL COMMENT 'Anthropic이벤트식별자: 도구 호출 이벤트 번호(sevt_…). 같은 호출을 두 번 실행하지 않게 UNIQUE',
  agent_tool_name VARCHAR(100) NOT NULL COMMENT '에이전트도구이름: 부른 도구(예: my_orders, cancel_unpaid_order)',
  agent_tool_input_content TEXT NOT NULL COMMENT '에이전트도구입력내용: 에이전트가 보낸 입력(JSON). 승인 화면에 보이고, 승인 뒤 실행할 때 이 값을 씀',
  agent_tool_permission_code VARCHAR(30) NOT NULL COMMENT '에이전트도구권한코드: allow 바로 실행, ask 사람 승인 뒤 실행, deny 실행 안 함(Anthropic이 정한 값)',
  agent_tool_call_status_code VARCHAR(30) NOT NULL COMMENT '에이전트도구호출상태코드: ASKED 승인 기다림, APPROVED 허락함(서버 확인 기다림), REJECTED 거절함, RUNNING 실행 중, DONE 끝, FAILED 실패, DENIED 실행 안 함',
  agent_tool_result_content TEXT NULL COMMENT '에이전트도구결과내용: 돌려준 결과(JSON 글). 실패면 오류 설명',
  agent_tool_decided_at DATETIME NULL COMMENT '에이전트도구승인일시: 사람이 허락·거절을 고른 일시(ask만)',
  agent_tool_finished_at DATETIME NULL COMMENT '에이전트도구완료일시: 실행을 마친 일시',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (agent_tool_call_id),
  UNIQUE KEY uk_agent_tool_call_event (anthropic_event_identifier),
  KEY ix_agent_tool_call_session (agent_session_id, created_at),
  CONSTRAINT fk_agent_tool_call_session FOREIGN KEY (agent_session_id) REFERENCES agent_session (agent_session_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_agent_tool_call_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_agent_tool_call_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_agent_tool_call_permission CHECK (agent_tool_permission_code IN ('allow', 'ask', 'deny')),
  CONSTRAINT ck_agent_tool_call_status CHECK (agent_tool_call_status_code IN ('ASKED', 'APPROVED', 'REJECTED', 'RUNNING', 'DONE', 'FAILED', 'DENIED')),
  CONSTRAINT ck_agent_tool_call_flow CHECK ((agent_tool_permission_code = 'deny' AND agent_tool_call_status_code = 'DENIED')
                                         OR (agent_tool_permission_code = 'allow' AND agent_tool_call_status_code IN ('RUNNING', 'DONE', 'FAILED'))
                                         OR (agent_tool_permission_code = 'ask' AND agent_tool_call_status_code IN ('ASKED', 'APPROVED', 'REJECTED', 'RUNNING', 'DONE', 'FAILED'))),
  CONSTRAINT ck_agent_tool_call_decided CHECK (agent_tool_call_status_code IN ('ASKED', 'DENIED') OR agent_tool_permission_code <> 'ask' OR agent_tool_decided_at IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='에이전트도구호출: 에이전트가 부른 도구 한 번의 입력·권한·승인·결과를 저장한다(두 번 실행 막기, 감사)';
