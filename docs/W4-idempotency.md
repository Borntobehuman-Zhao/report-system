# W4 笔记：超时、幂等键、三层兜底（12-21）

> 一页纸，面试前翻。对应 `ROADMAP.md` P4 / `STUDY-PLAN.md` W4 复习点 1–3。

## 一、超时的五种情形

**一句话**：超时是客户端的判定（计时到点没收到响应），服务端不知道；但服务端走到哪一步，决定了超时后数据变没变、重试安不安全。两个轴：客户端管「等多久、重试几次」，服务端管「走到哪、提交还是回滚」。

### 服务端七步（上报接口 `POST /report/{fillDataId}/submit-report`）

| 步 | 在干什么 | 碰数据了吗 |
|---|---|---|
| S1 接入 | Tomcat 分配线程、反序列化、`@Valid` 校验 | 没碰库 |
| S2 排队 | 拿 Hikari 连接、等行锁 | 没写 |
| S3 开事务 + 幂等读 | `@Transactional` begin，按 `batch_no` 查 `biz_report_record` | 只读 |
| S4 写批次 | insert `biz_report_record`（`report_status=0`，`uk_batch_no`） | 写，未提交 |
| S5 CAS | `casStatus(fillDataId, 3, 4)` 抢所有权 | 写，未提交 |
| S6 写消息 | insert `sys_outbox`（同事务） | 写，未提交 |
| S7 提交 | commit，组装 `JsonData` 回包 | 此刻生效 |

S3–S6 在同一个事务里，S1/S2/S7 在事务外。

### 五种情形映射

| 情形 | 超时那一刻服务端在哪 | 数据变了吗 | 重试会怎样 |
|---|---|---|---|
| ① 请求没到 | S1 之前 | 没变（根本没收到） | 全新请求，正常走 |
| ② 到了排队 | S2（等连接/锁，事务没开） | 没变 | 正常走 |
| ③ 处理中 | S3–S6 事务里还没结束 | 未知（稍后可能 commit 或回滚） | 被幂等读 / CAS 挡 |
| ④ 成功但响应丢 | S7 commit 之后 | 已变（record、outbox、状态 4） | 幂等读命中，返回上次结果 |
| ⑤ 失败但响应没到 | S4–S6 抛异常回滚 | 没变（CAS 也回滚） | 可重试；业务性失败重试还是失败 |

- **④ 是重复上报的根因**：客户端以为失败，服务端已经成功。
- ③④⑤ 客户端看起来一模一样（都是超时），分不清 → 不能靠客户端判断，只能让**重试本身安全**。
- ⑤ 要分可重试（DB 超时/网络抖动）和不可重试（状态不对、校验失败）。
- 客户端侧：`connect timeout` ≈ ①，`read timeout` ≈ ②③④⑤。
- 服务端不能靠「客户端断连」回滚事务；服务端内部超时（下游 `readTimeout`、`queryTimeout`、事务超时）走 ⑤。
- 口述：**超时是客户端的判定，幂等是服务端对「超时后重试」的应对**。

## 二、幂等键定义

```
batch_no = "RPT_" + fillDataId + "_" + yyyyMMdd
例：fillDataId=2，2026-12-21 → RPT_2_20261221
```

| 项 | 定死 | 理由 |
|---|---|---|
| 组成 | `RPT_` 前缀 + `fillDataId` + 8 位日期 | 前缀区分业务类型；fillDataId 定位哪条填报数据；日期限定哪一轮 |
| 粒度 | 一条 `biz_fill_data` 一天一个批次 | 批次 = 企业 × 填报任务，fillDataId 已唯一代表 |
| 生成 | `BatchNoGenerator.generate(Long fillDataId)`，入口第一行，**每次请求重算** | 纯函数、确定性：输入一样输出永远一样 |
| 时区 | `LocalDate.now(ZoneId.of("Asia/Shanghai"))` | 服务器 UTC 时跨零点会算出两个键，唯一索引失效 |
| 落库 | `biz_report_record.batch_no`（uk）、`sys_outbox.biz_key`、`file_artifact.batch_no`（uk） | 一张凭据三处引用 |

- 禁用：`UUID` / `currentTimeMillis()` / `Random`（每次不一样 = 唯一索引作废）；静态 `SimpleDateFormat`（线程不安全）；`new Date()` 不带时区。
- 统一 `DateTimeFormatter.ofPattern("yyyyMMdd")`。
- **已定方案 A**：一个 fillData 一天一个批次；跨周期靠新 fillDataId 产生新键；当天重报不支持（5 是终态无出边）。
- 失败重试（6→3）复用同一个 `batch_no` 和同一条 record（`report_status=2` 重置 0、`retry_count++`），不新建批次。
- 周末自测第 2 题答案：唯一索引拦的是「重复投递」，不是「合法重报」；合法重报应由新周期/新 fillDataId 承接。

## 三、三层兜底落点

**前提**是确定性幂等键；**L0 是快路径**不算兜底；真正的三层：唯一索引 → 状态 CAS → 状态机条件接管。

| 层 | 落在哪 | 具体动作 | 挡什么 | 触发后 |
|---|---|---|---|---|
| L0 幂等读（快路径） | S3，`submitReport` 第一段 | 按 `batch_no` 查 record：`1`→返回上次结果；`0` 未超时→返回"处理中"；`0` 超 5 分钟→交 L3；`2`→允许重试 | ④ 重试、③ 后的重试 | 正常返回 `JsonData`，不抛异常 |
| L1 唯一索引 | S4，insert `biz_report_record` | `uk_batch_no` | 同 `batch_no` 并发重复插入 | 捕获 `DuplicateKeyException` → 回查 record 按状态返回，不能抛 500 |
| L2 状态 CAS | S5，`casStatus(fillDataId, 3, 4)` | `update biz_fill_data set biz_status=4 where id=? and biz_status=3` | 不同 `batch_no` 但状态不允许（跨天重复上报、状态已被推进） | 返回 0 → 抛 `BizException` 回滚整个事务（record 一起滚） |
| L3 条件接管 | `ReportCompensationJob` + 手动重试接口 | `update biz_report_record ... where batch_no=? and report_status=0 and update_time < now()-5min` | 事务提交后断链：消息没发、消费失败、回调丢 → 永远"处理中" | 影响 0 行 = 别人在处理或已结束，跳过 |

### 并发场景对照（为什么 CAS 不是白加的）

| 场景 | 幂等读 | insert record | CAS 3→4 | 谁挡住 |
|---|---|---|---|---|
| 同批次并发，T1 先提交 | T2 查不到 | T2 被 uk 阻塞 → DuplicateKeyException | 走不到 | L1 |
| 同批次并发，T1 回滚 | T2 查不到 | T2 等 T1 回滚后插入成功 | 状态仍 3 → 成功 | 没人挡，T2 正常完成 |
| 昨天已上报（5），今天再调 | 查不到（新键） | 成功（新键不冲突） | 返回 0 | L2 |
| 上一批上报中（4），今天再点 | 查不到（新键） | 成功 | 返回 0 | L2 |

- 唯一索引挡「同一个键」，CAS 挡「状态不允许」，补偿任务管「提交之后的断链」——三件事互不重叠。

### 事务里顺序不能乱

1. 幂等读最先：命中就返回，后面写全免。
2. insert record 在 CAS 之前：先占 `uk_batch_no` 串行化同批次并发；回调路径也是 `casReportStatus(record) → casStatus(fill_data)`，两条路径加锁顺序都是 record → fill_data，反了会死锁。
3. CAS 返回 0 必须抛异常，不能 `return`：`return` 会提交事务，留下 `report_status=0` 的僵尸 record。
4. outbox 最后、同事务：record 与 outbox 同生共死。

### 踩坑提醒（D3 写代码时）

- RR 隔离级别下，T2 在 S3 的 SELECT 已建快照，捕获 `DuplicateKeyException` 后**同一事务里再查还是看不到 T1 刚提交的行**。回查要放到事务外（异常抛出、事务回滚后外层再查），或用当前读 `select ... for update`。
- 手动重试接口/补偿任务**复用 `batch_no`**，不新建批次。
