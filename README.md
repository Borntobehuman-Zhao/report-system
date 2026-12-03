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

**已有**：三个可启动的模块、Nacos 注册与配置中心、网关路由、Docker Compose（MySQL + Nacos）、Log4j2 统一日志。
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

编辑 `.env`，填入 MySQL 密码和 Nacos 鉴权参数（`NACOS_AUTH_TOKEN` 需 Base64 且解码后 ≥ 32 字节）。`.env` 已被忽略，不会提交。

### 2. 启动基础设施

```bash
docker compose up -d
docker ps            # 期望看到 nacos-mysql(healthy) 和 nacos
```

| 服务 | 地址 |
|---|---|
| Nacos 控制台 | http://localhost:8080 （nacos / nacos） |
| MySQL | 127.0.0.1:3307 （Navicat 连接用） |

### 3. 启动应用

> 三个服务的 `application.yml` 都配了 `spring-boot-docker-compose`，启动时会自动检查并拉起 compose（`start-only`，不会停机）。所以第 2 步可以跳过。

```bash
# 方式一：IDEA 里分别运行三个 Application 类
# 方式二：命令行
mvn -pl report-core-service spring-boot:run
mvn -pl report-file-service spring-boot:run
mvn -pl report-gateway      spring-boot:run
```

日志默认写到 `D:/AIProject/report-system/logs/`，可用 `-Dlog.home=...` 覆盖，文件名用 `-Dlogging.file.name=report-core` 区分。

### 4. 验证

- Nacos 控制台 → 服务管理 → 服务列表，应看到 `report-core-service`、`report-file-service`、`report-gateway`
- 启动日志无 `ERROR`

> 业务接口尚未开发，目前没有可 `curl` 的端点。

---

## 配置说明

配置全部放在 Nacos（`public` 命名空间 / `DEFAULT_GROUP`），本地 `application.yml` 只保留连接 Nacos 所需的最小信息，通过 `spring.config.import` 拉取。

| dataId | 内容 | 状态 |
|---|---|---|
| `report-gateway.yaml` | 路由规则 | ✅ 已配 |
| `report-core-service.yaml` | 占位（仅 `report.core.*`） | ⚠️ 数据源待补 |
| `report-file-service.yaml` | 占位 | ⚠️ 数据源待补 |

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
│   └── STUDY-PLAN.md
├── config/
│   └── nacos-log4j2.xml        # Nacos 客户端日志配置
├── mysql-init/
│   └── mysql-schema.sql        # Nacos 自身建表脚本（业务表待补）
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
3. **Nacos 3.x 默认开启鉴权**，注册与配置共用一组账号，`application.yml` 里已有 `username/password`。
4. **`spring-boot-docker-compose` 会自动拉起 compose**，三个服务同时启动时可能出现并发拉起，日志里偶见 compose 告警，可忽略；要关闭就把该依赖去掉。
5. **应用端口是 91xx**，9000/9001 留给 MinIO，不要改回去。

---

## 文档

| 文档 | 内容 |
|---|---|
| [`docs/ROADMAP.md`](docs/ROADMAP.md) | 目标架构、数据表设计、P0–P9 实施阶段、风险预案 |
| [`docs/STUDY-PLAN.md`](docs/STUDY-PLAN.md) | 七周复习节奏、每日任务、卡点预案、自测题 |

---

_最后更新：2026-12-03_
