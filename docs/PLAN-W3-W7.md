# W3–W7 执行方案 v2（2026-12-15 重排，贴合实际节奏）

> v1（12-14）只做了"顺延 + 补欠账"。v2 多做了三件事：**按真实作息换算时间预算、给每周标必做/可砍、把反复踩的验证错误固化成纪律。**
> 本文自生效起取代 `docs/STUDY-PLAN.md` 的 W3–W7 部分；W1/W2 历史不动。

---

## 一、当前状态盘点（2026-12-14 实测）

### 已完成

| 模块 | 内容 | 证据 |
|---|---|---|
| common | `BizCodeEnum`（6 位分段码）、`JsonData<T>`、`BizException`、`GlobalExceptionHandler`（6 个 handler） | 404/405/参数/业务/系统全部实测 |
| 状态机 | `BizStatus`（0–6）、`BizStatusTransitions`（不可变迁移表）、6 个单测 | `mvn test` 7 绿 |
| indicator | 树查询、扁平列表、CRUD、分组校验、编码唯一、停用 | 6 项验收全过 |
| task | 创建、发布派生（`on duplicate key update` 幂等）、详情 | 51/53 各派生 50 条 |
| fill | 提交（白名单 + CAS 前置 + 事务）、并发测试 | 10 并发 success=1（44/47 各 1 次） |
| 工程 | JDK 17 toolchain、UTF-8 全链路、`.gitattributes`、`.http` 测试、DB 字典 | — |

### 欠账（原计划未覆盖，插进 W3）

| # | 缺口 | 影响 | 插入位置 |
|---|---|---|---|
| 1 | 提交接口未校验「指标属于本报表 / 是叶子节点 / 未停用」 | 可写入跨报表指标，数据脏 | W3D1（30m） |
| 2 | 提交接口未校验必填指标（`is_required=1`） | 空值提交成功，审批时才发现 | W3D1（30m） |
| 3 | 指标树无深度上限、无防环校验 | `update` 改父节点可造环 → 节点消失 | W3D2（20m） |
| 4 | `HttpMessageNotReadableException` 落兜底返回 500000 | 坏 JSON 显示"系统繁忙" | W3D1 加餐（5m） |
| 5 | `file-service` / `gateway` 仍是空壳 | W5 才需要，暂不动 | — |

---

## 二、先把账算清：你有多少时间

### 实际节奏（来自 12/06–12/14 的操作记录）

| 日期 | 时间段 | 时长 |
|---|---|---|
| 12-06 | 19:30–21:25 | ~2.0h |
| 12-08 | 21:20–23:45 | ~2.4h |
| 12-10 | 00:17–04:06 | ~3.8h |
| 12-11 | 02:27–04:06、23:24–00:21 | ~2.9h |
| 12-13 | 01:37–03:15 | ~1.6h |
| 12-14 | 02:35–03:15、23:58–00:14 | ~1.6h |

**结论**：真实作息是 21:00–04:00 之间的 1.5–3 小时块，每周有效 4–5 次，约 **8–10 小时/周**。

原计划假设"每天 2.5–3 小时、每周 5–6 天" = 12.5–18 小时/周。**实际只有计划的 60%。**

### 算总账

| 周 | 原计划内容 | 原强度需 | 你的节奏可用 | 缺口 |
|---|---|---|---|---|
| W3 | Flowable 全链路 | 17h | 12h | −5h |
| W4 | 幂等 + outbox + 补偿 | 17h | 12h | −5h |
| W5 | MQ + 文件 + 网关 | 17h | 10h | −7h |
| W6 | Redis + 慢 SQL + 部署 | 17h | 8h | −9h |
| W7 | 叙事固化 | 12h | 10h | −2h |
| **合计** | | **80h** | **52h** | **−28h** |

**照原计划全做，必然做不完。** v2 的核心不是"排更紧"，而是**明确砍哪里**。

---

## 三、协作分工：A / B / C 三档

**背景**：手写全部样板的价值在下降，面试考的是"能不能讲清为什么"。所以分工改为三档，时间省给面试叙事。

| 档 | 内容 | 谁写 | 理由 |
|---|---|---|---|
| **A 档（自己写）** | ①状态机与迁移表 ②CAS 状态更新 ③事务边界与回滚 ④幂等键与 outbox ⑤对外接口契约 ⑥Flowable 监听器 | **你** | 面试必问"这段为什么这么写"，只有写过才答得上 |
| **B 档（我给骨架，你改）** | DTO / Entity / Mapper / Controller 样板、配置 | 你改 | 模式固定，改比写快 |
| **C 档（我给全量）** | docker-compose、Dockerfile、SQL 脚本、文档、数据库字典 | 我给 | 不影响面试叙事 |

**A 档约占 W3–W7 的 40%**，不是全部。

### 我交付 A 档时的格式（固定）

```
【类】类名（父类/接口）
【职责】一句话
【方法】方法名(参数) : 返回类型 —— 一句话说明
【顺序】1 … 2 … 3 …
【你自己要决定的】决策点列表（不给答案）
```

**只给结构、顺序、决策点，不给实现体。** 命名查 `docs/NAMING.md`，规则没覆盖的直接问我。

### "读懂了"的验收标准

不看原代码，能回答三个改造型问题。例如 W3D4 监听器写完后：

- 要加第二个审批节点，改哪几处？
- 审批人改成两个候选人，代码怎么变？
- CAS 返回 0 想改成"自动重试一次"，加在哪？

**答得出来 = 真懂；答不出来 = 只读懂了字面。**

### 费曼检查点

每个 A 档模块完成后，你讲 3 分钟，我扮面试官追问 3 个"为什么不是另一种做法"。讲不下去就回去重写那一段。

---

## 四、砍法：保三块，压两块

| 周 | 定位 | 处理 | 理由 |
|---|---|---|---|
| W3 | **面试主战场**（状态解耦） | 全保 | 被问概率最高，是"能讲清架构"的唯一证据 |
| W4 | **面试主战场**（幂等） | 全保 | "超时重试不重复上报"最值钱 |
| W5 | 能力面（异步 + 跨服务） | **压到最小演示** | 有一条端到端链路能跑就够讲 |
| W6 | 补 JD 关键词 | **只保 EXPLAIN + Dockerfile** | 慢 SQL 高频；部署证明"项目能跑" |
| W7 | 输出 | 全保 | 做得再好，讲不出来等于没做 |

### 每周"必做 / 可砍"边界

**W3** 必做：依赖跑通 → BPMN → 起实例回写 → 监听器 CAS → 待办 + 审批
可砍：流程变量美化、`candidate` 候选组、历史表清理

**W4** 必做：确定性幂等键 → outbox 落库 → 补偿任务 → 连点 5 次验证
可砍：退避精细调参（30s/60s/120s 够用）、死信队列

**W5** 必做：XML + ZIP 生成 → MinIO 上传 → 一次 core↔file 协作
可砍：Feign 回查改直接查库；RocketMQ 装不稳则用 `@Scheduled` 扫 outbox 模拟消费

**W6** 必做：造 10 万行 → EXPLAIN 前后对比 → 加联合索引 → 三个 Dockerfile
可砍：Redisson 分布式锁（CAS 已能讲并发）、Redis 缓存

**W7** 必做：4 段口述稿 + 1 次模拟面试
可砍：录音回听（改成写完念一遍，掐表 2 分钟）

---

## 五、四条验证纪律（针对反复踩的坑）

### 纪律 1：改完代码，先确认"改动生效了"

| 踩过的现象 | 真实原因 |
|---|---|
| `@Valid` 不校验 | 缺 `spring-boot-starter-validation`，注解静默失效 |
| Nacos 配置改了没反应 | 没重启，连接池懒加载 |
| `precision` 报错 | 源码改了但没编译，跑的是旧 class |

```bash
ls -l --time-style=+%H:%M src/.../Xxx.java target/classes/.../Xxx.class
```

### 纪律 2：验证"回滚"之前，先验证"能写进去"

自调用实验那次，看到明细 0 条就以为回滚成功 —— 实际是 `fill_data_id` 为 null，插入根本没成功。

**动作**：任何"失败/回滚"实验，先跑一次**不加异常的对照组**。

### 纪律 3：选对测试数据

用 `biz_status=1` 的记录测提交，得到 `130002`，误以为是 bug。

```sql
select id from biz_fill_data where biz_status = 0 limit 3;
```

### 纪律 4："没报错"不等于"执行了"

`insert ignore` 吞错误、`@Valid` 无实现、监听器没注册 —— 都是"看起来跑了"。

**动作**：关键路径必须有正向证据（查库 / 看日志 / 看 rows），不接受"接口返回 200"。

### 附加：卡住 20 分钟就止损

```
20 分钟没进展 → 停下，记录：现象 / 已排除 / 下一步猜测
→ 要么换任务，要么提问
```

凌晨钻一个 bug，代价是第二天的状态。

---

## 六、W3 逐日（12-15 → 12-20，按 2 小时块排）

> 有 2 小时用"标准版"，有 3 小时加餐。**当天做不完不跨天补，直接进下一天** —— 延迟会累积成放弃。

### D1｜12-15（2h）　先证明它能起，再谈设计

| 块 | 动作 | 判据 |
|---|---|---|
| 0–20m | 加 `flowable-spring-boot-starter-process:7.1.0` | 依赖下载成功 |
| 20–40m | `mvn -pl report-core-service dependency:tree \| grep -i mybatis` | **只有一个 mybatis 版本** |
| 40–60m | 启动 → `show tables like 'ACT_%'` | 三类表存在 |
| 60–110m | 补欠账 1、2（指标归属 + 必填） | 提交别的报表的指标 → 400000 |
| 110–120m | `mvn test` + commit | 7 个测试绿 |

**加餐**：`HttpMessageNotReadableException` handler（5 行）。

**已知风险**：Flowable 自带 MyBatis，与 MP 3.5.9 可能撞版本。症状 `NoSuchMethodError` / `Invalid bound statement`，报错位置和真因无关。
处理：对 flowable starter 加 `<exclusions>` 排掉 `mybatis` / `mybatis-spring`，统一用 MP 带进来的版本。

**决策点（今天定）：建表策略**

| 方案 | 做法 | 适用 |
|---|---|---|
| **A（开发期）** | `flowable.database-schema-update: true` 自动建 | 开发、测试 |
| B（生产） | `false` + 官方 DDL 固化成 `mysql-init/04-flowable.sql` | 上线前 |

选 A 的代价：`mysql-init/report_db.sql` 不再是"唯一 DDL 来源"。W6 部署时切 B 并归档 DDL。

### D2｜12-16（2h）　最小 BPMN，能部署能起实例

| 块 | 动作 | 判据 |
|---|---|---|
| 0–60m | 手写 `processes/fill-approval.bpmn20.xml`（start→userTask→gateway→2 end） | `ACT_RE_PROCDEF` 有记录，`VERSION=1` |
| 60–90m | 临时接口 `GET /flow/demo`：起实例 + 查待办 | `ACT_RU_TASK` 有 1 条 |
| 90–110m | 再部署同 key | `VERSION` 变 2，旧实例仍指 v1 |
| 110–120m | 补欠账 3（树深度 + 防环） | 建 6 层被拒 |

**复习点**：`startEvent`/`userTask`/`exclusiveGateway`/`endEvent`/`sequenceFlow` 五个元素够用。

### D3｜12-17（2h）　提交时起流程 + 回写实例 ID

| 块 | 动作 | 判据 |
|---|---|---|
| 0–60m | `submit` 里 CAS 成功后 `startProcessInstanceByKey(key, businessKey, vars)` | 提交成功 |
| 60–90m | `bindProcessInstance` 一条 SQL 回写（不用 `updateById`，避免带 null） | `process_instance_id` 非空 |
| 90–120m | 端到端验证 | 状态 1 + 实例 ID + 待办，三件套齐 |

```java
@Update("update biz_fill_data set process_instance_id = #{pi} where id = #{id}")
int bindProcessInstance(@Param("id") Long id, @Param("pi") String pi);
```

**顺序要点**：先 CAS 抢所有权，再起流程。反了会出现"流程起了但状态没抢到"。

**复习点**：`businessKey` 放业务主键 —— 它是跨系统唯一标识，流程结束后还能从 `ACT_HI_PROCINST` 反查业务；放进变量则查不到已结束实例。

### D4｜12-18（2h）　监听器 + CAS 分流（本周最核心）

| 块 | 动作 | 判据 |
|---|---|---|
| 0–80m | `FillTaskCompletedListener`，按 `taskDefinitionKey` 分流 | 注册成功（日志能打） |
| 80–110m | 通过 → CAS 1→3；退回 → CAS 1→2 | 两条路径状态正确 |
| 110–120m | 故意让 CAS 返回 0 | 流程继续走，状态不变 |

**已定决策**：CAS=0 **只打日志不抛异常**。监听器在 Flowable 事务里，抛异常会把流程推进一起回滚，审批人点一百次都过不去。不一致由 W4 对账兜。

**加餐**：`log.info` 证明监听器真被调用，不要靠"状态变了"反推。

### D5｜12-19（2h）　待办 + 审批接口

| 块 | 动作 | 判据 |
|---|---|---|
| 0–60m | `GET /fill/todo?assignee=` + 批量补业务名称 | 列表带指标/报表名 |
| 60–100m | `POST /fill/{id}/approve?pass=` | 待办消失、状态变 |
| 100–120m | 两条路径各跑一遍 | 通过→3，退回→2 |

**设计要点**：待办与业务数据**查两次再拼**，不做 join（流程表与业务表不该有 SQL 级耦合）。

**复习点**：`assignee`（唯一处理人）vs `candidate`（候选组），先用 `assignee`。

### D6｜12-20（1.5h）　验收 + 复盘

- 跑通两条端到端链路
- 画「业务表 ↔ Flowable」关系图（谁写谁读，四个概念落位）
- 写 5 条诊断进 `docs/PITFALLS.md`
- 更新文末决策记录的实际执行状态

---

## 七、W4–W7 概览

| 周 | 日期 | 必做（按序） | 砍掉的部分 |
|---|---|---|---|
| W4 | 12-21→12-27 | ①幂等键确定性 ②outbox 落库 ③补偿任务 ④连点 5 次验证 | 退避精细调参、死信 |
| W5 | 12-28→01-03 | ①XML+ZIP ②MinIO ③core↔file 协作 | Feign 回查→直查；MQ 不稳则 @Scheduled 模拟 |
| W6 | 01-04→01-10 | ①10 万行 + EXPLAIN ②联合索引 ③三个 Dockerfile | Redisson 锁、Redis 缓存 |
| W7 | 01-11→01-17 | ①4 段口述稿 ②模拟面试 ③简历定稿 | 录音回听 → 念稿掐表 |

**投递练手公司改到 W7（12-27 之后）**：W4–W6 先把项目收尾（幂等/outbox/补偿），手里有能讲的内容再投，避免被问住打击信心。

**每日开工 15 分钟八股（每天任务前置）**：5 分钟看考点 + 10 分钟合上讲；自己的笔记优先，缺的查《Java 8 Gu 3》。**每日详细考点见 `docs/interview-review-plan.md`**（本地学习笔记，不入库）。

| 周 | 八股主题 | 每日内容 |
|---|---|---|
| W4 | Java 并发（缺口） | 12-21 线程池 · 12-22 synchronized · 12-23 volatile/JMM · 12-24 CAS/ABA · 12-25 AQS/ReentrantLock · 12-26 ThreadLocal/CHM · 12-27 自测 |
| W5 | MySQL + 网络 | 12-28 事务/MVCC · 12-29 索引 · 12-30 慢SQL/explain · 12-31 分库分表/主从 · 01-01 TCP · 01-02 HTTP/HTTPS · 01-03 自测 |
| W6 | JVM + Spring + 分布式 | 01-04 JVM内存 · 01-05 GC · 01-06 类加载 · 01-07 Bean生命周期/循环依赖 · 01-08 Spring事务 · 01-09 分布式锁/事务 · 01-10 限流/注册中心 |
| W7 | Redis + MQ + 项目场景 | 01-11 Redis基础 · 01-12 缓存穿透/击穿/雪崩 · 01-13 一致性 · 01-14 MQ可靠性 · 01-15 幂等/去重 · 01-16 项目场景 · 01-17 模拟面试 |

**W4D3 的 outbox 只落库不发消息**，W5D2 才真发 —— 顺序不能颠倒。

---

## 八、知识迁移表（少学一遍）

| 本项目的点 | 旧项目 `dcloud-short-link` 对应物 | 迁移方式 |
|---|---|---|
| `JsonData<T>` / `BizCodeEnum` | `JsonData` / `BizCodeEnum` | 已对齐，只把 code 改成分段式 |
| `GlobalExceptionHandler` | 同名的两个 advice | 已修掉"双 advice 抢 Exception" |
| MP `@Version` 乐观锁 | 旧项目用过 | **本项目不用**，改手写 CAS（状态语义更准） |
| `insert ignore` | 旧项目可能用过 | **换 `on duplicate key update`**，只容忍唯一键冲突 |
| 定时任务 | 短链过期清理 | W4 补偿任务、W5 outbox 扫描 |
| Redis 缓存 | 短链 code→url 缓存 | W6 待办缓存（若砍则跳过） |
| Redisson 分布式锁 | 旧项目用过 | 本项目 CAS 已覆盖，锁可砍；但要能讲清"为什么不用" |

---

## 九、每日开工 / 收尾

**开工 4 条**：

```bash
docker ps --format "{{.Names}} {{.Status}}"          # nacos-mysql、nacos 在跑
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:9102/indicator/tree?reportId=1
git status --short                                   # 应为空
mvn -v | grep "Java version"                         # 25，工具链会切到 17
```

**收尾 3 分钟**：

```bash
git add -A && git commit -m "<做了什么>"
```

然后写三行：`做到 / 卡住 / 明天第一件事`。

> 凌晨写下的"明天第一件事"，是第二天开工时唯一不需要重新思考的东西。

---

## 十、风险清单（按概率）

| 风险 | 概率 | 提前动作 |
|---|---|---|
| Flowable 与 MP 的 mybatis 版本冲突 | **高** | D1 第二步就查 |
| `ACT_*` 建到 `nacos` 库 | 中 | 确认 `spring.datasource.url` 指向 report_db |
| 监听器静默未注册 | 中 | D4 加 `log.info` 验证 |
| 时间不够导致 W5 崩 | **高** | 已预置降级方案（@Scheduled 模拟 MQ） |
| 深夜效率低导致连续两天无产出 | 中 | 20 分钟止损；宁可停不要空转 |

---

## 十一、决策记录

| 日期 | 决策 | 理由 | 后续动作 |
|---|---|---|---|
| 12-14 | W3 压缩为 6 天，W3 起以本文件为准 | W2 晚 1 天；原 D1 为纯读文档 | — |
| 12-15 | 按 8–10h/周重排，W5/W6 降级 | 实测可用时间只有原计划 60%，不砍必崩 | 按"必做/可砍"执行 |
| 12-15 | 保 W3/W4/W7，压 W5/W6 | 前两者面试主战场，后者补关键词 | W5/W6 只保最小演示 |
| 12-16 | Flowable 建表用方案 A（`database-schema-update=true` 自动建表） | 开发期省事；已自动建 `ACT_*` 39 张 + `FLW_*` 6 张 | W6 导出 DDL 切 B |
| 12-18 | 监听器 CAS=0 只打日志不抛异常（`isFailOnException=false` + try/catch + `log.warn`） | 抛会连带回滚流程推进，卡死审批 | W4 加对账任务 |
| 12-18 | 监听器的 `RuntimeService`、`FillService` 用 `@Lazy` 注入 | FillService → RuntimeService → Engine → Configurer → Listener 成环，启动失败 | 不用 `allow-circular-references` 遮掩 |
| 12-18 | `businessKey = String.valueOf(fillDataId)`；流程变量只放标量 | 确定性、可反查；避免 `Couldn't serialize value` | — |

**W3 执行状态**：D1–D5 已于 12-15 ～ 12-18 完成（D4/D5 提前一天），D6 验收中。业务链路：提交（CAS→起流程→回写实例 ID）→ 待办（查 ACT_RU_TASK + businessKey 回查）→ 审批（complete→TASK_COMPLETED→Listener→CAS 1→3/1→2）全部跑通，通过与退回两条路径均实测。
