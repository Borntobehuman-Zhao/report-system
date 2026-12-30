# W4 周总结（12-21 → 12-26）：幂等 + 事务边界 + 本地消息表

> 本周是面试主战场：一条「超时重试不重复上报」的完整链路。

## 一、本周产出

| 日 | 日期 | 内容 | 提交 |
|---|---|---|---|
| D1 | 12-21 | 超时五种情形、幂等键定义、三层兜底（笔记 `docs/W4-idempotency.md`） | `aecce4c`（仅 .gitignore） |
| D2 | 12-22 | `BatchNoGenerator` + 单测 | `24f4f39` |
| D3 | 12-23 | `submitReport` 入口事务（幂等读 → insert record → CAS 3→4 → insert outbox） | `8386d16` |
| D4 | 12-24 | `OutboxRelayJob`（fixedDelay 5s 中继、5s·2^n 退避封顶 320s）+ Mockito 单测；`@EnableScheduling` | `7f499c7` |
| D5 | 12-25 | `ReportCompensationJob`（60s，接管超 5 分钟处理中）+ `retryReport` + `refreshStale`/`casReportStatus` | `f199a73` |
| D6 | 12-26 | `DuplicateKeyException` 兜底（TransactionTemplate 拆事务边界）+ 并发验证接口 + 幂等/退避实跑 | 见当日提交 |

## 二、链路与关键设计（面试口述）

```
POST /report/{fillDataId}/submit-report（TransactionTemplate 事务内）
  1 幂等读：按 batch_no=RPT_{fillDataId}_{yyyyMMdd} 查 biz_report_record
      命中 → 0 抛 140002 / 1 返回 batchNo / 2 抛 140003
  2 insert biz_report_record（report_status=0，uk_batch_no）
  3 CAS：biz_fill_data 3→4，rows==0 抛 130002（必须抛，不能 return）
  4 insert sys_outbox（biz_key=batchNo，topic=report-file-generate，payload 只放 ID）
  异常 DuplicateKeyException 穿出事务（回滚+放锁）→ 事务外查回 → 返回/140002

OutboxRelayJob  @Scheduled(fixedDelay=5000)
  扫 status=0 且 next_retry_time<=now 前 100 条 → send（W5 换真 MQ）
  成功 markSent（where status=0）；失败 markFailed（retry_count+1，next=now+5s·2^min(n,6)）

ReportCompensationJob  @Scheduled(fixedDelay=60000)
  扫 report_status=0 且 update_time<now-5min 前 100 条
  → redeliverStale：refreshStale 条件接管（rows=1 才写新 outbox，复用 batch_no）→ 单条事务
Retry  POST /report/{batchNo}/retry
  record 2→0（+retry_count+1）→ fill_data 6→3→4 → 插 outbox（同 batch_no）
```

- **幂等键确定性**：同样输入永远同样输出（`ZoneId Asia/Shanghai` 显式）；"已存在则复用"由幂等读承担，不是生成器查库。
- **三层兜底**：幂等读（快路径）→ 唯一索引 `uk_batch_no`（挡同键并发插入）→ CAS（挡状态不允许）→ 条件接管 `refreshStale`（挡处理中僵死）。
- **锁顺序**：record → fill_data（入口、重试、补偿、回调全部一致，防死锁）。
- **事务边界**：本地事务只做"认领 + 状态 + outbox"；外部 IO（文件/上传）在事务外；补偿/重试复用 `batch_no`，不新建批次。
- **outbox 只落库不发消息**（W4 范围），W5D2 把 `send` 换成 `rocketMQTemplate.syncSend`。

## 三、本周踩坑（都能当面试故事讲）

1. `BatchNoGenerator`：校验条件写反（`>=`）、漏 `_`、校验放外层入口可被绕过、改成 private 导致无法单测 → 校验入 2 参唯一入口 + 包级可见。
2. `refreshStale` SQL 漏 `#{}`；`LocalDateTime.from(LocalTime)` 必抛 `DateTimeException`；`selectList` 判空应为 `isEmpty()`。
3. `retryReport` 用 `BizStatus.WAIT_FILL/RETURNED` 表示 record 的 `report_status`（数值碰巧对，语义错）。
4. **RR 快照**：catch `DuplicateKeyException` 后同事务普通 `selectOne` 看不到 T1 刚提交的行。
5. **S→X 锁升级死锁**：在 catch 里 `select ... for update`，4 个失败事务持 S 等 X → 3 个 `DeadlockLoserDataAccessException`。
6. **外层 `@Transactional` 让 TransactionTemplate 失效**：REQUIRED 加入外层事务，回滚只是标记 rollback-only，回查还在旧快照；删掉外层注解才是「异常穿出事务再回查」。
7. 单测加载 Spring 上下文会触发 `@Scheduled` 打到真库（D5 补偿给旧 record 多插了 outbox）——测试 profile 关调度待后续处理。

## 四、八股（12-21 → 12-26）

线程池 → synchronized → volatile/JMM → CAS/原子类/ABA → AQS/ReentrantLock → ThreadLocal/CHM/COW。
12-27 自测 5 题见 `docs/interview-review-plan.md`。

## 五、验证证据

- 顺序连点 5 次：1 次 `code=0`，4 次 `140002`；DB `record=1, outbox=1, biz_status=4`；日志 4 条「幂等命中」。
- 并发 n=5 / n=8：`success=1`，`errors={"140002":4}` / `{"140002":7}`，无 500000 / 死锁。
- 人为失败退避：`retry_count` 1→2→3→4，`next_retry_time` 每次推 +5s / +10s / +20s / +40s（封顶 320s）。
- 补偿：超 5 分钟的处理中 record 被接管后同 `biz_key` 新插 outbox，下一周期不再重复投递。
