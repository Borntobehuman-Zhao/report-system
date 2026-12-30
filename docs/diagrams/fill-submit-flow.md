# 填报提交：完整流程

> 对应代码：`FillController#submit` → `FillService#submit`
> 图形版：同目录 `fill-submit-flow.svg`（本文件是可编辑的源）

## 一句话

**校验形状 → 转成实体 → 事务内检查能不能改 → 备料 → 扣扳机 → 统一返回。**

## 流程图

```mermaid
flowchart TD
    A["POST /fill/{id}/submit<br/>body: {items:[{indicatorId,value}]}"]
    B["Jackson 反序列化<br/>→ FillSubmitDTO"]
    C["@Valid 校验<br/>items 非空 / 元素字段非空 + 长度"]
    D["Controller.toEntities<br/>DTO → List&lt;BizFillItem&gt;（只搬字段）"]

    subgraph TX["Service.submit · @Transactional（事务边界）"]
        direction TB
        E1["① selectById<br/>查记录 + 当前状态"]
        E2["② canTransit<br/>白名单校验"]
        E3["③ deleteByFillDataId + insertBatch<br/>先删后插"]
        E4["④ casStatus(0 → 1)<br/>并发兜底"]
        E1 --> E2 --> E3 --> E4
    end

    F["JsonData{code:0} → HTTP 200<br/>biz_status=1，明细已写入"]

    G["400000 参数不合法<br/>Service 未被调用"]
    H["130001 / 130002<br/>记录不存在 / 非法迁移"]
    I["500000 系统繁忙<br/>堆栈只进日志"]

    A --> B --> C --> D --> TX --> F
    C -.校验失败.-> G
    TX -.业务失败.-> H
    TX -.系统异常.-> I
```

## 每一步在做什么

| 步骤 | 动作 | 失败时 | 失败原因归属 |
|---|---|---|---|
| 1 | 接收请求：id 走路径，数据走 body | — | — |
| 2 | Jackson 反序列化成 `FillSubmitDTO` | `HttpMessageNotReadableException` | 前端（应为 400000） |
| 3 | `@Valid` 校验 | `MethodArgumentNotValidException` | 前端 400000 |
| 4 | 转实体，不设 `fillDataId` | — | — |
| 5 | 事务开始 | — | — |
| 6-① | 查记录与状态 | `130001` | 前端/业务 |
| 6-② | 白名单校验迁移合法性 | `130002` | 业务 |
| 6-③ | 删旧明细 + 写新明细 | 抛异常 → 回滚 | 后端/数据 |
| 6-④ | CAS 0→1 | `rows=0` → `130002` | 并发 |
| 7 | 统一返回 `JsonData` | — | — |

## 三个设计要点

### 1. 事务边界在 Service，不在 Controller

- Controller 里的事务会让范围过大（参数处理也占连接）
- Controller 再调别的 Service 时，会莫名并进同一事务

**事务边界 = 一次业务操作的边界**，这里是"提交一张报表"。

### 2. ② 和 ④ 都要，分工不同

| 只做 | 后果 |
|---|---|
| 只做 ②（先查再改） | 两个请求同时查到"待填报"，都通过校验 → 状态被改两次 |
| 只做 ④（CAS） | 用户在"已上报"状态点提交，看到"并发冲突，请重试" → 提示误导 |

**② 负责说人话，④ 负责兜住并发。**

### 3. 顺序：检查 → 备料 → 扣扳机

```java
① 有没有这个东西
② 允不允许这么改
③ 把要存的东西存好
④ 真的改
```

顺序反了会出现"状态说提交了、数据说没有"。少了 `@Transactional` 会出现"扣了扳机，料没备齐"。

## 三个异常出口，对应三种责任

| 出口 | 谁的锅 | 前端该怎么做 |
|---|---|---|
| `400000` | 前端传错了 | 提示用户修改 |
| `130001` / `130002` | 业务状态不允许 | 刷新页面看最新状态 |
| `500000` | 后端出问题 | 稍后重试或找人 |

这个分类是给前端"决定怎么办"用的。全都返回 500000 等于让前端瞎猜。

## 已知缺口（待补）

- [ ] 提交前未校验"指标是否属于该报表 / 是否为分组节点 / 是否已停用"（会导致跨报表指标入库）
- [ ] 未校验必填指标（`biz_indicator.is_required = 1`）是否有值
- [ ] `HttpMessageNotReadableException` 未单独处理，落到兜底返回 500000

## 这套骨架的复用

W3 审批通过、W4 触发上报，都是同一个骨架：

```
校验入参 → 进事务 → 检查状态 → 写业务数据 → CAS 改状态 → 统一返回
```

只是 ①②③④ 的内容不同。**记住骨架，比记住代码有用。**
