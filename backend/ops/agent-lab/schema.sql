-- SQLite 전용 합성 자료. MySQL DDL과 FK는 OperationsFlowTest에서 검증한다.
CREATE TABLE agent_run(agent_run_id INTEGER PRIMARY KEY, agent_code, agent_run_status_code, agent_run_result,
  order_id, twin_run_id, agent_session_id, created_at DEFAULT CURRENT_TIMESTAMP, created_by);
CREATE TABLE agent_session(agent_session_id INTEGER PRIMARY KEY, anthropic_session_identifier UNIQUE,
  agent_kind_code, admin_id, member_id, agent_consented_at, agent_session_last_used_at, agent_session_deleted_at,
  agent_message_counted_date, agent_daily_message_count DEFAULT 0);
CREATE TABLE agent_tool_call(agent_tool_call_id INTEGER PRIMARY KEY, agent_session_id, anthropic_event_identifier UNIQUE,
  agent_tool_name, agent_tool_input_content, agent_tool_permission_code, agent_tool_call_status_code,
  agent_approved_input_digest, agent_tool_result_content, agent_tool_decided_at, agent_tool_finished_at,
  agent_execution_actor_id, created_at DEFAULT CURRENT_TIMESTAMP, updated_at, updated_by);
CREATE TABLE agent_finding(agent_finding_id INTEGER PRIMARY KEY, agent_run_id, order_id, agent_finding_code,
  agent_severity_code, agent_finding_evidence, agent_recommendation, created_at DEFAULT CURRENT_TIMESTAMP);
CREATE TABLE agent_evaluation(agent_run_id, agent_tool_call_id, agent_evaluation_code, agent_evaluation_result);
CREATE TABLE recovery_plan(recovery_plan_id INTEGER PRIMARY KEY, agent_run_id UNIQUE, agent_tool_call_id UNIQUE,
  recovery_action_code, recovery_expires_at, recovery_result, created_by, updated_at DEFAULT CURRENT_TIMESTAMP, updated_by);
CREATE TABLE admin_access_log(admin_access_log_id INTEGER PRIMARY KEY, admin_id, entered_login_identifier,
  access_ip_address, admin_task_code, admin_menu_code, data_subject_type_code, data_subject_id,
  lookup_condition_content, target_quantity, view_reason, is_access_denied, accessed_at DEFAULT CURRENT_TIMESTAMP);
CREATE TABLE admin_permission_change_history(target_admin_id, permission_changed_at);
CREATE TABLE orders(order_id INTEGER PRIMARY KEY, expected_payment_amount, used_point_amount, ordered_at, personal_data_removed_at);
CREATE TABLE order_item(order_item_id INTEGER PRIMARY KEY, order_id, order_item_status_code, point_discount_amount);
CREATE TABLE order_item_status_history(order_item_id, status_changed_at, change_actor_code, changed_status_code);
CREATE TABLE payment_collection(payment_collection_id INTEGER PRIMARY KEY, order_id, collection_reason_code, collection_status_code);
CREATE TABLE payment(payment_id INTEGER PRIMARY KEY, payment_collection_id, payment_status_code, approved_payment_amount,
  payment_requested_at, payment_approved_at);
CREATE TABLE payment_provider_request(payment_id, provider_requested_at, provider_request_type_code, provider_request_result_code,
  raw_text_destroy_due_at, provider_request_raw_text, provider_response_raw_text);
CREATE TABLE payment_cancel(refund_id, cancel_status_code, cancel_amount);
CREATE TABLE refund(order_id, refund_id, refund_status_code, refund_amount, refund_requested_at, refund_completed_at);
CREATE TABLE return_request(order_id, return_requested_at, request_actor_code);
CREATE TABLE point_history(order_id, point_change_type_code, point_change_amount, point_changed_at, worker_id);
CREATE TABLE stock_change_history(order_id, product_variant_id, stock_change_quantity, stock_change_reason_code, stock_changed_at, worker_id);
CREATE TABLE delivery(order_id, delivery_id, delivery_reason_code, delivery_status_code, tracking_printed_at, delivery_completed_at, delivery_completed_actor_code);
CREATE TABLE delivery_item(delivery_id, sent_product_variant_id, delivery_quantity);
CREATE TABLE order_archive(retention_until_date);
CREATE TABLE payment_archive(retention_until_date);
CREATE TABLE delivery_archive(retention_until_date);
CREATE TABLE member(withdrawn_at, personal_data_removed_at);

INSERT INTO orders VALUES(1,59000,1000,current_timestamp,NULL);
INSERT INTO order_item VALUES(1,1,'PREPARING',1000);
INSERT INTO point_history VALUES(1,'USE',-1000,current_timestamp,NULL);
INSERT INTO payment_collection VALUES(1,1,'ORDER','PAID');
INSERT INTO payment VALUES(1,1,'PAID',59000,NULL,current_timestamp);
INSERT INTO order_archive VALUES('2000-01-01');
INSERT INTO admin_access_log(admin_id,admin_menu_code,admin_task_code,target_quantity,is_access_denied)
  VALUES(9,'MEMBER','VIEW',128,0);

CREATE TABLE admin(admin_id INTEGER PRIMARY KEY, admin_login_identifier UNIQUE, admin_password_hash,
  admin_name, admin_status_code DEFAULT 'ACTIVE', is_password_change_required DEFAULT 0, login_failure_count DEFAULT 0,
  locked_until_at, last_login_at, two_factor_secret, two_factor_created_at, two_factor_last_used_step, updated_at, updated_by);
CREATE TABLE admin_role(admin_role_id INTEGER PRIMARY KEY, admin_role_code, admin_role_name);
CREATE TABLE admin_role_assignment(admin_id, admin_role_id);
CREATE TABLE admin_permission(admin_permission_id,admin_menu_code,admin_task_code);
CREATE TABLE admin_role_permission(admin_role_id,admin_permission_id);
INSERT INTO admin_role VALUES (1,'FULL','전체 관리'),(2,'LIMITED','제한');
INSERT INTO admin_role_assignment VALUES (7,1),(8,1);
