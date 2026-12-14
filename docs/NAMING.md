# 命名约定

> 目的：命名不用每次现想。规则定了就照抄，只有规则没覆盖的才需要决策。
> 三条原则：**一致性 > 精炼**；**同一概念全项目统一一个词**；**不缩写**（`id`/`url`/`api` 例外）。

---

## 一、包结构（按域分包）

```
zyx.report.reportcoreservice
├── common/            跨域共用
│   ├── enums/         枚举（BizStatus、BizCodeEnum）
│   ├── exception/     BizException、GlobalExceptionHandler
│   └── result/        JsonData
├── indicator/         一个业务域 = 一个包
│   ├── controller/
│   ├── service/
│   ├── mapper/
│   ├── entity/        与表一一对应
│   └── dto/           入参 / 出参对象
├── task/
└── fill/
```

**规则**：新增业务就新建一个域包，不要在既有域里塞别的域的东西。

---

## 二、类名

| 类型 | 规则 | 实例 |
|---|---|---|
| 实体 | 表名 `biz_xxx` → `BizXxx` | `biz_fill_data` → `BizFillData` |
| 入参 DTO | 动作 + `DTO` | `FillSubmitDTO`、`IndicatorSaveDTO`、`ReportTaskCreateDTO` |
| 出参对象 | 名词 + `Node` / `VO` | `IndicatorNode` |
| Mapper | 实体名 + `Mapper` | `BizFillDataMapper` |
| Service | 域 + `Service`（**不建接口和 impl**） | `FillService` |
| Controller | 域 + `Controller` | `FillController` |
| 监听器 | 事件 + `Listener` | `FillTaskCompletedListener` |
| 定时任务 | 动作 + `Job` | `OutboxRelayJob`、`ReportCompensationJob` |
| 异常 | 语义 + `Exception` | `BizException` |
| 状态枚举 | `Biz` + 名词 | `BizStatus` |
| 错误码枚举 | `BizCodeEnum` | — |
| 校验分组 | `ValidationGroups.Inner` | 嵌套接口 `Create` / `Update` |

---

## 三、方法名（动词表，照着挑）

| 语义 | 动词 | 返回 | 实例 |
|---|---|---|---|
| 查列表 | `select...` | `List<T>` | `selectByReport`、`selectTree` |
| 查单条（查不到抛异常） | `get...` / `detail` | `T` | `detail` |
| 分页 | `page...` | `Page<T>` | `pageTodo` |
| 新增 | `create` | 主键 | `create` |
| 更新 | `update` | `void` | `update` |
| 停用（软删） | `disable` | `void` | `disable` |
| 绑定字段 | `bind...` | `int` | `bindProcessInstance` |
| 状态推进 | `cas...` / `transit` | `int` | `casStatus` |
| 业务动作 | 直接用业务动词 | 视情况 | `submit`、`publish`、`approve` |
| 校验 | `validate...` | `void`（失败抛异常） | `validateParent`、`validateDepth` |
| 转换 | `toXxx`（单）/ `toXxxs`（多） | 目标类型 | `toEntity`、`toEntities`、`toNode` |
| 判断 | `can...` / `is...` | `boolean` | `canTransit`、`isExpired` |

**不要用**：`process`、`handle`、`doXxx`、`execute` —— 看不出做什么。

---

## 四、变量名

| 场景 | 规则 | 反例 |
|---|---|---|
| 方法入参 | 用业务名，不用 `id`/`param`/`dto` | ❌ `id` ✅ `fillDataId` |
| 集合 | 复数 | ❌ `list` ✅ `items`、`nodes`、`rows` |
| 影响行数 | `rows` | ❌ `count`、`num` |
| 布尔 | `can*` / `is*` / `has*` | ❌ `flag` |
| 中间结果 | 说清是什么 | ❌ `tmp` ✅ `childrenByParent` |
| Map | `值By键` | ✅ `byParent`、`childrenByParent` |

**`childrenByParent` 这个命名值得记**：一眼看出"key 是 parent，value 是 children"。比自己起 `map1` 强一百倍。

---

## 五、表与字段

| 对象 | 规则 | 实例 |
|---|---|---|
| 表 | `biz_` + 业务名（snake_case，单数或集合看语义） | `biz_fill_data`、`biz_indicator` |
| 主键 | `id` | — |
| 外键 | `关联表_id` | `report_id`、`fill_data_id` |
| 唯一键 | `uk_` + 字段简写 | `uk_task_code`、`uk_task_report` |
| 普通索引 | `idx_` + 字段简写 | `idx_status_deadline` |
| 时间 | 语义 + `_time` | `submit_time`、`deadline` |
| 状态 | `status` 或 `业务_status` | `biz_status`、`status` |
| 软删 | `status = 0`（不建 `is_deleted`） | — |

---

## 六、接口路径

**已定的风格**（保持一致，不要中途换）：

```
GET    /indicator/tree?reportId=1       查询类：名词，无动词
GET    /indicator/list?reportId=1
GET    /indicator/{id}
POST   /indicator                        新增（集合路径）
PUT    /indicator                        修改（id 在 body）
PUT    /indicator/{id}/disable           状态变更：/{id}/{动作}
POST   /fill/{id}/submit
POST   /task/{id}/publish
POST   /fill/{id}/approve?pass=true
GET    /fill/todo?assignee=x
```

**规则**：
- 路径用**单数域名词**（`/indicator` 不是 `/indicators`）—— 已有代码如此，不要改
- 查询用名词（`/tree`、`/list`、`/todo`），操作用动词（`/submit`、`/publish`）
- 状态类动作用 `/{id}/{动作}`，不要 `POST /disableIndicator?id=1`

---

## 七、我给你的骨架长什么样

A 档代码，我只给到这一层，**实现体你自己写**：

```
【类】FillTaskCompletedListener（implements FlowableEventListener）
【职责】审批任务完成时，把业务状态从 1 推到 3 或 2

【方法】
- notify(FlowableEvent event) : void         入口，先判断 event 类型
- resolveFillDataId(String businessKey) : Long  解析业务主键
- transitAfterApprove(Long fillDataId, boolean pass) : void  分流改状态

【顺序】
1 过滤事件类型（只看 TASK_COMPLETED）
2 取 taskDefinitionKey，不是 approve 节点就直接返回
3 从 businessKey 解析 fillDataId
4 取流程变量 pass
5 调 casStatus 分流
6 CAS 返回 0 只 warn，不抛

【你自己要决定的】
- businessKey 解析失败（非数字）怎么处理
- taskDefinitionKey 有多个审批节点时怎么分支
```

给的是**结构 + 顺序 + 决策点**，不给 `if` 里面写什么。这样你写的时候必须自己想，面试才答得上。

---

## 八、命名遇到规则没覆盖的情况

问自己两个问题：

1. **项目里有没有同义的东西？** 有就沿用它的词（比如已有 `submit`，就不要新造 `commit`）
2. **半年后别人看到这个名字，能不能猜出它做什么？** 不能就换

还是不确定，直接问我，我给一个并说明理由 —— 但**理由要能复用**，不是"就这么叫"。
