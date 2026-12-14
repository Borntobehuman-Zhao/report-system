# report-system 后续实施路线（v1.0）

> 来源：DeepSeek 对话《五年空窗快速回归 Java》（2026-12-03 导出）
> 定位：**个人重构验证项目**，业务逻辑来自真实工作经历（国资监管数据填报/上报），技术栈换成 Spring Boot 3。
> 本文只做计划，不含任何代码改动。所有"待确认"项在第 10 节。
> **配套**：`docs/STUDY-PLAN.md` 是逐周的手动实操与复习节奏，本文答案"做成什么样"，那份答案"每天学什么、写什么"。

---

## 一、计划的目标（三句话说清）

1. **技术目标**：在现有三模块骨架上，跑通一条能演示的微服务链路 —— 创建填报任务 → Flowable 审批完成 → 业务状态 CAS 推进 → 本地消息表投递 → 文件服务生成 XML/Zip → MinIO 上传 → 结果回写。
2. **表达目标**：每个技术点都对应一段能讲 2 分钟的口述稿，且有截图/EXPLAIN/录屏作证据。面试讲的是"我为什么这么拆"，不是"我用了什么框架"。
3. **边界目标**：不加 Seata、不上 K8s、不拆第四个服务、不做前端。所有超出这条链路的想法，记进"后续可做"而不是现在做。

---

## 二、现状盘点（截至 2026-12-03）

### 已有

| 项 | 状态 | 说明 |
|---|---|---|
| Maven 父工程 | ✅ | Boot 3.5.16 / Java 17 / SCA 2025.0.0.0 / Spring Cloud 2025.0.0 |
| 三模块骨架 | ✅ | `report-gateway`(9000) / `report-file-service`(9001) / `report-core-service`(9002) |
| Nacos 注册+配置 | ✅ | 三服务均已接入，配置全部外置到 Nacos（`config-import` 方式） |
| 日志 | ✅ | Log4j2 统一收口，Nacos 客户端 logger 在 `log4j2.xml` 内单独降级（WARN / NotifyCenter OFF） |
| Docker Compose | ✅ 部分 | MySQL 8.0.30(3307) + Nacos v3.0.3(8080/8848/9848)，**仅这两个** |
| 启动联动 | ✅ | `spring-boot-docker-compose`，`lifecycle-management: start-only` |

### 缺的（就是这份计划要补的）

| 缺口 | 影响 |
|---|---|
| 没有业务库和业务表 | 一切都是空壳，接口无数据可返回 |
| 没有持久层（MyBatis-Plus） | 无法做 CAS 条件更新、乐观锁 |
| 没有 Flowable | 流程状态无处安放，"状态解耦"这个核心叙事没有载体 |
| 没有 RocketMQ / Redis / MinIO | 异步链路、锁、文件存储都缺 |
| 没有 outbox、幂等、补偿 | 事务边界和幂等是面试主战场，目前零代码 |
| 没有业务代码（只有一个启动类） | 无法演示 |
| README / 演示脚本 / 录屏 | 面试拿不出"近期证据" |

---

## 三、目标形态

### 3.1 最终链路（一条，不多做）

```
① POST /api/core/fill/{id}/submit        提交填报（biz_status: 0 待填报 → 1 待审批）
        │  同事务：biz_fill_data 落库 + biz_fill_item 落库 + 启动 Flowable 实例
        ▼
② Flowable 审批（userTask: 部门审批）
        │  TASK_COMPLETED 监听器 → CAS 推进 biz_status: 1 → 3 待上报 / 退回 → 2 已退回
        ▼
③ POST /api/core/report/{fillDataId}/submit-report   触发上报
        │  @Transactional：insert biz_report_record(处理中, batch_no 唯一) 
        │                + CAS biz_status 3→4 上报中
        │                + insert sys_outbox(待发送)
        ▼
④ OutboxRelayJob（@Scheduled 5s）扫待发送 → 发 MQ `report-file-generate` → 标记已发送
        ▼
⑤ report-file-service 消费（幂等认领 file_artifact，batch_no 唯一）
        │  Feign 回查 core 拿报文数据 → 生成 XML（指标编码为标签）→ Zip
        │  → 上传 MinIO(bucket: report-files) → 短事务回写 file_artifact
        │  → Feign 回调 core `/internal/report/{batchNo}/result`
        ▼
⑥ core 短事务：biz_report_record 处理中→成功 / 失败 + biz_status 4→5 已上报 / 6 上报失败
        ▼
⑦ ReportCompensationJob（@Scheduled 1min）扫"处理中"超 5 分钟的记录 → 重新投递
```

**这一条链路覆盖的面试考点**：状态机与 CAS、本地事务边界、本地消息表、MQ 幂等消费、外部 IO 可补偿、服务边界与数据归属。全部来自对话里的设计，没有新造概念。

### 3.2 数据归属（面试必答的一条边界）

| 表 | 归属服务 | 说明 |
|---|---|---|
| `biz_report` 报表定义 | core | 国资委下发的报表模板（大字报表、资产负债表…） |
| `biz_indicator` 指标字典（树） | core | **全局统一下发**，不按企业拆分；`parent_id NOT NULL DEFAULT 0`，`node_type` 1=分组 / 2=指标 |
| `biz_report_task` 上报任务 | core | 一次上报活动（2026Q1），含发放规则：手动 / 定时（cron） |
| `biz_fill_task` 填报任务 | core | 上报任务 × 报表，`uk(report_task_id, report_id)` |
| `biz_fill_data` 填报数据 | core | 填报任务 × 企业，冗余 `report_id` 便于按报表查询 |
| `biz_fill_item` 填报明细 | core | 指标级值，`uk(fill_data_id, indicator_id)` |
| `biz_report_record` 上报批次 | core | 批次粒度 = **企业 × 填报任务**（一张报表一个文件） |
| `sys_outbox` 本地消息表 | core | 技术表 |
| `file_artifact` 文件产物 | file | 技术表 |
| `ACT_*` / `FLW_*` | Flowable | 引擎表 |

**三条设计前提（业务给定，不是拍脑袋）**

1. **指标字典全局统一**：指标由国资委统一发放，所有企业共用一套模板，所以字典表不带 `org_id`。"每企业一份指标"会让系统失去通用性。
2. **批次粒度取"企业 × 填报任务"**：一张报表生成一个 XML、一个 Zip。Zip 是国资委对接系统的硬性要求（历史原因），不是我们选的。
3. **上报任务支持自动发放**：`biz_report_task` 带 `cron_expr`，按月/周/年自动生成。最小链路先用手工触发，字段先留好。

**暂不做但要在面试里能提**：数据脱敏（`biz_indicator` 预留 `is_sensitive` 标记）、上报前安全检查（校验值域/合规性）。这两块最小链路不实现，讲清"预留了位置、知道怎么加"即可。

**原则**：一个服务只写自己的表。file-service **不直连 core 的业务表**，报文通过 Feign 拉、结果通过 Feign 回调。这条边界就是"旧系统按模块拆、状态归属没拆干净"的反面教材对照。

### 3.3 业务状态机（`biz_status`，只增不改语义）

| 值 | 含义 | 合法后继 |
|---|---|---|
| 0 | 待填报 | 1 |
| 1 | 待审批 | 2 / 3 |
| 2 | 已退回 | 1 |
| 3 | 待上报 | 4 |
| 4 | 上报中 | 5 / 6 |
| 5 | 已上报 | —（终态，重报需新建批次并回到 3） |
| 6 | 上报失败 | 4（重试） |

**注意**：0/1/2 由"人"推进（提交/审批），3/4/5/6 由"系统"推进（定时/消息/回调）。流程状态（谁该处理）在 Flowable，业务状态（数据本身能不能上报）在业务表，两者只通过监听器 + CAS 单向同步。

---

## 四、关键设计决策（先定，避免中途返工）

| # | 决策 | 选择 | 理由（也是面试要讲的话） |
|---|---|---|---|
| D1 | 流程引擎 | **Flowable 7.1.0**，用 `flowable-spring-boot-starter-process`（不要全家桶） | 与对话一致；`-process` 只带 BPMN 引擎，依赖体积和冲突面都小。7.x 基线 JDK17 + Jakarta，与 Boot 3.5 同代 |
| D2 | Flowable 库位置 | **同库不同前缀**（`report_db` 内 `ACT_*`） | 多数据源会显著增加调试成本；面试画 ER 图时直接说"ACT_ 开头的 40 张表是引擎的，不画"，更干净 |
| D3 | 持久层 | MyBatis-Plus 3.5.9+（`mybatis-plus-spring-boot3-starter`） | CAS 用原生 `update ... where biz_status=#{from}`，MP 的 `updateById` 做不到条件更新，必须手写 Mapper |
| D4 | MQ | RocketMQ，客户端用 `org.apache.rocketmq:rocketmq-spring-boot-starter:2.3.4`，**不用 SCA 的 rocketmq starter** | SCA 2023 之后对该 starter 支持弱化，直接用官方 starter 更稳；4.x 客户端可连 5.x Broker |
| D5 | 消息内容 | **只传 ID**：`{batchNo, fillDataId, taskId}` | 消息体不携带业务快照，避免"消息里是旧数据、库里是新数据"；消费端回查保证读到最新。这是服务边界清晰的体现 |
| D6 | 幂等键 | `batch_no = RPT_{fillDataId}_{yyyyMMdd}`，**首次触发时生成并落库，之后所有重试复用** | 确定性生成是唯一索引生效的前提；随机批次号 = 唯一索引形同虚设（对话里已踩过这个坑） |
| D7 | 消息可靠性 | **本地消息表（outbox）+ 定时中继**，不用事务消息 | 成本低、可讲透；"先提交业务再发消息会丢"这个漏洞用 outbox 一句话讲清 |
| D8 | 事务边界 | 入口只做"认领 + 状态推进 + 写 outbox"；XML/Zip/上传全部在事务外，第二短事务回写 | 长事务锁行 + 外部 IO 不可回滚，是两个必须避开的坑 |
| D9 | 文件存储 | MinIO，但抽象 `FileStorage` 接口 | 卡住时能 5 分钟切成本地磁盘，不阻塞演示 |
| D10 | 鉴权 | 网关做最小 JWT 校验 + `X-User-Id` 透传，**不做完整 RBAC** | 西安 JD 里 RBAC 是项目1的事；这里只需要证明"网关能做统一鉴权" |

### 端口规划（2026-12-03 已调整并落地，commit `c213d75`）

| 组件 | 端口 | 备注 |
|---|---|---|
| gateway | 9100 | 已改，原 9000 |
| file-service | 9101 | 已改，原 9001 |
| core-service | 9102 | 已改，原 9002 |
| Nacos | 8080 / 8848 / 9848 | 已占用 |
| MySQL | 3307 → 3306 | 已占用 |
| **MinIO API** | **9000** | 默认端口，原被 gateway 占用，现已空出 |
| **MinIO Console** | **9001** | 默认端口，原被 file-service 占用，现已空出 |
| Redis | 6380 → 6379 | 避开本机可能已有的 6379 |
| RocketMQ NameServer | 9876 | |
| RocketMQ Broker | 10911 / 10909 | |

> 应用侧统一挪到 91xx，把 9000/9001 让给 MinIO 的默认端口 —— 这样 compose 里 MinIO 不用改任何参数。若本机 9000/9001 已被别的程序占用，MinIO 回退到 9200/9201。

---

## 五、实施阶段（P0–P9，每个阶段都有"能拿出手"的产出）

> 投入假设：每天 3–4 小时有效时间。标 ⭐ 的是必做，标 ○ 的是时间富余再做。

### P0 现状收口（0.5 天）⭐

- [ ] 把当前未提交改动收进一个 commit（`log4j2.xml` ×3、`config/`、`docs/`）
- [ ] `.gitignore` 补 `logs/`、`target/`、`.env`、`.idea/`（`logs/csp` 里的 sentinel 日志是历史残留，清掉）
- [ ] 拆分 compose 意图：`docker-compose.yml` 只放**基础设施**，应用容器后续单独文件
- [ ] 写 `README.md` 第一版：架构图占位、启动三步、端口表
- [ ] 确认 Nacos 上三个 `*.yaml` 配置的数据源其实还没配 —— 这一步要顺手补上（见 P1）

**验收**：`git log` 干净，`docker compose up -d` 能起 mysql+nacos，三个服务能注册上。

---

### P1 数据层落地（1 天）⭐

- [ ] 在 `mysql-init/report_db.sql` 里写 9 张表 DDL（见 3.2）+ 索引，**这是业务 DDL 的唯一来源**
  - 空数据卷时：容器初始化会按字母序自动执行（`mysql-schema.sql` → `report_db.sql`），即 `down -v` 后一键重建全库
  - 已有数据卷时：init 不会重跑，改动后手工执行**同一个文件**
  - 脚本必须自带 `CREATE DATABASE IF NOT EXISTS report_db;` + `USE report_db;`，否则会建到 `nacos` 库
  - 全部用 `CREATE TABLE IF NOT EXISTS`，保证可反复执行
- [ ] 手工执行：`docker exec -i nacos-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD"' < mysql-init/report_db.sql`
  - 关键索引：`biz_report_record.uk_batch_no`、`file_artifact.uk_batch_no`、`biz_fill_data.uk_task_org(fill_task_id, org_id)`、`biz_fill_item.uk_data_indicator(fill_data_id, indicator_id)`
  - 所有表带 `create_time` / `update_time`，`biz_fill_data` 带 `version int`
- [ ] **注意**：`nacos-mysql-data` 卷已存在，`docker-entrypoint-initdb.d` **不会重跑**。用 Navicat（127.0.0.1:3307）或 `docker exec` 手工执行一次，并在 README 记下这个坑
- [ ] core-service 引入 MyBatis-Plus + mysql-connector-j，在 Nacos 的 `report-core-service.yaml` 里配数据源（`allowPublicKeyRetrieval=true&useSSL=false&serverTimezone=Asia/Shanghai`）
- [ ] 配置类：分页插件、乐观锁插件、`MetaObjectHandler` 自动填充时间
- [ ] 生成 7 张表的 Entity / Mapper / Service（MP 代码生成器，生成后手工加 `@Version`、`@TableLogic`）
- [ ] 手写两个**必须手写**的 Mapper 方法：
  - `int casStatus(@Param("id") Long id, @Param("from") Integer from, @Param("to") Integer to)`
  - `int casReportStatus(@Param("batchNo") String batchNo, @Param("from") Integer from, @Param("to") Integer to)`

**验收**：`GET /core/indicator/list` 能从 `report_db` 读到数据（先手工插 3 条）。
**面试产出**：一张 5 张业务表的 ER 图（手画/ProcessOn），能指着说"这张表为什么有 version"。

---

### P2 业务骨架 + 状态机（1.5 天）⭐

- [ ] 包结构：`zyx.report.reportcoreservice.{config, common, indicator, task, fill, report, mq, job}`
- [ ] `common`：`Result<T>`、`BizException`、`ErrorCode`、`GlobalExceptionHandler`
- [ ] `BizStatus` 枚举 + 迁移白名单（静态 Map<from, Set<to>>），在 Service 层校验，非法迁移抛 `BizException`
- [ ] 指标 CRUD（`/api/core/indicator`）：新增/列表/详情
- [ ] 填报任务 CRUD（`/api/core/task`）：创建任务、按周期生成填报数据（`biz_fill_data` 初始 `biz_status=0`）
- [ ] 填报提交（`/api/core/fill/{id}/submit`）：写 `biz_fill_item`（指标编码→值），CAS `0→1`
- [ ] 并发验证接口：`POST /api/core/fill/{id}/concurrent-test?n=10`，内部起 10 线程抢同一个 CAS，返回成功/失败计数

**验收**：并发测试接口跑 10 并发，只有 1 个成功推进，其余返回"状态已变更"。
**面试产出**：**"多用户并行怎么保证状态一致"** 2 分钟口述稿 + 一次并发测试的日志截图（`affected rows = 0`）。

---

### P3 Flowable 7 接入（1.5 天）⭐

- [ ] core-service 引入 `flowable-spring-boot-starter-process:7.1.0`
- [ ] 配置：`flowable.database-schema-update=true`（仅 dev）、`async-executor-activate=false`（先关，减少线程与启动噪音）、`history-level=audit`
- [ ] **已知坑**：Flowable 7 需要一个名为 `applicationTaskExecutor` 的线程池 Bean。若与 Boot 自动配置冲突（启动报循环依赖 / 找不到 Bean），优先关 `async-executor-activate`，不行再显式定义同名 Bean
- [ ] 画 BPMN：`src/main/resources/processes/fill-approval.bpmn20.xml`
  ```
  start → userTask[deptApprove 部门审批] → exclusiveGateway
        → approved → end(approved)
        → rejected → end(rejected)
  ```
- [ ] 启动流程：提交填报时 `runtimeService.startProcessInstanceByKey("fillApproval", String.valueOf(fillDataId), vars)`，把 `process_instance_id` 回写 `biz_fill_data`
- [ ] 监听器 `FillTaskCompletedListener implements FlowableEventListener`，订阅 `TASK_COMPLETED`：
  - 取 `businessKey` → `fillDataId`
  - `approved` 节点：CAS `1→3`；`rejected` 节点：CAS `1→2`
  - CAS 返回 0 时**只记 warn 不抛异常**（流程已完成是既成事实，抛异常会回滚流程，属于典型的"用错补偿方式"）
- [ ] 待办查询 `/api/core/todo?userId=`：`taskService.createTaskQuery().taskAssignee(userId)` → 拿 businessKey 批量查 `biz_fill_data`
- [ ] 审批接口 `/api/core/fill/{id}/approve?pass=true|false`：`taskService.complete(taskId, vars)`

**验收**：提交 → 待办里能看到 → 审批通过 → `biz_status` 变 3；审批退回 → 变 2。Flowable 的 `ACT_RU_TASK` 与业务表状态能对上。
**面试产出**：**"为什么让 Flowable 只管流程、业务表自己管状态"** 2 分钟口述稿 + `ACT_*` 表与业务表关联的截图。

---

### P4 上报幂等 + 本地消息表（1.5 天）⭐

- [ ] `BatchNoGenerator`：`RPT_{fillDataId}_{yyyyMMdd}`；**同一 fillData 当天只生成一次**，已存在则复用（这是确定性幂等的关键）
- [ ] `POST /api/core/report/{fillDataId}/submit-report` 入口事务：
  ```
  @Transactional
  1. 查 biz_report_record by batch_no
     - 成功 → 直接返回上次结果（幂等读）
     - 处理中 → 返回"处理中，请稍后查询"（不重复执行）
  2. insert biz_report_record(batch_no, 处理中)     ← 唯一索引兜底，捕获 DuplicateKeyException
  3. casStatus(fillDataId, 3, 4)                   ← 返回 0 抛异常回滚（认领与状态推进必须同生共死）
  4. insert sys_outbox(batch_no, topic, payload, 待发送)
  ```
- [ ] `OutboxRelayJob`：`@Scheduled(fixedDelay=5000)` 扫 `status=待发送 and next_retry_time<=now` 前 100 条 → 发送 → 成功标记已发送，失败 `retry_count++`、`next_retry_time=now+backoff`
- [ ] `ReportCompensationJob`：`@Scheduled(fixedDelay=60000)` 扫 `report_status=处理中 and update_time < now()-5min` → 重新插一条 outbox（**不新建 batch_no**）
- [ ] 手动重试接口 `POST /api/core/report/{batchNo}/retry`
- [ ] 日志：每次认领/跳过/接管都打一行带 `batchNo` 的 INFO，用于演示"重复请求被拦住"

**验收**：连续调用上报接口 5 次 → 只产生 1 条 `biz_report_record`、1 条 outbox、`biz_status` 只推进一次；把 outbox 发送人为改失败 → 中继任务按退避重发。
**面试产出**：**"超时重试怎么不重复上报"** + **"事务边界怎么划"** 两段口述稿（对话里已有初稿，改成你自己踩坑的版本）。

---

### P5 MQ + 文件服务（2 天）⭐

**基础设施**
- [ ] compose 增：`redis:7-alpine`(6380)、`apache/rocketmq:5.3.2`（namesrv + broker）、`minio/minio`(9100/9101)
- [ ] RocketMQ broker 必须设 `brokerIP1=<本机局域网 IP>`，否则宿主机上的客户端连不上（这是最常见的"消息发出去了但消费不到"）
- [ ] MinIO 启动后建 bucket `report-files`（或用 `mc` 初始化容器）

**core 侧**
- [ ] 引入 `rocketmq-spring-boot-starter:2.3.4`，配置 nameserver；`OutboxRelayJob` 用 `RocketMQTemplate.syncSend("report-file-generate", msg, 3000)`
- [ ] 内部接口 `/internal/fill-data/{id}/payload`：返回 `{taskName, companyName, period, items:[{code, value}]}`，供 file-service 回查
- [ ] 结果回调接口 `/internal/report/{batchNo}/result`：短事务 `casReportStatus(处理中→成功/失败)` + `casStatus(4→5/6)`，写 `file_url` / `error_msg`

**file 侧**
- [ ] `@RocketMQMessageListener(topic="report-file-generate", consumerGroup="report-file-consumer")`，`consumeMode=CONCURRENTLY`
- [ ] 消费逻辑三步（与 core 入口同构，体现"幂等是通用模式"）：
  1. 认领：`insert file_artifact(batch_no, 处理中)`，唯一冲突则查状态（成功直接 ACK；处理中超时则 CAS 接管；未超时回 `RECONSUME_LATER`）
  2. 外部操作：Feign 拉 payload → `XmlBuilder`（指标编码做标签，`value` 做文本，转义）→ `ZipOutputStream` 打包 → `minioClient.putObject`
  3. 回写：短事务更新 `file_artifact(成功, object_key, size, md5)` → Feign 回调 core
- [ ] 失败策略：`maxReconsumeTimes=3`，超过进 `%DLQ%report-file-consumer`，日志打 ERROR + 交补偿任务
- [ ] `FileStorage` 接口 + `MinioFileStorage` 实现（D9 的退路）

**验收**：`curl` 触发上报 → 30 秒内 MinIO 里出现 `{batchNo}/xxx.zip` → `biz_status=5` → 下载 zip 解开能看到结构正确的 XML。
**面试产出**：**"消息不丢、不重、可补偿"** 一条链路图 + MinIO 里的文件截图 + 消费日志截图。

---

### P6 网关与链路串联（1 天）⭐

- [ ] Nacos 的 `report-gateway.yaml` 配路由（**放 Nacos 不放本地**，这是"配置外置"的实证）：
  - `/api/core/**` → `lb://report-core-service`，`StripPrefix=2`
  - `/api/file/**` → `lb://report-file-service`，`StripPrefix=2`
- [ ] 全局过滤器：写 `X-Trace-Id`（UUID 短码）、写 `X-User-Id`（从 JWT 解析，dev 下允许固定 token）
- [ ] core/file 加 `TraceIdFilter`（读 header 塞 MDC，log4j2 pattern 输出 traceId）
- [ ] CORS 配置
- [ ] Feign 调优：`connectTimeout=2000`、`readTimeout=10000`、**关闭重试**（重试交给 outbox/补偿，不留两套语义）

**验收**：全部请求从 9000 进，`/api/core/...`、`/api/file/...` 都能通；日志里同一条请求的 traceId 跨两个服务一致。
**面试产出**：**"网关在这一层做什么"** + **"Feign 超时和重试你怎么设"** 两段口述。

---

### P7 Redis：缓存与分布式锁（1 天）⭐

- [ ] `redisson-spring-boot-starter`（3.4x）
- [ ] 待办列表缓存：`todo:{userId}:{page}:{size}`，TTL 60s；审批完成时主动 `delete`（Cache Aside：先更 DB 再删缓存）
- [ ] 分布式锁：`lock:report:{fillDataId}`，`tryLock(0, 30, SECONDS)`，用于"同一填报数据不允许并发触发上报"；拿不到锁直接返回"正在处理中"
- [ ] 缓存穿透演示：查不存在的 userId → 空值缓存 30s（重复请求不再打库，日志可见）
- [ ] **写一段对比结论放进 README**：这里用 Redisson 锁，是因为"锁防的是并发触发"，而批次号唯一索引防的是"重复投递"，两者层次不同 —— 这句话是加分项

**验收**：两次并发触发同一 fillData，一次成功一次被锁拒绝；缓存命中前后日志对比。
**面试产出**：**"分布式锁和唯一索引你选哪个"** 的口述（答案是"都要，但职责不同"）。

---

### P8 MySQL 优化实证（0.5 天）⭐

- [ ] 造数脚本：`biz_fill_data` / `biz_report_record` 各 10 万行（存储过程或 Python 生成 SQL）
- [ ] 构造慢查询：`where org_id=? and biz_status in (3,4) order by update_time desc limit 20`（无联合索引）
- [ ] `EXPLAIN` 记录：`type=ALL`、`rows=10w`、`Extra=Using filesort`
- [ ] 加索引 `idx_company_status_time(org_id, biz_status, update_time)` → 再 `EXPLAIN`：`type=ref`、`rows<100`、`Using index condition`
- [ ] 实测耗时：`SET profiling=1` 或直接 `SELECT BENCHMARK`，记 before/after 毫秒数
- [ ] 可选 ○：深翻页 `limit 100000,20` 改延迟关联
- [ ] 结论写进 `docs/sql-optimization.md`：一条 SQL、两次 EXPLAIN、两个耗时数字

**验收**：有一份能截图对比的记录（没有数字的优化等于没优化）。
**面试产出**：**"一条慢 SQL 你怎么定位、怎么改、怎么验证"** —— 这是西安 JD 的高频题，必须带数字讲。

---

### P9 部署、演示与交付（1 天）⭐

- [ ] 每个模块 `Dockerfile`（多阶段：`maven:3.9-eclipse-temurin-17` 构建 → `eclipse-temurin:17-jre` 运行）
- [ ] `docker-compose.app.yml`：infra + 三个应用容器（`depends_on` + healthcheck）
- [ ] `scripts/up.sh` / `down.sh` / `demo.sh`：`demo.sh` 用 curl 把整条链路串一遍并打印关键状态
- [ ] `README.md` 定稿：架构图、端口表、启动三步、演示步骤、已知坑（init 脚本不重跑 / brokerIP1 / MinIO 端口）
- [ ] **录 3 分钟演示视频**：启动 → 提交填报 → 审批 → 触发上报 → MinIO 文件 → 状态变已上报 → 展示一次重复请求被拦
- [ ] 整理"证据包"目录 `docs/evidence/`：ER 图、链路图、并发日志、EXPLAIN 对比、MQ 消费日志、MinIO 截图、录屏

**验收**：换一台机器，照 README 能起得来；录屏不用剪辑也能看懂。
**面试产出**：整套"我近期真的在写代码"的物证。

---

### P10 可选增强（时间富余再做）○

| 项 | 成本 | 价值 | 建议 |
|---|---|---|---|
| JimuReport `ISubmitHandler` demo | 0.5–1 天 | 补齐"复杂填报表格"的行业叙事 | **单独建仓库/分支做**，不要塞进主工程（依赖重、易与 SCA 冲突） |
| Sentinel 限流 | 0.5 天 | JD 里出现但非硬性 | 只在 README 提一句"预留"，不实现 |
| JMeter/wrk 压测 | 0.5 天 | 上报接口 QPS 数据 | 有时间再做，别为此改架构 |
| 短链项目复盘稿 | 0.5 天 | 对话里已降级为配菜 | 只写口述稿，不写代码 |

---

## 六、时间编排（对齐求职周次）

> 假设第 1 周收尾在 12/08，第 2 周起 12/09。

| 时间 | 阶段 | 本周必须产出 | 对应求职动作 |
|---|---|---|---|
| 12/03–12/08（W1 收尾） | P0 + P1 + P2 | 库表能查、并发 CAS 演示成功 | 简历里"近期技术实践"先写"Spring Boot 3 微服务骨架 + Nacos"，**只写已完成的** |
| 12/09–12/15（W2） | P3 + P4 | Flowable 审批闭环 + 幂等/outbox 演示 | 问题银行补 5 题（事务边界、幂等、CAS 失效场景） |
| 12/16–12/22（W3） | P5 + P6 | MQ → 文件 → MinIO 全链路通；网关串起来 | 开始投 3–5 家练手公司（KPI 是"去了"，不是"过了"） |
| 12/23–12/29（W4） | P7 + P8 + P9 | 锁/缓存、EXPLAIN 数字、录屏 + README | 简历定稿，Docker 部署写进"近期技术实践" |
| 12/30–01/05（W5） | 叙事固化 | 4 段口述稿（状态解耦 / 幂等 / 事务边界 / 慢 SQL）+ 模拟面试 | 正式投递，前 3 场只收集问题 |
| 01/06 起 | 投递迭代 | 每次面试补问题银行 | 内推 > 驻场外包 > 本土中小软件 |

**如果落后了**：先砍 P10 → 再砍 P7 的缓存（保留锁）→ 再砍 P8 的造数规模（1 万行也能讲）→ **绝不砍 P4/P5**（那是叙事核心）。

---

## 七、完成定义（DoD，逐条打勾才算做完）

- [ ] `docker compose up -d` 一条命令拉起 6 个容器（mysql/nacos/redis/rocketmq×2/minio），全部 healthy
- [ ] 三个服务启动后在 Nacos 服务列表里可见，配置从 Nacos 读取（本地无数据源配置）
- [ ] 一条 curl 链路：建任务 → 提交填报 → 审批通过 → 触发上报 → 文件生成 → 状态=已上报
- [ ] 重复触发 5 次上报，DB 里只有 1 条 record，`biz_status` 只前进一次
- [ ] 人为让 MQ 消费失败，3 次重试后进死信，补偿任务能兜住
- [ ] 两份 EXPLAIN 对比 + 两个耗时数字
- [ ] README 能让陌生人 10 分钟跑起来
- [ ] 3 分钟录屏
- [ ] 4 段口述稿各能不看稿讲完，且每段都有"我当时踩的坑"

---

## 八、风险与预案

| # | 风险 | 触发信号 | 预案 |
|---|---|---|---|
| R1 | 业务表没建出来 / 建到了 `nacos` 库 | `Table doesn't exist`，或在 `nacos` 库里看到 `biz_*` | 手工执行 `mysql-init/report_db.sql`（脚本幂等）；执行前确认文件里有 `USE report_db` |
| R2 | 端口冲突（MinIO 9000/9001 与 gateway/file 撞） | 容器起不来 / 访问串台 | MinIO 固定 9100/9101 |
| R3 | RocketMQ 消费者收不到消息 | 生产成功但无消费日志 | 设 `brokerIP1`，`docker logs` 看 broker 注册地址 |
| R4 | Flowable 与 Boot 3.5 的线程池/Jackson 冲突 | 启动报 `applicationTaskExecutor` / 序列化异常 | 关 `async-executor-activate`；Flowable 版本提到 7.1.0 |
| R5 | SCA 2025 与 Flowable/RocketMQ starter 版本打架 | `NoSuchMethodError` / `ClassNotFoundException` | 父 POM 显式 `dependencyManagement` 锁版本；必要时把 Flowable 有关依赖排除 `spring-boot-starter` |
| R6 | Lombok 与 Boot 3.5 不兼容 | 编译期注解不生效 | Lombok 提到 1.18.34+ |
| R7 | 时间超支（最常见） | W3 结束 P5 还没通 | 按第六节的砍单顺序砍，**不砍核心链路** |
| R8 | 陷入"再拆一个服务更好"的诱惑 | 想加"流程服务""填报服务" | 记住对话结论：**服务按状态归属拆，不按模块拆**；两个服务足够讲清边界 |

---

## 九、明确不做（写下来是为了抵抗诱惑）

- ❌ Seata / 分布式事务框架 —— 本地消息表 + 幂等就是你的答案，而且更能讲清
- ❌ K8s —— Docker Compose 足够，JD 里 K8s 只有 1/19
- ❌ 分库分表 —— 1/19 家要求，只在短链口述里带一句
- ❌ 第四个微服务 —— 拆得越碎，边界越难讲圆
- ❌ 前端页面 —— 用 curl / Apifox，把时间留给链路
- ❌ 完整 RBAC / Spring Security 全家桶 —— 网关最小鉴权即可
- ❌ JVM 调优、Netty —— 3/19 和 0/19，投入产出比最低

---

## 十、待你确认的 4 个决策点（确认后计划才算锁定）

1. **Flowable 是否确定用真实引擎？** 备选是"手写状态机 + 待办表"（省 1 天，但丢掉"流程引擎"这个 JD 关键词）。我按"用 Flowable"排的计划。
2. **file-service 是否接受"不直连业务库、全部走 Feign 回查"？** 这是边界最干净的做法，但会多两个内部接口。备选是共享 `report_db`（快，但面试被问"服务边界"时要解释）。
3. **MinIO 是否必做？** 若想省半天，可先用本地磁盘 + `FileStorage` 接口，面试时说"存储层做了抽象，可切对象存储"。
4. **面试投递起点**：W3 结束（12/22）就开始投练手公司，还是等 W4 录屏做完？我建议 W3 就投 —— 前几场的 KPI 是收集问题。

---

## 附：技术点 → 口述稿 → 证据 对照表

| 技术点 | 一句话结论（口述开场） | 证据 |
|---|---|---|
| 状态解耦 | "旧系统最别扭的不是待办，是流程状态和业务状态绑在一个 status 上" | ER 图 + `ACT_RU_TASK` 与 `biz_fill_data` 对照截图 |
| 状态 CAS | "条件更新不是幂等，它只保证并发不冲突" | 并发测试日志（9 失败 1 成功，affected rows=0） |
| 幂等三层 | "批次号确定性生成 + 唯一索引认领 + 状态机条件接管" | 重复请求 5 次只 1 条记录的 DB 截图 |
| 事务边界 | "本地事务只包数据库，外部 IO 用状态机 + 补偿" | 代码里两个 `@Transactional` 的边界截图 |
| 消息可靠 | "先提交再发消息会丢，所以用本地消息表" | outbox 表状态流转截图 + 死信日志 |
| 慢 SQL | "先看 EXPLAIN 的 type 和 rows，再决定加什么索引" | 两份 EXPLAIN + 两个耗时 |
| 服务边界 | "按模块拆不够，要按状态归属拆" | 链路图 + 数据归属表 |

---

_变更记录：2026-12-03 初版，基于 DeepSeek 对话导出内容与项目当前代码状态整理。_
