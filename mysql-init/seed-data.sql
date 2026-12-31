-- ============================================================
-- report-system 演示数据（小数据集 · 2026-12-17 重建）
-- ------------------------------------------------------------
-- 规模：2 张报表 / 14 个指标 / 1 个上报任务 / 2 个填报任务 / 2 条填报数据
-- 故事线：
--   上报任务 RT2026Q4（已发布）
--     ├─ 报表1 资产负债表 → 填报数据1：已上报(5)，有明细、上报批次、outbox、文件产物
--     └─ 报表2 利润表     → 填报数据2：待填报(0)，无明细，可用来演示"提交"链路
-- 幂等：全部 INSERT IGNORE + 固定主键，可反复执行
-- 注意：本文件在空卷时由容器按字母序执行；已有数据时要重来，先 TRUNCATE 业务表
--       （TRUNCATE 顺序见文件末尾注释）
-- ============================================================

USE report_db;
SET NAMES utf8mb4;

-- 1. biz_report 报表定义（2 张）
INSERT IGNORE INTO biz_report (id, report_code, report_name, template_version, period_type, sort_no, status) VALUES
  (1, 'ZCFZ', '资产负债表', '2026', 'QUARTER', 10, 1),
  (2, 'LRB',  '利润表',     '2026', 'QUARTER', 20, 1);

-- 2. biz_indicator 指标字典（每张报表：2 个分组 + 若干叶子）
INSERT IGNORE INTO biz_indicator
  (id, report_id, parent_id, indicator_code, indicator_name, node_type, data_type, unit, decimal_places, sort_no, is_required, is_sensitive, status) VALUES
  -- 报表1 资产负债表：分组 资产类(1) / 负债类(2)
  (1, 1, 0, '01', '资产类', 1, 1, '万元', 2, 10, 0, 0, 1),
  (2, 1, 0, '02', '负债类', 1, 1, '万元', 2, 20, 0, 0, 1),
  (3, 1, 1, '0101', '货币资金', 2, 1, '万元', 2, 10, 1, 0, 1),
  (4, 1, 1, '0102', '应收账款', 2, 1, '万元', 2, 20, 1, 0, 1),
  (5, 1, 1, '0103', '存货',     2, 1, '万元', 2, 30, 1, 0, 1),
  (6, 1, 1, '0104', '固定资产', 2, 1, '万元', 2, 40, 0, 0, 1),
  (7, 1, 2, '0201', '短期借款', 2, 1, '万元', 2, 10, 1, 0, 1),
  (8, 1, 2, '0202', '应付账款', 2, 1, '万元', 2, 20, 0, 0, 1),
  -- 报表2 利润表：分组 收入(9) / 成本费用(10)
  (9,  2, 0,  '01', '收入',     1, 1, '万元', 2, 10, 0, 0, 1),
  (10, 2, 0,  '02', '成本费用', 1, 1, '万元', 2, 20, 0, 0, 1),
  (11, 2, 9,  '0101', '营业收入',     2, 1, '万元', 2, 10, 1, 0, 1),
  (12, 2, 9,  '0102', '其他业务收入', 2, 1, '万元', 2, 20, 0, 0, 1),
  (13, 2, 10, '0201', '营业成本',     2, 1, '万元', 2, 10, 1, 0, 1),
  (14, 2, 10, '0202', '管理费用',     2, 1, '万元', 2, 20, 1, 0, 1);

-- 3. biz_report_task 上报任务（1 个，已发布）
INSERT IGNORE INTO biz_report_task (id, task_code, task_name, period, trigger_type, cron_expr, deadline, status) VALUES
  (1, 'RT2026Q4', '2026年四季度国资上报', '2026Q4', 'MANUAL', NULL, '2026-12-31 18:00:00', 2);

-- 3.1 biz_report_task_report 任务勾选的填报表（任务 1 选了资产负债表 + 利润表）
INSERT IGNORE INTO biz_report_task_report (id, report_task_id, report_id) VALUES
  (1, 1, 1),
  (2, 1, 2);

-- 4. biz_fill_task 填报任务（上报任务 1 × 两张报表）
INSERT IGNORE INTO biz_fill_task (id, report_task_id, report_id, deadline, status) VALUES
  (1, 1, 1, '2026-12-31 18:00:00', 3),   -- 资产负债表：已完成
  (2, 1, 2, '2026-12-31 18:00:00', 1);   -- 利润表：待填报

-- 5. biz_fill_data 填报数据（每张报表一条，单主体 org_id=1）
INSERT IGNORE INTO biz_fill_data
  (id, fill_task_id, report_id, org_id, biz_status, process_instance_id, version, submit_time) VALUES
  (1, 1, 1, 1, 5, NULL, 0, '2026-12-08 10:30:00'),   -- 已上报（历史数据，无流程实例）
  (2, 2, 2, 1, 0, NULL, 0, NULL);                     -- 待填报：用于演示提交

-- 6. biz_fill_item 填报明细（只给已上报的填报数据1）
INSERT IGNORE INTO biz_fill_item (id, fill_data_id, indicator_id, `value`) VALUES
  (1, 1, 3, '1200.00'),   -- 货币资金
  (2, 1, 4, '350.00'),    -- 应收账款
  (3, 1, 5, '480.00'),    -- 存货
  (4, 1, 6, '900.00'),    -- 固定资产
  (5, 1, 7, '500.00');    -- 短期借款

-- 7. biz_report_record 上报批次（对应填报数据1）
INSERT IGNORE INTO biz_report_record (id, batch_no, fill_data_id, report_status, file_url, error_msg, retry_count) VALUES
  (1, 'RPT_1_20261208', 1, 1, 'report-file/20261208/RPT_1_20261208.zip', NULL, 0);

-- 8. sys_outbox 本地消息表（与批次一一对应）
INSERT IGNORE INTO sys_outbox (id, biz_key, topic, payload, status, retry_count, next_retry_time) VALUES
  (1, 'RPT_1_20261208', 'report.upload', '{"batchNo":"RPT_1_20261208"}', 1, 0, '2026-12-08 10:31:00');

-- 9. file_artifact 文件产物（与批次一一对应）
INSERT IGNORE INTO file_artifact (id, batch_no, object_key, file_name, file_size, status, error_msg) VALUES
  (1, 'RPT_1_20261208', 'report-file/20261208/RPT_1_20261208.zip', 'RPT_1_20261208.zip', 20480, 1, NULL);

-- 10. sys_user 系统用户（不开放注册，由管理员创建；密码为 BCrypt 哈希）
-- 演示账号：admin/admin123（管理员）、approver/123456（审批员）、filler/123456（填报员）
INSERT IGNORE INTO sys_user (id, username, password, nickname, role, org_id, status) VALUES
  (1, 'admin',    '$2a$10$8SlgReOT4B6olawk2PWeuOnuzWnIekVW8/.TPTZpqdUXfok.Hm6m2', '系统管理员', 'ADMIN',    1, 1),
  (2, 'approver', '$2a$10$sIqfaTL7o6OUtnUxbsQ.j.0hlzrk9/muGJ8iRE95sCuMBcpJANH4O', '审批员',     'APPROVER', 1, 1),
  (3, 'filler',   '$2a$10$sIqfaTL7o6OUtnUxbsQ.j.0hlzrk9/muGJ8iRE95sCuMBcpJANH4O', '填报员',     'FILLER',   1, 1);

-- 11. biz_report_plan 报送计划（月度自动下发示例；下次生成时间设在 2027-01-01 09:00，避免演示时立刻生成）
INSERT IGNORE INTO biz_report_plan (id, plan_name, period_type, cron_expr, auto_publish, status, next_generate_time) VALUES
  (1, '月度快报', 'MONTH', '0 0 9 1 * *', 1, 1, '2027-01-01 09:00:00');

-- 12. biz_report_plan_report 计划勾选的填报表（计划 1 下发资产负债表、利润表两张报表）
INSERT IGNORE INTO biz_report_plan_report (id, plan_id, report_id) VALUES
  (1, 1, 1),
  (2, 1, 2);

-- ============================================================
-- 如需整套重来（清空业务表 + Flowable 运行时表）：
--   TRUNCATE TABLE biz_fill_item, biz_fill_data, biz_fill_task,
--                  biz_report_record, sys_outbox, file_artifact,
--                  biz_indicator, biz_report_task, biz_report;
--   （Flowable 表清空后重启应用会自动重建 ACT_* 定义并重新部署 BPMN）
-- ============================================================
