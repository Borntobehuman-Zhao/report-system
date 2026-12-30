# W4 上报幂等链路：提交 → outbox → MQ → 回写 → 补偿

> 对应代码：`ReportService#submitReport / retryReport / redeliverStale`、`OutboxRelayJob`、`ReportCompensationJob`
> 本文件是可编辑的源（mermaid），重点看 **五个色块 = 五段边界**；③④ 是 W5 待接的部分
> 标注约定：`rect` 块内 = 同一事务/同一阶段；块与块之间 = 隔着一次提交或一条消息，不能假设原子

## 一句话

**入口一个短事务只做认领 + 状态推进 + 写 outbox；投递在事务外由中继重试；生成在另一个服务幂等认领；回写是第二个短事务；中间任何一段断了，补偿任务按 batch_no 重投。**

## 时序图

```mermaid
sequenceDiagram
    autonumber
    actor 用户
    participant Core as ReportService(core)
    participant DB as MySQL report_db
    participant Relay as OutboxRelayJob(5s)
    participant MQ as RocketMQ(W5)
    participant File as report-file-service(W5)
    participant Comp as ReportCompensationJob(60s)

    rect rgb(232, 240, 254)
    Note over 用户,DB: ① 入口事务（TransactionTemplate）：幂等读 + 认领 + 写 outbox 同生共死
    用户->>Core: POST /report/{fillDataId}/submit-report
    Core->>Core: BatchNoGenerator：RPT_{fillDataId}_{yyyyMMdd}
    Core->>DB: 幂等读：按 batch_no 查 biz_report_record
    alt 已存在记录
        DB-->>Core: report_status = 0 / 1 / 2
        Core-->>用户: 0→140002 正在上报 / 1→返回 batchNo / 2→140003 上次失败
    else 不存在
        Core->>DB: insert biz_report_record(report_status=0, uk_batch_no)
        Note over DB: 并发撞 uk_batch_no → DuplicateKeyException<br/>事务回滚放锁 → 事务外回查 → 140002
        Core->>DB: CAS：biz_fill_data 3→4（rows=0 抛 130002）
        Core->>DB: insert sys_outbox(biz_key=batch_no, status=0, payload 只放 ID)
        Core->>DB: COMMIT
        Core-->>用户: 200 {batchNo}
    end
    end

    rect rgb(232, 248, 232)
    Note over Relay,MQ: ② 中继（事务外，每 5s）：扫待发送 → 投递 → 标已发送 / 退避
    Relay->>DB: 扫 status=0 且 next_retry_time<=now，前 100 条
    Relay->>MQ: 发 report-file-generate（W5；当前 send 仅打日志）
    alt 发送成功
        Relay->>DB: update sys_outbox set status=1 where id=? and status=0
    else 发送失败
        Relay->>DB: retry_count+1，next_retry_time=now+5s*2^n（封顶 320s）
    end
    end

    rect rgb(255, 248, 225)
    Note over MQ,File: ③ 消费与生成（W5）：幂等认领 file_artifact → XML/Zip → MinIO
    MQ->>File: 投递消息（只含 batchNo / fillDataId）
    File->>DB: insert file_artifact(batch_no, 处理中)，uk_batch_no 冲突则查状态
    File->>File: 回查 core 拉填报数据 → 生成 XML → Zip → 上传 MinIO
    File->>Core: 回调 /internal/report/{batchNo}/result（成功/失败 + file_url）
    end

    rect rgb(250, 235, 245)
    Note over Core,DB: ④ 回调短事务：批次状态与业务状态一起推进
    Core->>DB: casReportStatus 0→1/2；casStatus 4→5/6；写 file_url / error_msg
    Core->>DB: COMMIT
    end

    rect rgb(243, 243, 243)
    Note over Comp,DB: ⑤ 补偿（事务外，每 60s）：扫处理中超 5 分钟 → 条件接管 → 复用 batch_no 重投
    Comp->>DB: 扫 report_status=0 且 update_time < now()-5min，前 100 条
    Comp->>DB: 事务内 refreshStale(batch_no)（条件接管，0 行跳过）+ insert sys_outbox(同 batch_no)
    Comp->>DB: COMMIT
    end
```

## 事务边界怎么画（面试讲图用）

1. **一个 `rect` 就是一个事务或一个阶段**，块首 `Note` 写清「事务名 + 一句话职责」，块尾落到 DB 的 `COMMIT`。
2. **跨块之间不允许假设原子**：① 只把「record + 状态 + outbox」写进同一个本地事务；② 的发送在事务外独立重试；③ 是另一个服务自己的短事务；④ 是第二次本地事务；⑤ 只能扫「处理中」的记录兜底。
3. **失败分支写在对应的块里**：① 的唯一键冲突与回滚、② 的退避更新、⑤ 的条件接管（`where report_status=0 and update_time < threshold`，0 行就跳过）。图上一眼能看出「每段断了由谁接着」。
4. **消息只传 ID**：③ 拿 `batchNo/fillDataId` 回查 core，避免「消息是旧快照、库里是新数据」。
5. **补偿不新建批次**：⑤ 和 `retryReport` 都复用 `batch_no`，否则唯一索引和幂等读全废，还会多出一个文件产物。

## 五段各自负责什么

| 段 | 归属 | 事务 | 断了会怎样 | 谁兜底 |
|---|---|---|---|---|
| ① 提交 | core | 是（TransactionTemplate） | 整个请求失败，无残留 | 客户端重试 → 幂等读/唯一索引/CAS |
| ② 中继 | core | 否 | outbox 停在 status=0 | 下一轮 5s 扫描 + 退避；或 ⑤ 补偿 |
| ③ 生成 | file（W5） | 否（认领用短事务） | file_artifact 处理中 / 消息重投 | MQ 重投（`RECONSUME_LATER`）+ uk 认领 |
| ④ 回写 | core | 是（短事务） | record 仍处理中、状态仍 4 | ⑤ 补偿超 5 分钟后重投 |
| ⑤ 补偿 | core | 单条事务 | 自身重启后继续扫 | 条件接管保证同一时刻只有一个接管者 |
