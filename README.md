# report-system

数据填报与上报系统的微服务**重构验证**工程。业务场景取自国资监管类系统的真实链路 —— 指标维护 → 生成填报任务 → 审批 → 上报 → 生成 XML 并打包 Zip → 上传。

技术栈迁到 Spring Boot 3，重点验证三件事：**流程状态与业务状态解耦**、**上报幂等**、**事务边界**。

> 这是个人学习与复习项目，不是生产系统。设计取舍见 [`docs/ROADMAP.md`](docs/ROADMAP.md)，每周节奏见 [`docs/STUDY-PLAN.md`](docs/STUDY-PLAN.md)。

---

## 当前进度

| 周 | 内容 | 状态 |
|---|---|---|
| W1 | 工程骨架、Nacos 注册与配置、Docker Compose 基础设施 | 进行中 |
| W2 | 业务表、状态机、CAS 并发控制 | 未开始 |
| W3 | Flowable 7 审批流与状态解耦 | 未开始 |
| W4 | 上报幂等、本地消息表、补偿任务 | 未开始 |
| W5 | RocketMQ、文件生成、MinIO、网关串联 | 未开始 |
| W6 | Redis 缓存与锁、慢 SQL 优化、容器化部署 | 未开始 |

**已有**：三个可启动的模块、Nacos 注册与配置中心、网关路由、Docker Compose（MySQL + Nacos）、Log4j2 统一日志、core 服务数据源接通（`report_db`）。
**没有**：业务表、业务代码、持久层、Flowable、MQ、Redis、MinIO。

---

## 架构

```
                    ┌──────────────────────────────┐
   client  ────────▶│  report-gateway  :9100       │
                    │  /core/**  → core            │
                    │  /file/**  → file            │
                    └───────────┬──────────────────┘
                                │
                ┌───────────────┴────────────────┐
                ▼                                ▼
   ┌────────────────────────┐      ┌────────────────────────┐
   │ report-core-service    │      │ report-file-service    │
   │ :9102                  │      │ :9101                  │
   │ 指标 / 任务 / 填报     │      │ 生成 XML / Zip         │
   │ biz_status / 幂等      │      │ 上传 MinIO             │
   └────────────────────────┘      └────────────────────────┘
                │
                ▼
   ┌────────────────────────┐
   │ nacos :8848  注册+配置 │
   │ mysql :3307  业务库    │
   │ redis / rocketmq / minio  ← 规划中
   └────────────────────────┘
```

> 灰色部分（redis / rocketmq / minio、Flowable）尚未接入，见路线文档。

---

## 模块

| 模块 | 端口 | 职责 | 状态 |
|---|---|---|---|
| `report-gateway` | 9100 | 统一入口、路由转发 | 路由已配在 Nacos |
| `report-core-service` | 9102 | 指标、填报任务、业务状态、幂等控制 | 仅骨架 |
| `report-file-service` | 9101 | 按指标加工数据、生成 XML/Zip、上传 | 仅骨架 |

**端口约定**：应用统一 91xx，把 9000/9001 让给 MinIO 默认端口，compose 里无需额外改参。

---

## 技术栈

| 类别 | 组件 | 状态 |
|---|---|---|
| 运行时 | JDK 17 | ✅ |
| 框架 | Spring Boot 3.5.16 | ✅ |
| 微服务 | Spring Cloud 2025.0.0 / Spring Cloud Alibaba 2025.0.0.0 | ✅ |
| 注册与配置 | Nacos 3.0.3 | ✅ |
| 网关 | Spring Cloud Gateway | ✅ |
| 日志 | Log4j2（统一配置 + 按应用分文件） | ✅ |
| 数据源 | HikariCP + MySQL 8（`report_db`） | ✅ W1 |
| 持久层 | MyBatis-Plus | ⬜ W2 |
| 流程 | Flowable 7.1.0 | ⬜ W3 |
| 消息 | RocketMQ | ⬜ W5 |
| 缓存 | Redis + Redisson | ⬜ W6 |
| 对象存储 | MinIO | ⬜ W5 |

---

## 快速开始

### 前置

- JDK 17+
- Maven 3.9+
- Docker Desktop（已启动，鲸鱼图标为绿色）

### 1. 准备环境变量

```bash
cp .env.example .env
```

编辑 `.env`，填入 MySQL 密码和 Nacos 鉴权参数（`NACOS_AUTH_TOKEN` 需 Base64 且解码后 ≥ 32 字节）。`.env` 已被忽略，不会提交，**每台机器各自保留一份**。

### 2. 启动基础设施

首次在新机器启动前，先生成只属于本机的 RocketMQ 配置（不入库）：

```bash
cp docker/rocketmq/broker.conf.example docker/rocketmq/broker.conf
# 编辑 docker/rocketmq/broker.conf，把 brokerIP1 改成当前机器的局域网 IP（ipconfig 查）
docker compose up -d
docker ps            # 期望看到 nacos-mysql(healthy)、nacos、redis、rmqnamesrv、rmqbroker、minio
```

Nacos 3.0.3 首次启动时 `users` 表为空，需要先初始化管理员 `nacos/nacos`（打开控制台 8080 按引导设置，或调用 `POST http://127.0.0.1:8848/nacos/v3/auth/user/admin`，`password=nacos`），然后发布三个配置（`report-core-service.yaml` / `report-gateway.yaml` / `report-file-service.yaml`，`public` 命名空间、`DEFAULT_GROUP`）。

| 服务 | 地址 |
|---|---|
| Nacos 控制台 | http://localhost:8080 （nacos / nacos） |
| MySQL | 127.0.0.1:3307 （Navicat 连接用） |
| Redis | 127.0.0.1:6380 |
| RocketMQ NameServer | 127.0.0.1:9876（Broker 10911/10909，`brokerIP1` 见本机 `docker/rocketmq/broker.conf`） |
| MinIO | API 127.0.0.1:9000（bucket `report-files` 自动创建；2025 版已无内置 Console，见坑 9） |

### 3. 启动应用

> 三个服务的 `application.yml` 里 `spring.docker.compose.enabled` 已设为 `false`（原因见「已知的坑」第 4 条），**所以必须先执行第 2 步**，不能跳过。

```bash
# 方式一：IDEA 里分别运行三个 Application 类
# 方式二：命令行
mvn -pl report-core-service spring-boot:run
mvn -pl report-file-service spring-boot:run
mvn -pl report-gateway      spring-boot:run
```

日志默认写到启动目录下的 `logs/`（相对路径，换机器不用改），可用 `-Dlog.home=...` 覆盖，文件名用 `-Dlogging.file.name=report-core` 区分。

### 4. 验证

- Nacos 控制台 → 服务管理 → 服务列表，应看到 `report-core-service`、`report-file-service`、`report-gateway`
- core 启动日志出现 `HikariPool-1 - Start completed.`
- 探针打印 `数据库连接正常：select 1 = 1，当前库 = report_db`
- 启动日志无 `ERROR`

> 业务接口尚未开发，目前没有可 `curl` 的端点。`DatabaseProbe` 是唯一会触发数据库连接的组件，去掉它就不会有 Hikari 日志（懒初始化）。

---

## 配置说明

配置全部放在 Nacos（`public` 命名空间 / `DEFAULT_GROUP`），本地 `application.yml` 只保留连接 Nacos 所需的最小信息，通过 `spring.config.import` 拉取。

| dataId | 内容 | 状态 |
|---|---|---|
| `report-gateway.yaml` | 路由规则 | ✅ 已配 |
| `report-core-service.yaml` | `spring.datasource.*`（指向 `report_db`）+ `report.core.*` | ✅ 已接通 |
| `report-file-service.yaml` | 占位（W5 接入文件生成时再补数据源） | ⬜ 待补 |

网关路由现状（`report-gateway.yaml`）：

| 路径 | 目标 | 过滤器 |
|---|---|---|
| `/core/**` | `lb://report-core-service` | `StripPrefix=1` |
| `/file/**` | `lb://report-file-service` | `StripPrefix=1` |

由于 `StripPrefix=1`，实际请求是 `http://localhost:9100/core/xxx` → `core-service` 的 `/xxx`。

---

## 目录结构

```
report-system/
├── docs/                       # 路线与学习计划
│   ├── ROADMAP.md
│   ├── STUDY-PLAN.md
│   ├── PLAN-W3-W7.md           # W3 起的执行方案（新）
│   └── NAMING.md               # 命名约定
├── http/                       # IDEA HTTP Client 请求集（随仓库走）
│   ├── http-client.env.json    # baseUrl 等环境变量
│   ├── indicator.http
│   ├── fill.http
│   └── task.http
├── mysql-init/
│   ├── mysql-schema.sql        # Nacos 自身建表脚本
│   └── report_db.sql           # 业务库建表脚本（唯一来源，空卷时自动执行）
├── report-gateway/             # :9100
├── report-core-service/        # :9102
├── report-file-service/        # :9101
├── .env.example
├── docker-compose.yml          # 基础设施：mysql + nacos
└── pom.xml                     # 父工程，统一版本管理
```

---

## 已知的坑

1. **`mysql-init` 不会重跑**。数据卷 `nacos-mysql-data` 一旦存在，`docker-entrypoint-initdb.d` 里的脚本就被跳过。新增建表脚本后要手工执行，或先 `docker compose down -v`（会清库）。
2. **Nacos 3.x 端口分离**：控制台 8080、HTTP API 8848、gRPC 9848。只开 8848 控制台打不开，只开 8080 服务连不上。
3. **Nacos 3.x 默认开启鉴权**，注册与配置共用一组账号，`application.yml` 里已有 `username/password`。首次启动 `users` 表为空，须先初始化管理员（见上文第 2 步）；Nacos 3.x 的登录与配置发布接口是 `/v3/auth/user/login` 和 8080 端口的 `/v3/console/cs/config`，不是 2.x 的 `/v1` 接口。
4. **`spring-boot-docker-compose` 会接管数据源，已关闭**。它会扫描 compose 里名为 `mysql` 的服务，用容器的 `MYSQL_DATABASE`（本项目的值是 `nacos`）生成 `JdbcConnectionDetails`，**优先级高于 `spring.datasource.*`**，导致配置写对了却连到 `nacos` 库，且不报错。已把三个服务的 `spring.docker.compose.enabled` 设为 `false`，代价是启动前必须手动 `docker compose up -d`。
5. **Nacos 3.0.3 停机时刷 NPE**：`NotifyCenter.INSTANCE is null`，属于 nacos-client 与 SCA 优雅停机的 shutdown 顺序冲突，只在关闭瞬间出现、不影响运行。已在 `log4j2.xml` 中把 `NotifyCenter` 与 `NacosGracefulShutdownDelegate` 两个 logger 设为 `OFF` 降噪。
6. **配置不生效有三种形态**，排查时依次排除：① 没有对应依赖 → 自动配置不激活，配置无人读；② 有依赖但无调用 → 连接池懒初始化，无日志；③ 有调用但被更高优先级的来源覆盖（如 ConnectionDetails）。三种都不报错。
7. **应用端口是 91xx**，9000/9001 留给 MinIO，不要改回去。
8. **RocketMQ 的 `brokerIP1` 必须是宿主机局域网 IP**（在每台机器自己的 `docker/rocketmq/broker.conf` 里，该文件已被 gitignore，模板是 `broker.conf.example`）。Broker 启动时会把 `brokerIP1:listenPort` 注册到 NameServer，宿主机上的客户端按这个地址连；不配或配成容器名/127.0.0.1，客户端就会连不上（日志显示发送成功但消费不到/连接超时）。本机 IP 变了要同步改这个文件并重启 `rmqbroker`；**不要把某台机器的 IP 提交进仓库**。
9. **官方 `minio/minio` 镜像已从 Docker Hub 下架**（拉取报 401 / not found，与代理无关）。改用 Bitnami 归档镜像 `bitnamilegacy/minio:2025.7.23-debian-12-r0`，`MINIO_DEFAULT_BUCKETS=report-files` 启动时自动建桶；注意这个版本**不再带内置 Web Console**（9001 不监听），验证用 SDK 或 `docker exec minio mc ls local`。

---

## 文档

| 文档 | 内容 |
|---|---|
| [`docs/ROADMAP.md`](docs/ROADMAP.md) | 目标架构、数据表设计、P0–P9 实施阶段、风险预案 |
| [`docs/STUDY-PLAN.md`](docs/STUDY-PLAN.md) | 七周复习节奏、每日任务、卡点预案、自测题 |

> 另有几份本地学习笔记（数据模型 ER、SQL 复习卡、练习题、踩坑记录），未纳入仓库分发。

---

_最后更新：2026-12-03_
