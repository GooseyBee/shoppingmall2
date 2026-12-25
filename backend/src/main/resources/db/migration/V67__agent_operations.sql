-- AI 운영센터. 업무 원장은 읽기 전용이고 결과에는 판정 시점의 근거만 남긴다.
CREATE TABLE agent_run (
  agent_run_id BIGINT AUTO_INCREMENT PRIMARY KEY,
  agent_code VARCHAR(24) NOT NULL,
  agent_run_status_code VARCHAR(16) NOT NULL CHECK (agent_run_status_code IN ('RUNNING','DONE','FAILED')),
  agent_run_result JSON NULL COMMENT '로컬 분석 결과와 비식별 근거',
  order_id BIGINT NULL,
  twin_run_id BIGINT NULL COMMENT '합성 거래의 원본 실행',
  agent_session_id BIGINT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  created_by BIGINT NOT NULL,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  updated_by BIGINT NULL,
  KEY ix_run_owner (created_by, agent_run_id),
  KEY ix_run_order (order_id, created_at),
  FOREIGN KEY (created_by) REFERENCES admin(admin_id),
  FOREIGN KEY (updated_by) REFERENCES admin(admin_id),
  FOREIGN KEY (agent_session_id) REFERENCES agent_session(agent_session_id),
  FOREIGN KEY (twin_run_id) REFERENCES agent_run(agent_run_id),
  CHECK (order_id IS NULL OR twin_run_id IS NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='운영 에이전트 실행';

CREATE TABLE agent_finding (
  agent_finding_id BIGINT AUTO_INCREMENT PRIMARY KEY,
  agent_run_id BIGINT NOT NULL,
  order_id BIGINT NULL,
  agent_finding_code VARCHAR(48) NOT NULL,
  agent_severity_code VARCHAR(16) NOT NULL,
  agent_finding_evidence TEXT NOT NULL,
  agent_recommendation VARCHAR(500) NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  created_by BIGINT NULL,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  updated_by BIGINT NULL,
  KEY ix_finding_order (order_id, created_at),
  FOREIGN KEY (created_by) REFERENCES admin(admin_id),
  FOREIGN KEY (updated_by) REFERENCES admin(admin_id),
  FOREIGN KEY (agent_run_id) REFERENCES agent_run(agent_run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='관측 사건과 권고';

CREATE TABLE agent_evaluation (
  agent_evaluation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
  agent_run_id BIGINT NOT NULL,
  agent_tool_call_id BIGINT NULL,
  agent_evaluation_code VARCHAR(40) NOT NULL,
  agent_evaluation_result VARCHAR(32) NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  created_by BIGINT NULL,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  updated_by BIGINT NULL,
  FOREIGN KEY (created_by) REFERENCES admin(admin_id),
  FOREIGN KEY (updated_by) REFERENCES admin(admin_id),
  FOREIGN KEY (agent_run_id) REFERENCES agent_run(agent_run_id),
  FOREIGN KEY (agent_tool_call_id) REFERENCES agent_tool_call(agent_tool_call_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='도구 호출 규칙별 평가';

CREATE TABLE recovery_plan (
  recovery_plan_id BIGINT AUTO_INCREMENT PRIMARY KEY,
  agent_run_id BIGINT NOT NULL UNIQUE,
  agent_tool_call_id BIGINT NOT NULL UNIQUE,
  recovery_action_code VARCHAR(40) NOT NULL,
  recovery_expires_at DATETIME(6) NOT NULL,
  recovery_result JSON NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  created_by BIGINT NOT NULL,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  updated_by BIGINT NULL,
  FOREIGN KEY (created_by) REFERENCES admin(admin_id),
  FOREIGN KEY (updated_by) REFERENCES admin(admin_id),
  FOREIGN KEY (agent_run_id) REFERENCES agent_run(agent_run_id),
  FOREIGN KEY (agent_tool_call_id) REFERENCES agent_tool_call(agent_tool_call_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='모의 복구 승인과 실행 결과';

-- 로컬 모의 복구는 국외 이전 동의나 외부 세션을 만들지 않는다.
ALTER TABLE agent_session
  MODIFY agent_consented_at DATETIME NULL COMMENT '외부 전송 동의 일시. 로컬 운영 작업은 해당 없음',
  ADD CONSTRAINT ck_agent_session_ops_consent CHECK (agent_consented_at IS NOT NULL OR
    (agent_kind_code='ADMIN' AND anthropic_session_identifier LIKE 'ops-%'));

ALTER TABLE agent_tool_call
  ADD COLUMN agent_execution_actor_id BIGINT NULL COMMENT '도구 권한 확인을 통과한 실행 주체 번호. 종류는 세션 참조' AFTER agent_tool_finished_at,
  ADD COLUMN agent_approved_input_digest CHAR(64) NULL COMMENT '승인 요청 시 도구와 입력의 SHA-256' AFTER agent_execution_actor_id;
