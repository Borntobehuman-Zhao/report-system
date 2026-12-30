# 业务表 ↔ Flowable：谁写谁读

> 对应代码：`FillService#submit`、`FillService#listTodo`、`FillService#approve`、`FillTaskCompletedListener#onEvent`
> 图形版：同目录 `flowable-relation.svg`

## 一句话

**业务表管状态（`biz_status`），Flowable 管流转（待办与流程推进）；两边只靠两个字段挂钩：`biz_fill_data.process_instance_id` 和流程实例的 `businessKey`（= `fill_data.id`）。**

## 关系图

```mermaid
flowchart LR
  subgraph BIZ["业务侧（自己维护，MySQL report_db）"]
    FD["biz_fill_data<br/>id · biz_status · process_instance_id · submit_time"]
    RP["biz_report<br/>report_name（只读）"]
  end

  subgraph CODE["业务代码（core 服务）"]
    S["FillService.submit"]
    T["FillService.listTodo"]
    A["FillService.approve"]
    L["FillTaskCompletedListener<br/>TASK_COMPLETED 回调"]
  end

  subgraph FLW["Flowable 侧（引擎维护）"]
    PD["ACT_RE_PROCDEF<br/>流程定义 key:version"]
    TK["ACT_RU_TASK<br/>待办任务 TASK_DEF_KEY_ / ASSIGNEE_"]
    EX["ACT_RU_EXECUTION<br/>当前停在哪个节点"]
    VA["ACT_RU_VARIABLE<br/>pass · fillDataId"]
    HI["ACT_HI_PROCINST<br/>BUSINESS_KEY_ · END_TIME_"]
  end

  S -->|"① CAS 0→1"| FD
  S -->|"② startProcessInstanceByKey<br/>businessKey = String.valueOf(id)"| TK
  S -->|"③ 回写 process_instance_id"| FD
  T -->|"① taskAssignee 查待办"| TK
  T -->|"② businessKey → fillDataId<br/>一次查 biz_fill_data"| FD
  T --> RP
  A -->|"① 查状态=1 + process_instance_id"| FD
  A -->|"② taskService.complete"| TK
  TK -.->|"TASK_COMPLETED 事件（同线程同步）"| L
  L -->|"① 取 businessKey / pass 变量"| HI
  L -->|"② transitAfterApprove → CAS 1→3 / 1→2"| FD
```

## 各表谁写谁读

| 表 | 谁写 | 谁读 | 说明 |
|---|---|---|---|
| `biz_fill_data` | `submit`（CAS 0→1、写 `process_instance_id`）、`Listener`（CAS 1→3 / 1→2） | `listTodo`、`approve`、`submit` 的校验 | 业务状态的**唯一真相** |
| `biz_report` | —（由报表管理维护） | `listTodo` 拼报表名 | 只读 |
| `ACT_RE_PROCDEF` | 启动时自动部署 BPMN | — | 改一次 BPMN 部署就多一个 `VERSION_` |
| `ACT_RU_TASK` | 引擎：起流程建、`complete` 删 | `listTodo`、`approve` | 待办在这里；`TASK_DEF_KEY_` = BPMN 里 userTask 的 id (`approve`) |
| `ACT_RU_EXECUTION` | 引擎 | — | 记录流程当前停在哪个节点 |
| `ACT_RU_VARIABLE` | 引擎：起流程传的 `fillDataId`、`complete` 传的 `pass` | `Listener` 取 `pass` | **只放标量** |
| `ACT_HI_PROCINST` | 引擎：启动写 `BUSINESS_KEY_`，结束写 `END_TIME_` | `Listener` 取 `businessKey` | 流程结束后**还能反查业务** |

## 四个动作分别碰哪些表

| 动作 | 业务表 | 流程表 | 关键点 |
|---|---|---|---|
| 部署 | — | `ACT_RE_PROCDEF` | 启动时自动扫描 `processes/*.bpmn20.xml` |
| **提交** `submit` | CAS `biz_status` 0→1；写 `process_instance_id` | `startProcessInstanceByKey` → `ACT_RU_EXECUTION` / `ACT_RU_TASK` / `ACT_RU_VARIABLE` / `ACT_HI_PROCINST` | **先 CAS 抢所有权，再起流程**；同一事务 |
| **待办** `listTodo` | 查 `biz_fill_data`、`biz_report` | 查 `ACT_RU_TASK`（按 `ASSIGNEE_`） | **查两次再拼**，不做 SQL 级 join（流程表和业务表不耦合） |
| **审批** `approve` | 校验 `biz_status=1`；`Listener` 里 CAS 1→3 / 1→2 | `complete` 删 `ACT_RU_TASK` → 派发 `TASK_COMPLETED` → 走网关 → 流程结束写 `END_TIME_` | 流程推进和业务改状态在**同一个事务**里 |

## 两个关联字段（为什么是这两个）

| 方向 | 字段 | 作用 |
|---|---|---|
| 业务 → 流程 | `biz_fill_data.process_instance_id` | 从一条填报找到它的流程实例（approve 查待办用） |
| 流程 → 业务 | `ACT_HI_PROCINST.BUSINESS_KEY_`（= `String.valueOf(fillDataId)`） | 从流程实例反查业务记录（Listener 改状态用；流程结束后也能查） |

> `businessKey` 必须是**业务主键**，不能拼时间戳、不能用 fillTaskId —— 它是流程和业务之间唯一的桥。

## 事务边界

```
FillService.approve  @Transactional
 ├── 查 biz_fill_data（状态=1）
 ├── taskService.complete(taskId, {pass})
 │    ├── 删 ACT_RU_TASK
 │    ├── 派发 TASK_COMPLETED → Listener.onEvent（同线程、同事务）
 │    │       └── Listener 里 try/catch，异常只打日志（不抛，避免回滚流程推进）
 │    └── 引擎推进：网关 → endEvent → 流程实例结束
 └── 提交事务：业务状态 + 流程表一起提交 / 一起回滚
```

**为什么监听器里不抛异常**：监听器跑在 `complete` 的同一事务里，抛异常会把「任务完成 + 流程推进」一起回滚 —— 审批人点一百次都过不去。宁可暂时不一致（只打 warn），留给 W4 对账兜。
