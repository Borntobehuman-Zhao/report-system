-- ============================================================
-- report-system 业务库建表脚本
-- ------------------------------------------------------------
-- 用途：在 report_db 中创建 7 张业务表 + 2 张技术表
-- 模型说明：docs/er.md
--
-- 本文件是业务 DDL 的**唯一来源**，两种执行方式：
--
-- ① 自动：数据卷为空时，MySQL 容器启动会自动执行本目录下所有 .sql
--    执行顺序按文件名字母序：mysql-schema.sql（Nacos 表）→ report_db.sql（业务表）
--    所以「docker compose down -v && docker compose up -d」＝ 全库一键重建
--    前提：本脚本自带 CREATE DATABASE + USE，否则会建到 nacos 库里
--
-- ② 手工：数据卷已存在时 init 脚本不会重跑，改动后手工执行
--    docker exec -i nacos-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD"' < mysql-init/report_db.sql
--
-- 设计原则：脚本可反复执行（全部 IF NOT EXISTS），不建物理外键
-- ============================================================

CREATE DATABASE IF NOT EXISTS report_db
    DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE report_db;


-- ============================================================
-- 一、模板层：国资委统一下发，全局一套，不带组织字段
-- ============================================================

-- ------------------------------------------------------------
-- 1. biz_report 报表定义
-- 编码没有父节点，所以是全局唯一
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_report
(
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    report_code VARCHAR(64)     NOT NULL COMMENT '报表编码，如 DZBB',
    report_name VARCHAR(128)    NOT NULL COMMENT '报表名称',
    template_version VARCHAR(32) NOT NULL DEFAULT '2026' COMMENT '模板版本：国资委改版时新增版本，老任务仍引用老版本',
    period_type VARCHAR(16)     NOT NULL DEFAULT 'QUARTER' COMMENT '周期类型：MONTH/QUARTER/YEAR',
    sort_no     INT             NOT NULL DEFAULT 0 COMMENT '任务下报表顺序',
    status      TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    create_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_code_version (report_code, template_version)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='报表定义（国资委下发模板，按版本保存）';


-- ------------------------------------------------------------
-- 2. biz_indicator 指标字典（树形）
-- parent_id NOT NULL DEFAULT 0：根节点用 0，绝不能用 NULL
--   MySQL 唯一索引中 NULL 不参与比较，根节点存 NULL 会让唯一键对它失效
-- 唯一键是 (report_id, parent_id, indicator_code) 三段，不是 uk(indicator_code)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_indicator
(
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    report_id      BIGINT UNSIGNED NOT NULL COMMENT '所属报表',
    parent_id      BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '父节点ID，0=根节点',
    indicator_code VARCHAR(64)     NOT NULL COMMENT '指标编码，同一父节点下唯一',
    indicator_name VARCHAR(128)    NOT NULL COMMENT '指标名称',
    node_type      TINYINT         NOT NULL DEFAULT 2 COMMENT '节点类型：1分组(不可填) 2指标(可填)',
    data_type      TINYINT         NOT NULL DEFAULT 1 COMMENT '数据类型：1数值 2文本 3日期',
    unit           VARCHAR(16)              DEFAULT NULL COMMENT '单位：万元/人/%',
    decimal_places TINYINT         NOT NULL DEFAULT 2 COMMENT '小数位，转XML时格式化用',
    sort_no        INT             NOT NULL DEFAULT 0 COMMENT '同级顺序，按10/20/30留空',
    is_required    TINYINT         NOT NULL DEFAULT 0 COMMENT '是否必填：1是 0否',
    is_sensitive   TINYINT         NOT NULL DEFAULT 0 COMMENT '是否敏感指标（脱敏预留）：1是 0否',
    status         TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_report_parent_code (report_id, parent_id, indicator_code),
    KEY idx_report_parent_sort (report_id, parent_id, sort_no)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='指标字典（树形，全局统一）';


-- ============================================================
-- 二、任务层：上报任务 → 填报任务 → 填报数据 → 填报明细
-- ============================================================

-- ------------------------------------------------------------
-- 3. biz_report_task 上报任务
-- trigger_type + cron_expr 支持按月/周/年自动发放
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_report_task
(
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    task_code    VARCHAR(64)     NOT NULL COMMENT '上报任务编码',
    task_name    VARCHAR(128)    NOT NULL COMMENT '任务名称，如 2026Q1 国资上报',
    period VARCHAR (16) NOT NULL COMMENT '所属周期，如 2026Q1',
    trigger_type VARCHAR(16)     NOT NULL DEFAULT 'MANUAL' COMMENT '发放方式：MANUAL手动 CRON定时',
    cron_expr    VARCHAR(64)              DEFAULT NULL COMMENT '自动发放规则，如 0 0 9 1 * ?',
    deadline     DATETIME                 DEFAULT NULL COMMENT '上报截止时间',
    status       TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：1草稿 2已发布 3已完成',
    create_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_code (task_code),
    KEY idx_status_deadline (status, deadline)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='上报任务（一次上报活动）';


-- ------------------------------------------------------------
-- 3.1 biz_report_task_report 上报任务-填报表关联
-- 下发任务时勾选的填报表：一个上报任务可以选多张报表
-- 发布时只按这里勾选的报表派生 biz_fill_task，不再默认下发全部报表
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_report_task_report
(
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    report_task_id BIGINT UNSIGNED NOT NULL COMMENT '上报任务ID',
    report_id      BIGINT UNSIGNED NOT NULL COMMENT '报表ID（填报表）',
    create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_report (report_task_id, report_id),
    KEY idx_report (report_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='上报任务-填报表关联（任务勾选的报表）';


-- ------------------------------------------------------------
-- 4. biz_fill_task 填报任务
-- 同一次上报里同一张报表只有一条任务
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_fill_task
(
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    report_task_id BIGINT UNSIGNED NOT NULL COMMENT '上报任务ID',
    report_id      BIGINT UNSIGNED NOT NULL COMMENT '报表ID',
    deadline       DATETIME                 DEFAULT NULL COMMENT '填报截止时间',
    status         TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：1待填报 2填报中 3已完成',
    create_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_report (report_task_id, report_id),
    KEY idx_report (report_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='填报任务（上报任务×报表）';


-- ------------------------------------------------------------
-- 5. biz_fill_data 填报数据（全链路核心）
-- biz_status 是业务状态，与 Flowable 的流程状态严格分开
-- version 供 MyBatis-Plus @Version 乐观锁使用
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_fill_data
(
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    fill_task_id        BIGINT UNSIGNED NOT NULL COMMENT '填报任务ID',
    report_id           BIGINT UNSIGNED NOT NULL COMMENT '报表ID（冗余，便于按报表查询）',
    org_id              BIGINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '填报单位ID：当前单主体固定为1，为多单位预留',
    biz_status          TINYINT         NOT NULL DEFAULT 0 COMMENT '业务状态：0待填报 1待审批 2已退回 3待上报 4上报中 5已上报 6上报失败',
    process_instance_id VARCHAR(64)              DEFAULT NULL COMMENT 'Flowable流程实例ID',
    version             INT             NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    submit_time         DATETIME                 DEFAULT NULL COMMENT '提交审批时间',
    create_time         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_org (fill_task_id, org_id),
    KEY idx_org_status (org_id, biz_status),
    KEY idx_process_instance (process_instance_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='填报数据（填报单位×填报任务）';


-- ------------------------------------------------------------
-- 6. biz_fill_item 填报明细
-- value 统一存字符串，按 indicator.data_type 解释：
--   数值指标也能存 "1000.00"，转 XML 时按 decimal_places 格式化
--   比 DECIMAL 灵活（同一列要容纳数值/文本/日期三类指标）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_fill_item
(
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    fill_data_id BIGINT UNSIGNED NOT NULL COMMENT '填报数据ID',
    indicator_id BIGINT UNSIGNED NOT NULL COMMENT '指标ID',
    `value`      VARCHAR(512)    NOT NULL DEFAULT '' COMMENT '填报值，按指标 data_type 解释',
    create_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_data_indicator (fill_data_id, indicator_id),
    KEY idx_indicator (indicator_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='填报明细（指标级值）';


-- ============================================================
-- 三、上报层 + 技术表
-- ============================================================

-- ------------------------------------------------------------
-- 7. biz_report_record 上报批次（幂等核心）
-- batch_no 确定性生成，重试复用，绝不重建
-- 批次粒度 = 企业 × 填报任务：一张报表一个 XML 一个 Zip
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_report_record
(
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    batch_no      VARCHAR(64)     NOT NULL COMMENT '上报批次号 RPT_{fillDataId}_{yyyyMMdd}',
    fill_data_id  BIGINT UNSIGNED NOT NULL COMMENT '填报数据ID',
    report_status TINYINT         NOT NULL DEFAULT 0 COMMENT '上报状态：0处理中 1成功 2失败',
    file_url      VARCHAR(512)             DEFAULT NULL COMMENT '文件地址（Zip 或 MinIO 对象键）',
    error_msg     VARCHAR(512)             DEFAULT NULL COMMENT '失败原因',
    retry_count   INT             NOT NULL DEFAULT 0 COMMENT '重试次数',
    create_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_batch_no (batch_no),
    KEY idx_fill_data (fill_data_id),
    KEY idx_status_time (report_status, update_time)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='上报批次（幂等凭据）';


-- ------------------------------------------------------------
-- 8. sys_outbox 本地消息表（技术表）
-- 与业务事务同库同事务写入，由定时中继任务扫描发送
-- 同一 biz_key 可能有多条（重试），所以 biz_key 不加唯一索引
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_outbox
(
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    biz_key         VARCHAR(64)     NOT NULL COMMENT '业务键，此处为批次号',
    topic           VARCHAR(128)    NOT NULL COMMENT '消息主题',
    payload         TEXT            NOT NULL COMMENT '消息体，只放ID不放业务快照',
    status          TINYINT         NOT NULL DEFAULT 0 COMMENT '状态：0待发送 1已发送 2失败',
    retry_count     INT             NOT NULL DEFAULT 0 COMMENT '重试次数',
    next_retry_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '下次重试时间',
    create_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_status_next (status, next_retry_time)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='本地消息表（保证事务与消息最终一致）';


-- ------------------------------------------------------------
-- 9. file_artifact 文件产物（技术表，归 file-service 写）
-- object_key / file_name 允许为空：认领阶段只知道 batch_no，
-- 上传成功后才回写对象键，所以不能设 NOT NULL
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS file_artifact
(
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    batch_no    VARCHAR(64)     NOT NULL COMMENT '上报批次号',
    object_key  VARCHAR(512)             DEFAULT NULL COMMENT 'MinIO对象键，上传成功后回写',
    file_name   VARCHAR(255)             DEFAULT NULL COMMENT '文件名',
    file_size   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '文件大小（字节）',
    md5         CHAR(32)                 DEFAULT NULL COMMENT 'MD5校验值',
    status      TINYINT         NOT NULL DEFAULT 0 COMMENT '状态：0处理中 1成功 2失败',
    error_msg   VARCHAR(512)             DEFAULT NULL COMMENT '失败原因',
    create_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_batch_no (batch_no)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='文件产物（MinIO存储）';


-- ------------------------------------------------------------
-- 10. sys_user 系统用户（登录 + 角色，不开放注册，由管理员创建）
-- role: ADMIN 管理员 / APPROVER 审批员 / FILLER 填报员
-- org_id: 单填报主体固定为 1，仅为将来多租户预留，目前不做租户隔离
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user
(
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    username    VARCHAR(64)     NOT NULL COMMENT '登录账号',
    password    VARCHAR(100)    NOT NULL COMMENT '密码（BCrypt 哈希）',
    nickname    VARCHAR(64)     NOT NULL DEFAULT '' COMMENT '姓名/昵称',
    role        VARCHAR(16)     NOT NULL COMMENT '角色：ADMIN管理员 APPROVER审批员 FILLER填报员',
    org_id      BIGINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '所属单位ID：单主体固定1，为多租户预留',
    status      TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    create_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='系统用户（登录与角色）';


-- ------------------------------------------------------------
-- 11. biz_report_plan 报送计划（任务模板）
-- 与 biz_report_task（任务实例）分离：计划配置 cron，到点自动生成某一期的任务
-- period_type：MONTH 月度 / QUARTER 季度 / YEAR 年度
-- auto_publish：生成后是否自动发布（1 自动发布并生成填报数据；0 只生成草稿）
-- next_generate_time：下次生成时间，调度器按它扫描，生成后按 cron 推进
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_report_plan
(
    id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    plan_name          VARCHAR(128)    NOT NULL COMMENT '计划名称',
    period_type        VARCHAR(16)     NOT NULL COMMENT '周期类型：MONTH月度 QUARTER季度 YEAR年度',
    cron_expr          VARCHAR(64)     NOT NULL COMMENT '生成规则（Spring 6段 cron）',
    auto_publish       TINYINT         NOT NULL DEFAULT 1 COMMENT '生成后是否自动发布：1是 0否',
    status             TINYINT         NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    next_generate_time DATETIME                 DEFAULT NULL COMMENT '下次生成时间',
    create_time        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_status_next (status, next_generate_time)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='报送计划（任务模板，定时自动生成上报任务）';


-- ------------------------------------------------------------
-- 12. biz_report_plan_report 报送计划-填报表关联
-- 计划勾选的报表：自动生成任务时一并写入 biz_report_task_report
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_report_plan_report
(
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    plan_id     BIGINT UNSIGNED NOT NULL COMMENT '报送计划ID',
    report_id   BIGINT UNSIGNED NOT NULL COMMENT '报表ID（填报表）',
    create_time DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_plan_report (plan_id, report_id),
    KEY idx_report (report_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='报送计划-填报表关联';


-- ============================================================
-- 执行后自检（手工跑，别写进脚本）
-- ------------------------------------------------------------
-- show tables from report_db;           -- 应看到 13 张表
-- show tables from nacos;               -- 不应出现 biz_*
-- show create table biz_indicator\G     -- 确认 parent_id 是 NOT NULL DEFAULT 0
-- show index from biz_indicator;        -- 确认唯一键是 (report_id, parent_id, indicator_code)
-- show create table biz_report_record\G -- 确认 uk_batch_no
-- ============================================================
