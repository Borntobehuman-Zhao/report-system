# report-system 项目约定

## 表达与文档

- **所有图必须带中文标注**：ER 图、架构图、时序图、链路图的实体名/字段名/说明，除代码标识符外一律配中文。用户明确要求过，不要只给英文。
- ER 图优先分链路拆成多张（如「填报侧」「上报侧」），不要硬塞一张大图。
- 文档语言：简体中文；代码、SQL、配置里的关键字保持英文。

## 工程约定

- **单填报主体交付**：系统卖给一家企业（集团子公司数据由母公司汇总后录入，不建多主体）。`biz_fill_data.org_id` 固定为 1，仅为将来多单位预留；`biz_report_task` 是企业自己配置的报送计划（不是监管方下发）。
- 报表模板按版本保存（`biz_report.template_version`，唯一键 `(report_code, template_version)`），国资委改版时新增一条，老任务继续引用老版本。
- 业务 DDL 的**唯一来源**是 `mysql-init/report_db.sql`：自带 `CREATE DATABASE IF NOT EXISTS report_db` + `USE report_db`，空卷时随容器初始化自动执行（字母序在 `mysql-schema.sql` 之后，种子数据 `seed-data.sql` 在最后）；已有卷时不重跑，改结构要**手工执行同一文件**。不要另建第二份 SQL 副本。
- DDL 用 `CREATE TABLE IF NOT EXISTS`，保证可反复手工执行。
- 应用端口固定 9100(gateway) / 9101(file) / 9102(core)，9000、9001 留给 MinIO。
- `spring.docker.compose.enabled=false`：关闭 Boot 对 compose 的接管，避免它把容器 `MYSQL_DATABASE` 注入成数据源。启动顺序：先 `docker compose up -d`，再起服务。
- 三个模块的 `log4j2.xml` 是三份拷贝，改日志级别要同步改三处。
- Nacos 3.0.3 与 2.x 差异：首次启动 `users` 为空，先 `POST 8848/nacos/v3/auth/user/admin`（password）初始化管理员；登录 `/nacos/v3/auth/user/login`；发布配置用 `POST 8080/v3/console/cs/config`（dataId/groupName/namespaceId=public/content，header 带 accessToken）。

## 协作方式

- **分工三档（2026-12-15 起）**：
  - **A 档自己写**：状态机与迁移表、CAS 状态更新、事务边界与回滚、幂等键与 outbox、对外接口契约、Flowable 监听器。约占 40%。
  - **B 档我给骨架你改**：DTO / Entity / Mapper / Controller 样板、配置。
  - **C 档我全给**：compose、Dockerfile、SQL、文档、字典。
- **A 档交付格式（2026-12-30 更新）**：整块放在一个 `plaintext` 代码块里，**不给实现体**，固定包含：
  - `【类】类名（implements/extends）`
  - `【位置】包名.类名 + 类/方法上的注解（@Component @Slf4j @RequiredArgsConstructor、@RocketMQMessageListener 完整参数等）`
  - `【职责】一句话`
  - `【依赖】需要注入的 Bean / Mapper / 工具类；Mapper 新增方法写清签名与 SQL 语义`
  - `【方法】每个方法的签名 + 一句话语义`
  - `【执行顺序】分步编号，含异常分支 / 状态分支`
  - `【你自己要决定的】决策点列表，附建议与风险提示`
- **每日八股流程（2026-12-31 明确）**：先给当天主题的**知识点讲解**（条理清晰、⭐标出高频/重点、结合用户薄弱点），用户看完并确认后**再出题**让用户作答，答完批改；不要直接甩题，也不要在用户没看完知识点时就要求答题。
- **输出顺序：A 档永远放最前面**，然后才是 B、C —— 用户先要做的是 A，把 B/C 排前面会误以为"先做 B 再做 C"（2026-12-15 明确要求）。
- 命名规则见 `docs/NAMING.md`；规则未覆盖的由助手给出并说明可复用的理由。
- **"读懂"的验收 = 不看代码能回答 3 个改造型问题**（加个节点改哪、换候选组怎么变、改成重试加在哪）；每个 A 档模块后做一次 3 分钟费曼追问。
- 提问需带：现象 + 已尝试 + 猜测 + 相关代码片段。
- **Git：提交后直接 push**（2026-12-18 明确要求），不用每次问。前端目录 `report-web/` 在 .gitignore 里，仓库只留后端。
- **每次提交都补注释（2026-12-31 明确要求）**：提交前确保新增/修改的代码带有中文注释——类级说明职责、关键方法与不显然的逻辑（CAS 条件、事务边界、异常/重试分支、幂等/并发点）写清楚；注释随代码同一次提交。
- **每日提交后主动汇报耗时（2026-12-24 明确要求）**：每天任务提交/push 完成后，助手主动发送当天耗时（从当天第一条消息到提交的总时长 + 分时段表格，注明是否含空档），不用用户再问。

## 当前进度锚点

- 2026-12-14：W2 完成（状态机 + 并发控制）。10 并发 CAS 只有 1 个成功已验证；关键结论：DML 是当前读加锁，CAS 前置（先抢状态再写明细），死锁由「明细表的间隙锁 + 插入意向锁」引起。
- 下一步：W3 接 Flowable，业务表管状态、流程引擎管流转，通过 `process_instance_id` 关联。
