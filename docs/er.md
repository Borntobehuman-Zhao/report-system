# 数据模型（ER）

> 9 张表：7 张业务表 + 2 张技术表。业务模型按「国资委下发模板 → 上报任务 → 填报 → 上报文件」四层组织。
> 配套可视化见对话中的 ER 图；本文件是**写 DDL 时的对照表**，改结构直接改这里。

## 目录

- [第 1 图 模板层：报表与指标](#第-1-图-模板层报表与指标)
- [第 2 图 任务与填报](#第-2-图-任务与填报)
- [第 3 图 上报与技术表](#第-3-图-上报与技术表)
- [建表顺序](#建表顺序)
- [三条硬约束](#三条硬约束)

---

## 第 1 图 模板层：报表与指标

系统交付给**单个填报主体**使用（集团子公司数据汇总后由母公司录入，不另建主体）。指标字典由国资委统一发放，全局一套 —— 所以字典表里没有组织字段，`biz_fill_data.org_id` 当前固定为 1。

```mermaid
erDiagram
    报表 ||--o{ 指标 : "包含"

    报表 {
        bigint id PK "主键"
        varchar report_code "报表编码，与版本联合唯一"
        varchar report_name "报表名称"
        varchar template_version "模板版本，默认 2026；国资委改版时新增一条"
        varchar period_type "周期：月报/季报/年报"
        int sort_no "顺序"
        tinyint status "1启用 0停用"
    }

    指标 {
        bigint id PK "主键"
        bigint report_id FK "所属报表"
        bigint parent_id "父节点，0 表示根"
        varchar indicator_code "编码，同一父节点下唯一"
        varchar indicator_name "指标名称"
        tinyint node_type "1分组 2指标"
        tinyint data_type "1数值 2文本 3日期"
        varchar unit "单位：万元/人/%"
        tinyint decimal_places "小数位"
        int sort_no "同级顺序"
        tinyint is_required "是否必填"
        tinyint is_sensitive "是否敏感指标（脱敏预留）"
        tinyint status "1启用 0停用"
    }
```

指标树自引用（`parent_id`），不存 `path`。查子树先查父再按 `parent_id in (...)` 批量取子。

---

## 第 2 图 任务与填报

```mermaid
erDiagram
    上报任务 ||--o{ 填报任务 : "按报表派生"
    报表 ||--o{ 填报任务 : "被引用"
    填报任务 ||--o{ 填报数据 : "按企业展开"
    填报数据 ||--o{ 填报明细 : "按指标展开"

    上报任务 {
        bigint id PK "主键"
        varchar task_code UK "上报任务编码"
        varchar task_name "名称，如 2026Q1 国资上报"
        varchar period "所属周期"
        varchar trigger_type "manual 手动 / cron 定时"
        varchar cron_expr "自动发放规则"
        datetime deadline "上报截止"
        tinyint status "1草稿 2已发布 3已完成"
    }

    填报任务 {
        bigint id PK "主键"
        bigint report_task_id FK "上报任务"
        bigint report_id FK "报表"
        datetime deadline "填报截止"
        tinyint status "1待填报 2填报中 3已完成"
    }

    填报数据 {
        bigint id PK "主键"
        bigint fill_task_id FK "填报任务"
        bigint report_id "冗余：所属报表，便于按报表查"
        bigint org_id "填报单位，单主体固定为1"
        tinyint biz_status "0待填报 1待审批 2已退回 3待上报 4上报中 5已上报 6上报失败"
        varchar process_instance_id "Flowable 流程实例ID"
        int version "乐观锁"
    }

    填报明细 {
        bigint id PK "主键"
        bigint fill_data_id FK "填报数据"
        bigint indicator_id FK "指标"
        varchar value "填报值，按 data_type 解释"
    }
```

唯一键：`填报任务 uk(report_task_id, report_id)`、`填报数据 uk(fill_task_id, org_id)`、`填报明细 uk(fill_data_id, indicator_id)`。

---

## 第 3 图 上报与技术表

批次粒度 = **企业 × 填报任务**，即一张报表一个 XML、一个 Zip（Zip 是国资委对接系统的要求）。

```mermaid
erDiagram
    填报数据 ||--o{ 上报批次 : "触发"
    上报批次 ||--|| 文件产物 : "对应"
    上报批次 ||--o{ 消息表 : "投递"

    上报批次 {
        bigint id PK "主键"
        varchar batch_no UK "批次号 RPT_{fillDataId}_{yyyyMMdd}"
        bigint fill_data_id FK "填报数据"
        tinyint report_status "0处理中 1成功 2失败"
        varchar file_url "文件地址"
        varchar error_msg "失败原因"
        int retry_count "重试次数"
    }

    文件产物 {
        bigint id PK "主键"
        varchar batch_no UK "批次号"
        varchar object_key "MinIO 对象键"
        varchar file_name "文件名"
        bigint file_size "字节数"
        varchar md5 "校验值"
        tinyint status "0处理中 1成功 2失败"
    }

    消息表 {
        bigint id PK "主键"
        varchar biz_key "业务键（批次号）"
        varchar topic "消息主题"
        text payload "消息体，只放 ID"
        tinyint status "0待发送 1已发送 2失败"
        int retry_count "重试次数"
        datetime next_retry_time "下次重试时间"
    }
```

`file_artifact` 归 file-service 写；`sys_outbox`、`biz_report_record` 归 core 写。

---

## 建表顺序

```
biz_report → biz_indicator
biz_report_task → biz_fill_task → biz_fill_data → biz_fill_item
biz_report_record → file_artifact
sys_outbox
```

不建物理外键，靠索引 + 应用层校验。

---

## 三条硬约束

**1. `parent_id` 必须 `NOT NULL DEFAULT 0`**

MySQL 唯一索引中 `NULL` 不参与比较（`NULL != NULL`）。若根节点 `parent_id` 存 `NULL`，`uk(report_id, parent_id, indicator_code)` 对根节点就失效了 —— 同一报表下两个根节点都能叫 `01`。

**2. `node_type=1` 的分组节点不可填报**

`biz_fill_item` 只允许 `indicator_id` 指向 `node_type=2` 的指标。数据库不建触发器，校验放在 application 层。

**3. 编码唯一性作用域**

`uk(report_id, parent_id, indicator_code)` 表示"同一报表、同一父节点下编码唯一"。跨父节点、跨报表都允许重复 —— 这是报表编码的常态，不是例外。

---

_更新于 2026-12-05。模型变更请同步本文与 `docs/ROADMAP.md` 第 3.2 节。_
