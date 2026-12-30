# MySQL 语句复习卡

> 例子全部取自 report-system 的 9 张表。MySQL 8.0 语法。
> 用法：不要通读。写代码卡住时按「场景」查。

---

## 一、DDL：建表与改表

```sql
-- 建表（本项目的统一姿势：IF NOT EXISTS + 引擎 + 字符集 + 中文注释）
CREATE TABLE IF NOT EXISTS biz_report (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  report_code  VARCHAR(64)  NOT NULL COMMENT '报表编码',
  report_name  VARCHAR(128) NOT NULL COMMENT '报表名称',
  create_time  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_report_code (report_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='报表定义';

-- 加字段（生产环境注意：大表加字段会锁表，MySQL 8 支持 ONLINE 但要看类型）
ALTER TABLE biz_fill_data ADD COLUMN remark VARCHAR(255) NULL COMMENT '备注' AFTER biz_status;

-- 改字段类型
ALTER TABLE biz_fill_item MODIFY COLUMN value VARCHAR(512) NOT NULL COMMENT '填报值';

-- 加索引 / 删索引
ALTER TABLE biz_fill_data ADD INDEX idx_company_status (org_id, biz_status);
ALTER TABLE biz_fill_data DROP INDEX idx_company_status;

-- 查看表结构 / 索引
SHOW CREATE TABLE biz_indicator\G
SHOW INDEX FROM biz_indicator;
```

**要点**：`AFTER xxx` 控制字段顺序，可读性考虑；生产改表前先看表大小，`SHOW TABLE STATUS` 里的 `Rows` 和 `Data_length`。

---

## 二、DML：写入

### 1. 批量插入（明细表必须批量，别循环单插）

```sql
INSERT INTO biz_fill_item (fill_data_id, indicator_id, value) VALUES
  (1, 101, '1000.00'),
  (1, 102, '2000.00'),
  (1, 103, '3000.00');
```

一次 500–1000 行是常见批次。MyBatis 里用 `<foreach>` 拼，`rewriteBatchedStatements=true` 能让驱动合并成一条。

### 2. `INSERT IGNORE`：冲突就跳过

```sql
INSERT IGNORE INTO file_artifact (batch_no, status) VALUES ('RPT_1_20261205', 0);
```

**坑**：它不只忽略唯一键冲突，连"字段超长"这类错误也会变成 warning。严格模式下会截断数据。**只在明确知道可能冲突时用**。

### 3. `ON DUPLICATE KEY UPDATE`：Upsert（幂等认领的另一种写法）

```sql
INSERT INTO biz_report_record (batch_no, fill_data_id, report_status)
VALUES ('RPT_1_20261205', 1, 0)
ON DUPLICATE KEY UPDATE update_time = NOW();
```

**affected rows 的语义（面试常问）**：

| 返回值 | 含义 |
|---|---|
| 1 | 插入成功 |
| 2 | 更新了已有行 |
| 0 | 冲突但没实际改动 |

你的幂等入口用"插入冲突抛异常"和用"Upsert 看返回值"是两种实现，后者少一次异常开销，但要小心把"已成功"的记录又改回"处理中"——所以 `UPDATE` 子句里要带条件。

### 4. 条件更新（CAS，你 W2 要手写的）

```sql
UPDATE biz_fill_data
SET biz_status = 4, update_time = NOW()
WHERE id = 1 AND biz_status = 3;
```

`affected rows = 0` 就是"没抢到"。**别用 `UPDATE ... SET status=4 WHERE id=1`**，那是无条件覆盖。

### 5. 跨表更新

```sql
UPDATE biz_fill_data d
JOIN biz_fill_task t ON t.id = d.fill_task_id
SET d.report_id = t.report_id
WHERE d.report_id IS NULL;
```

### 6. 分批删除（清理 outbox，别一次删百万行）

```sql
DELETE FROM sys_outbox
WHERE status = 1 AND create_time < NOW() - INTERVAL 7 DAY
LIMIT 1000;
```

循环执行到 affected rows = 0 为止。一次删太多会长时间持锁、撑大 undo。

---

## 三、查询：真的会用到的

### 1. 分页

```sql
SELECT * FROM biz_fill_data WHERE org_id = 10 ORDER BY update_time DESC LIMIT 20 OFFSET 0;
```

### 2. 深翻页（`LIMIT 100000, 20` 会越来越慢）

```sql
-- 慢：扫 100020 行再丢掉前 10 万
SELECT * FROM biz_fill_item WHERE fill_data_id = 1 ORDER BY id LIMIT 100000, 20;

-- 快：延迟关联，先在索引上跳，再回表取 20 行
SELECT f.* FROM biz_fill_item f
JOIN (SELECT id FROM biz_fill_item WHERE fill_data_id = 1 ORDER BY id LIMIT 100000, 20) t
  ON f.id = t.id;
```

### 3. 左连接找"没有"（找还没填报的企业）

```sql
SELECT t.id, t.task_name
FROM biz_fill_task t
LEFT JOIN biz_fill_data d ON d.fill_task_id = t.id
WHERE d.id IS NULL;
```

等价写法 `NOT EXISTS` 通常更快，`NOT IN` 遇到 NULL 会踩坑（`NOT IN (NULL)` 永远不成立）。

### 4. 聚合 + 过滤（HAVING）

```sql
-- 每张报表的填报完成率
SELECT t.report_id,
       COUNT(*) AS total,
       SUM(CASE WHEN d.biz_status = 5 THEN 1 ELSE 0 END) AS done,
       ROUND(SUM(CASE WHEN d.biz_status = 5 THEN 1 ELSE 0 END) / COUNT(*) * 100, 2) AS rate
FROM biz_fill_task t
JOIN biz_fill_data d ON d.fill_task_id = t.id
GROUP BY t.report_id
HAVING total > 0
ORDER BY rate DESC;
```

### 5. 行转列（按指标展开，生成报表）

```sql
SELECT fill_data_id,
       MAX(CASE WHEN indicator_id = 101 THEN value END) AS `营业收入`,
       MAX(CASE WHEN indicator_id = 102 THEN value END) AS `营业成本`
FROM biz_fill_item
WHERE fill_data_id IN (1, 2, 3)
GROUP BY fill_data_id;
```

`MAX` 在这里只是取唯一值的手段，换成 `SUM` 也行 —— 因为 group by 之后每个指标只剩一行。

### 6. 每组取最新一条（窗口函数，MySQL 8）

```sql
SELECT * FROM (
  SELECT r.*,
         ROW_NUMBER() OVER (PARTITION BY fill_data_id ORDER BY create_time DESC) AS rn
  FROM biz_report_record r
) t
WHERE rn = 1;
```

8.0 之前要写关联子查询，现在直接用窗口函数。

### 7. 查重复数据并保留最小 id

```sql
-- 找出重复的批次号
SELECT batch_no, COUNT(*) AS c
FROM biz_report_record
GROUP BY batch_no
HAVING c > 1;

-- 删掉重复，只留 id 最小的（必须套一层派生表，否则 MySQL 报 1093）
DELETE FROM biz_report_record
WHERE id NOT IN (
  SELECT min_id FROM (SELECT MIN(id) AS min_id FROM biz_report_record GROUP BY batch_no) x
);
```

### 8. 递归查指标树（CTE）

```sql
WITH RECURSIVE tree AS (
  SELECT id, parent_id, indicator_code, indicator_name, 1 AS depth
  FROM biz_indicator
  WHERE report_id = 1 AND parent_id = 0
  UNION ALL
  SELECT i.id, i.parent_id, i.indicator_code, i.indicator_name, t.depth + 1
  FROM biz_indicator i
  JOIN tree t ON i.parent_id = t.id
)
SELECT * FROM tree ORDER BY depth, id;
```

这是"树形结构用 SQL 怎么查"的标准答案。但注意：**你的项目里不推荐用它做日常查询** —— 每次都要遍历全树，不如按层查（先查父节点，再 `where parent_id in (...)`）。递归 CTE 适合"导出整棵树""校验层级深度"这类一次性任务。

### 9. `EXISTS` vs `IN` vs `JOIN`

```sql
-- 判断存在：EXISTS 通常优于 IN（IN 的子查询结果集会物化）
SELECT * FROM biz_fill_task t
WHERE EXISTS (SELECT 1 FROM biz_fill_data d WHERE d.fill_task_id = t.id AND d.biz_status = 5);
```

外键字段非空时，`IN` 和 `EXISTS` 优化器往往能改写成一回事；有 NULL 时行为不同，这是考点。

### 10. `CASE` 表达式：能用 ≠ 该用

`CASE` 在 SQL 里有两个战场，价值完全不同。

**战场一：条件聚合（必须会）**

```sql
-- 一条 SQL 出多个口径，比拆三条 SQL 少扫两遍表
SELECT count(*)                                                  AS total,
       sum(CASE WHEN biz_status = 5 THEN 1 ELSE 0 END)           AS 已上报,
       sum(CASE WHEN biz_status = 6 THEN 1 ELSE 0 END)           AS 上报失败,
       sum(CASE WHEN biz_status = 5 THEN 1 ELSE 0 END) / count(*) AS 完成率
FROM biz_fill_data;
```

行转列（见第 5 条）也是同一个原理。**这两件事没有替代语法**，必须会写。

**战场二：把状态码翻译成中文（能写，但别写进业务代码）**

```sql
SELECT biz_status,
       CASE biz_status WHEN 5 THEN '已上报' WHEN 6 THEN '上报失败' END AS status_name,
       count(*)
FROM biz_fill_data
GROUP BY biz_status;
```

看着没问题，但它属于**不该进仓库的 SQL**。原因不是语法，是边界：

| 方案 | 状态文案在哪 | 改文案要不要发版 | 适合 |
|---|---|---|---|
| SQL 里写 `CASE` | 数据库查询里 | 要 | 临时排查、导报表、文档示例 |
| `ELT(biz_status+1, '待填报', ...)` | 同上 | 要，且可读性差 | 别人的代码，能读懂就行，别主动用 |
| 字典表 `sys_status_dict` + JOIN | 数据库表里 | 不用，运营可改 | 状态可配置 / 多语言 |
| **应用层枚举 + DTO** | 代码里 | 要，但改一处 | **业务系统的正确位置** |

判断标准一句话：**这段 SQL 会不会进代码仓库、被人长期调用？** 会 → 别写文案；不会 → 随便写。

**本项目的约定**：库里只存码值（`0`–`6`），SQL 一律只查数值，中文由 `BizStatus` 枚举翻译后塞进 DTO。这样"改一句文案"不会变成"改一条 SQL + 发一次版"。

> 反面教材：`CASE` 写在 Mapper 的 XML 里，前端还自己又维护一份映射 —— 两份文案迟早不一致，运营看到的和报表导出的对不上。

---

## 四、事务与锁

```sql
-- 手动事务
START TRANSACTION;
UPDATE biz_fill_data SET biz_status = 4 WHERE id = 1 AND biz_status = 3;
INSERT INTO sys_outbox (biz_key, topic, status) VALUES ('RPT_1_20261205', 'report-file-generate', 0);
COMMIT;   -- 或 ROLLBACK;

-- 保存点（部分回滚，少用）
SAVEPOINT sp1;
ROLLBACK TO sp1;

-- 悲观锁：锁住这一行，别人改不了
SELECT * FROM biz_fill_data WHERE id = 1 FOR UPDATE;

-- 8.0：等不到锁直接报错，不阻塞
SELECT * FROM biz_fill_data WHERE id = 1 FOR UPDATE NOWAIT;

-- 隔离级别
SELECT @@transaction_isolation;
SET SESSION TRANSACTION ISOLATION LEVEL READ COMMITTED;
```

**乐观锁 vs 悲观锁的选择**：你的项目用乐观锁（`version` + CAS），因为冲突概率低、不想持锁。悲观锁适合"必须先读到最新值再决定"的场景，比如扣库存。

---

## 五、排查命令（线上排障的顺序）

```sql
-- 1. 谁在跑什么
SHOW PROCESSLIST;                    -- 或 SELECT * FROM information_schema.processlist;
KILL 12345;                          -- 杀掉卡住的连接

-- 2. 这条 SQL 怎么执行
EXPLAIN SELECT ...;
EXPLAIN ANALYZE SELECT ...;          -- 8.0.18+，给真实耗时，比 EXPLAIN 准

-- 3. 有没有锁等待
SELECT * FROM performance_schema.data_locks;      -- 8.0
SELECT * FROM information_schema.innodb_trx;      -- 长事务

-- 4. InnoDB 状态
SHOW ENGINE INNODB STATUS\G

-- 5. 慢日志
SET GLOBAL slow_query_log = ON;
SET GLOBAL long_query_time = 1;
SHOW VARIABLES LIKE 'slow_query_log_file';

-- 6. 表有多大
SHOW TABLE STATUS LIKE 'biz_fill_item'\G
```

---

## 六、面试高频十题（每题一句解法）

| # | 问题 | 解法关键词 |
|---|---|---|
| 1 | 查出每家企业最新一条上报记录 | 窗口函数 `ROW_NUMBER() OVER (PARTITION BY ...)` |
| 2 | 找还没填报的任务 | `LEFT JOIN ... WHERE IS NULL` 或 `NOT EXISTS` |
| 3 | 统计每张报表的完成率 | `SUM(CASE WHEN ...)` + `GROUP BY` |
| 4 | 一行显示多个指标（行转列） | `MAX(CASE WHEN indicator_id = ? THEN value END)` |
| 5 | 每组取前 N 条 | 窗口函数 + `WHERE rn <= N` |
| 6 | 查重复并只留一条 | `GROUP BY ... HAVING COUNT(*) > 1` + `NOT IN (派生表)` |
| 7 | 树形结构怎么查 | 递归 CTE，或应用层按层查 |
| 8 | 这条 SQL 为什么慢 | `EXPLAIN` 看 `type` / `rows` / `Extra`，再决定加什么索引 |
| 9 | 深翻页怎么优化 | 延迟关联 / 游标（`where id > 上一页最后 id`） |
| 10 | 怎么防重复提交 | 唯一索引 + `INSERT` 冲突 或 Upsert，配合状态 CAS |

---

## 七、易错点清单

1. **`NOT IN` 子查询里有 NULL** → 结果永远为空。用 `NOT EXISTS`。
2. **`GROUP BY` 后 select 非聚合列** → 关掉 `ONLY_FULL_GROUP_BY` 才能跑，别关，改写 SQL。
3. **`LEFT JOIN` 后在 where 里过滤右表** → 变成了内连接。条件要放 `ON` 里。
4. **`COUNT(*)` vs `COUNT(col)`** → 后者不统计 NULL 行。
5. **`LIMIT` 不能跟 `IN` 子查询** → MySQL 不支持 `IN (SELECT ... LIMIT ...)`，要套派生表。
6. **删改前一定先 `SELECT` 同样条件**，确认命中行数。
7. **`UPDATE` 不带 `WHERE`** → 全表更新。手滑一次就是事故。
8. **唯一索引对 NULL 失效** → 你的 `parent_id NOT NULL DEFAULT 0` 就是为这个。
9. **`utf8` 不是 `utf8mb4`** → 存不了 emoji 和部分生僻字，建库时就定死 `utf8mb4`。
10. **`DATETIME` vs `TIMESTAMP`** → 后者有时区转换和 2038 年限，业务时间用 `DATETIME`。
11. **`LIKE` 里的 `_` 是通配符不是下划线** → `'RPT_1%'` 会匹配到 `RPT_10_...`。要么写 `'RPT\_1\_%'`，要么别用字符串当过滤条件，用真正的业务主键列。
12. **能用主键/索引列过滤，就别用格式化字符串拼凑条件** → 号段规则一改，所有 `LIKE` 全废，而 `where fill_data_id = ?` 永远有效。

---

_创建于 2026-12-05。写 SQL 卡住时按「场景」查，不要从头读。_
