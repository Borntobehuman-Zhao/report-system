# 踩坑记录

> 只记**已经踩过**的坑。每条四段：现象 / 原因 / 解决 / 教训。
> 新坑直接往下追加，编号连续；已解决的不要删，删了就白踩了。

## 快速索引

| 关键词 | 条目 |
|---|---|
| 提交错了目录、文件数不对 | A1 |
| 中文乱码、淇敼 | A2 |
| `no upstream branch` | A3 |
| `LF will be replaced by CRLF` | A4 |
| `Program Files`、UAC | A5 |
| 改了配置没反应 | B1、B2 |
| 连到了 `nacos` 库 | B3 |
| `Cannot load driver class` | B4 |
| 启动失败、`No spring.config.import` | B5 |
| 改密码不生效、几小时后突然报错 | B6 |
| 建表脚本放错目录 | C1 |
| Nacos 控制台打不开 | C2 |
| `403`、鉴权失败 | C3 |
| `docker API`、`npipe` | C4 |
| 端口被占用 | C5 |
| 停机刷 NPE | D1 |
| 启动报 Bean 循环依赖、`@Lazy` | E1 |
| `Couldn't serialize value`、流程变量 | E2 |
| `businessKey` 反查、`Long.valueOf` | E3 |
| `submit_time` 被改、`casStatus` | E4 |
| `TRUNCATE` Flowable 表后 `Duplicate column` | E5 |
| 满屏找不到 `getXxx`、Lombok 失效 | E6 |

---

## A. Git 与仓库

### A1 提交进了另一个目录

- **现象**：`git add .` 只暂存了 15 个文件，`commit` 成功，但里面没有 core/file 服务。
- **原因**：终端停在 `D:\Program Files\AIProject\report-system`（12-02 的旧脚手架，只有 gateway），与真实工程 `D:\AIProject\report-system` 同名。
- **解决**：`git status -sb` 看分支和路径确认工程；旧仓库执行 `git remote remove origin` 防止误推；旧目录归档后删除。
- **教训**：git 认的是**当前目录**，不是你脑子里的项目。前两步"成功"不代表做对了事，且它永远不会告诉你搞错了。

### A2 提交信息里中文显示成「淇敼」

- **现象**：`git log` 显示 `[master cfbb2b8] 淇敼log4j2...`。
- **原因**：存储没问题（字节是 UTF-8），是 PowerShell 5.1 用代码页 936 解码 UTF-8 字节导致的显示错乱。用 `git log -1 --format=%B | od -An -tx1` 验证：`e4 bf ae` 正是「修」。
- **解决**：`chcp 65001` + `[Console]::OutputEncoding = [Text.Encoding]::UTF8`，写进 `$PROFILE` 永久生效。**不要 amend**，提交本来就没错。
- **教训**：看到「淇敼」「鐨勬」这类字，一律是 UTF-8 被当 GBK 读。

### A3 `fatal: The current branch master has no upstream branch`

- **现象**：`git push` 被拒，提示 `--set-upstream`。
- **原因**：该分支从未推送过，`.git/config` 里没有 `branch.master.remote/merge`。默认 `push.default=simple` 要求分支已有上游。
- **解决**：正常仓库用 `git push -u origin main`（一次即可，终身有效）；想恢复旧手感可 `git config --global push.autoSetupRemote true`。
- **教训**：`git status -sb` 第一行就是答案 —— 有 `...origin/main` 说明有上游，只有一个分支名说明没有。

### A4 `warning: LF will be replaced by CRLF`

- **现象**：每次 `git add` 刷一屏警告。
- **原因**：本地 `core.autocrlf=true`，提交时 CRLF→LF、检出时 LF→CRLF。
- **解决**：无需处理。要彻底统一行尾，用 `.gitattributes` 显式声明 `* text=auto`。
- **教训**：这类 warning 不影响内容，但会淹没真正的报错，值得知道它是无害的。

### A5 项目建在 `C:\Program Files` 下

- **现象**：暂无故障，但路径含空格 + 受保护目录。
- **原因**：建工程时随手选了默认目录。
- **解决**：迁到 `D:\AIProject\` 这类普通目录。
- **教训**：UAC、Docker 挂载、IDE 索引、Shell 引号都会在这类路径上闹脾气，一开始就别放。

---

## B. Spring 配置与数据源

### B1 改了 Nacos 配置，服务毫无反应（无依赖）

- **现象**：Nacos 上配好 `spring.datasource.*`，重启后无 Hikari 日志、无报错。
- **原因**：`report-core-service` 的 pom 里没有 `spring-boot-starter-jdbc`。`DataSourceAutoConfiguration` 是 `@ConditionalOnClass` 条件装配，classpath 缺类就整段不生效，配置被静默忽略。
- **解决**：加 `spring-boot-starter-jdbc` + `mysql-connector-j`（版本由父 POM 的 BOM 管，不写版本号）。
- **教训**：**配置项只在对应自动配置被激活时才有意义**，否则不报错、不打日志。

### B2 有依赖了，还是没有 Hikari 日志（懒初始化）

- **现象**：依赖加了、配置也对了，启动仍然一条 Hikari 都没有。
- **原因**：`HikariDataSource` 用无参构造 + setter 创建，**首次 `getConnection()` 才建池**。项目里没有任何代码用数据库，池从未被唤醒。
- **解决**：写一个 `CommandLineRunner` 探针执行 `select 1`，或用 actuator 的 `/actuator/health` 触发。
- **教训**：判断"配置生效"的标准不是启动日志，而是**有没有消费者读它**。

### B3 配置写的是 `report_db`，实际连的是 `nacos`

- **现象**：探针打印 `当前库 = nacos`，且不报错。
- **原因**：`spring-boot-docker-compose` 扫描 compose，发现名为 `mysql` 的服务，用容器环境 `MYSQL_DATABASE=nacos` 生成 `JdbcConnectionDetails`，**优先级高于 `spring.datasource.*`** 并覆盖了它。root 有全库权限，所以静默连错。
- **解决**：三个服务 `application.yml` 设 `spring.docker.compose.enabled: false`，启动前手动 `docker compose up -d`。
- **教训**：配置不生效有三种形态 —— 没人读（B1）、没调用（B2）、被更高优先级覆盖（B3）。三种都不报错。

### B4 `Cannot load driver class: com.mysql.cj.JDBC.Driver`

- **现象**：加上 JDBC 依赖后启动失败。
- **原因**：类名大小写写错，正确是 `com.mysql.cj.jdbc.Driver`（`jdbc` 全小写）。Java 类名区分大小写。
- **解决**：改 Nacos 里的 `driver-class-name`。
- **教训**：依赖缺失时这个错**不会暴露**（没人加载驱动），加依赖的瞬间才炸 —— 修配置要和加依赖一起做。

### B5 注释掉 `spring.config.import` 后启动直接失败

- **现象**：`APPLICATION FAILED TO START`，描述是 `No spring.config.import property has been defined`。
- **原因**：SCA 2025 带一个 import 检查 —— classpath 上有 `nacos-config` 但没声明 `spring.config.import` 时，**启动阶段主动 fail fast**，根本走不到数据源那一步。
- **解决**：恢复 import；或改成 `optional:nacos:`（配置中心可选时用）；或 `spring.cloud.nacos.config.import-check.enabled=false`（仅在确实不用配置中心时）。
- **教训**：这类前置检查是框架替你写的文档 —— 报错的 `Action` 段直接列出了三个选项，比查文档快。

### B6 在 Nacos 改了数据库密码，服务毫无反应

- **现象**：改完不报错、业务正常；几小时后突然 `Access denied`。
- **原因**：`refreshEnabled` 只更新 Environment 里的**值**，不重建 `DataSource`。连接池已有 10 条物理连接，MySQL 只在建连握手时校验密码，复用连接不校验。
- **解决**：连接类配置（url/用户名/密码/池大小）改完**必须重启**。想验证是否生效：重启，或 kill 掉现有连接后触发一次查询。
- **教训**：延迟故障最危险 —— 改完没反应 ≠ 生效了，只是还没被用到。无状态的配置能热更，有状态的资源必须重建。

---

## C. 基础设施

### C1 `mysql-init` 里的脚本只在空卷时执行（预防，非实际踩坑）

- **背景**：`docker-entrypoint-initdb.d` 里的 SQL ①只在数据目录为空时执行一次 ②按文件名字母序执行 ③会被导入到 `MYSQL_DATABASE` 指定的库（本项目是 `nacos`）。
- **本项目的用法**：业务 DDL 的唯一来源是 `mysql-init/report_db.sql`，文件自带 `CREATE DATABASE IF NOT EXISTS report_db;` + `USE report_db;`，所以字母序执行时不会建错库。空卷时随容器自动执行；**已有卷时不重跑，改结构要手工执行同一文件**。
- **教训**：初始化脚本是 provisioning（一次性），不是 migration（持续演进）。靠它建表可以，靠它**演进**表结构不行 —— 那需要 Flyway 这类迁移工具。

### C2 Nacos 3.x 控制台打不开

- **现象**：`localhost:8848` 打开不是控制台。
- **原因**：3.x 端口分离 —— 控制台 8080、HTTP API 8848、gRPC 9848。
- **解决**：浏览器用 `http://localhost:8080`；服务端 `server-addr` 仍写 `8848`；`9848` 必须映射，否则客户端连不上。
- **教训**：升级大版本先看端口表，别按 2.x 的记忆配。

### C3 Nacos 鉴权

- **现象**：服务注册失败或控制台登不进。
- **原因**：Nacos 3.x 默认开启鉴权，`NACOS_AUTH_TOKEN` 需 Base64 且解码后 ≥ 32 字节，`IDENTITY_KEY/VALUE` 不能为空。
- **解决**：写进 `.env`，注册中心与配置中心共用一组账号。
- **教训**：`NACOS_AUTH_TOKEN` 是鉴权密钥，不是普通密码，长度不够直接起不来。

### C4 `failed to connect to the docker API at npipe://...`

- **现象**：任何 docker 命令都失败，提示找不到管道。
- **原因**：Docker Desktop 没启动（或 WSL 后端未就绪）。
- **解决**：先启动 Docker Desktop，等鲸鱼图标变绿，`docker ps` 能出结果再动项目。
- **教训**：这个项目 80% 的"配置不生效"其实是容器没起来，先 `docker ps` 再怀疑代码。

### C5 端口被占用（预防）

- **现象**：容器起不来，或请求打到了别的服务。
- **原因**：MinIO 默认 9000/9001，与原先的 gateway/file 端口冲突。
- **解决**：应用统一挪到 9100/9101/9102，把 9000/9001 留给 MinIO。
- **教训**：加基础设施前先列一张端口表，比事后改代码便宜。

---

## D. 日志

### D1 停机时刷一屏 `NotifyCenter.INSTANCE is null`

- **现象**：每次停服务输出 8 条 ERROR，全在 `SpringApplicationShutdownHook` 线程。
- **原因**：nacos-client 3.0.3 的 shutdown hook 先把 `NotifyCenter` 单例置空，SCA 的 `NacosGracefulShutdownDelegate` 后执行又去发事件 → NPE。停机顺序冲突。
- **解决**：`log4j2.xml` 里把 `com.alibaba.nacos.common.notify.NotifyCenter` 和 `com.alibaba.cloud.nacos.registry.NacosGracefulShutdownDelegate` 两个 logger 设为 `OFF`。
- **教训**：看红字先看**线程名** —— `SpringApplicationShutdownHook` 多是停机噪音，`main` 和 `http-nio-*` 才是真问题。

---

## E. Flowable 与事务

### E1 启动失败：`The dependencies of some of the beans form a cycle`

- **现象**：加了审批监听器后 `mvn spring-boot:run` / IDEA 启动直接失败，报
  `fillController → fillService → runtimeServiceBean → ... → flowableConfig → fillTaskCompletedListener` 成环。
- **原因**：`FillService` 注入了 `RuntimeService`；而 `RuntimeService` 所在的 `ProcessEngine` 初始化时要先回调 `FlowableConfig` 提供的 `ProcessEngineConfigurationConfigurer`；`FlowableConfig` 注入了监听器；监听器又注入了 `FillService` —— 环闭合。Spring Boot 3 默认不许循环引用。
- **解决**：监听器的两个依赖（`RuntimeService`、`FillService`）都用 `@Lazy` 构造注入（代理），创建监听器时不立即触发目标 Bean。手写构造器加 `@Lazy`，因为 Lombok 的 `@RequiredArgsConstructor` 默认不把 `@Lazy` 复制到构造参数。
- **教训**：**给 Flowable 注册监听器时，只要监听器里用到业务 Service，而业务 Service 又用了 RuntimeService/TaskService，就会成环。** 用 `@Lazy` 打断，不要靠 `spring.main.allow-circular-references=true` 遮掩。

### E2 `Couldn't serialize value '[BizFillItem(id=null, ...)]'`

- **现象**：提交接口 500，日志 `FlowableException: Couldn't serialize value '[BizFillItem...]'`，事务回滚，`biz_status` 仍为 0。
- **原因**：`startProcessInstanceByKey(key, businessKey, Map.of(key, items))` 把 `List<BizFillItem>` 传成了流程变量。Flowable 非基础类型走 Java 序列化写 `ACT_GE_BYTEARRAY`，而 `BizFillItem` 没实现 `Serializable`。
- **解决**：流程变量只放标量（`fillDataId`、`pass`）；明细本来就在 `biz_fill_item` 表里，按 `fillDataId` 查库即可。
- **教训**：**流程变量是给网关条件和监听器读的小值，不是数据容器。** 把业务对象塞进去会让引擎表膨胀，还多一份需要同步的副本。

### E3 `businessKey` 写成 `fillTaskId + System.currentTimeMillis()`

- **现象**：流程能起、待办能查，但监听器拿 `Long.valueOf(businessKey)` 直接 `NumberFormatException`；同一条记录两次提交查到不同的 Key。
- **原因**：`businessKey` 是「流程实例守护哪条业务记录」的唯一标识，必须**确定、可解析、是业务主键**。时间戳让它不可反查，`fillTaskId` 层级也错了（改状态要改的是 `biz_fill_data`，不是 `biz_fill_task`）。
- **解决**：`String.valueOf(fillDataId)`，并在监听器里用 `businessKey.matches("\\d+")` 兜底（`/flow/demo` 起的实例 key 是 `demo-xxx`，非数字，要跳过）。
- **教训**：**businessKey = 你要 CAS 的那条记录的主键。** 它和 `ACT_HI_PROCINST` 一起长期保存，流程结束后靠它反查业务。

### E4 审批后 `submit_time` 被改成了审批时间

- **现象**：审批通过再查库，`biz_status=3` 但 `submit_time` 变成了审批那一刻，不是提交时间。
- **原因**：`transitAfterApprove` 复用了 `casStatus`，而 `casStatus` 的 SQL 是 `set biz_status = #{to}, submit_time = now()` —— 无条件刷新提交时间。它原来只用于提交（0→1），换了场景语义就不对了。
- **解决**：`submit_time = if(#{to} = 1, now(), submit_time)`，只有进「待审批」才写提交时间。
- **教训**：**复用一条 SQL 前看它 `set` 了哪些列、那些列在新场景里还该不该改。** 懒复用会把一个字段的语义悄悄改掉。

### E5 `TRUNCATE` Flowable 表后启动报 `Duplicate column name 'SCOPE_ID_'`

- **现象**：清库时对 54 张表统一 `TRUNCATE`，重启后 Flowable 尝试 `alter table ACT_RU_IDENTITYLINK add column SCOPE_ID_` 报列已存在，启动失败。
- **原因**：Flowable 的「当前 schema 版本」存在 `ACT_GE_PROPERTY` 里，`TRUNCATE` 把版本号也清掉了 → 引擎以为库是老结构，执行升级 DDL → 撞上已存在的列。
- **解决**：清 Flowable 表用 **`DROP TABLE`**（先 `SET FOREIGN_KEY_CHECKS=0`），让引擎下一次启动重新建表；不要 `TRUNCATE`。业务表随意。
- **教训**：**引擎的表不是纯数据，还有元数据（版本、部署记录）。** 清引擎库要 DROP 重建，不能当普通表截断。

### E6 编译满屏「找不到符号 `getXxx` / `log`」—— 其实是泛型写错

- **现象**：`mvn compile` 报几十个错，全是 Lombok 没生成 getter / `@Slf4j` 的 `log`，看起来像注解处理器又失效了。
- **原因**：真正错误只在 `FlowableConfig`：`ProcessEngineConfigurationConfigurer<SpringProcessEngineConfiguration>` —— 这个接口**本身不是泛型接口**（它 extends `EngineConfigurationConfigurer<SpringProcessEngineConfiguration>`）。javac 报"类型不带参数"后**注解处理阶段中止**，Lombok 没跑，其余类集体报错。
- **解决**：去掉泛型参数 `ProcessEngineConfigurationConfigurer flowableConfigurer()`；**修完真正的错误，Lombok 的报错自动消失**。
- **教训**：**看到一片 Lombok 报错先找"第一个不是 Lombok 的错"**（`-X` 日志里最早的错误 / 移到最前的那个文件）。javac 一个编译错误可能让注解处理器整体中止，把根因埋在几十条级联错误下面。

---

## 追加模板

```markdown
### X. 一句话标题

- **现象**：
- **原因**：
- **解决**：
- **教训**：
```
