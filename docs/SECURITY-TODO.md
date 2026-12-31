# 后续安全与加固待办（2026-12-31 测试后记录）

> 来源：2026-12-31 对 report-system 做的单测 + 87 项接口端到端测试。
> 已修复项见提交 `27a8edd`（停用账号旧 token 失效、待办/审批归属校验、`/report/list` 收紧为仅管理员）。
> 下面列出**尚未实施、建议后续加固**的条目，按优先级排序；不阻塞 W6/W7 主线计划。

## P1（上线前必须处理）

### 1. `/internal/**` 内部接口无鉴权
- **现状**：`WebMvcConfig` 把 `/internal/**` 排除在登录拦截之外，供 file-service Feign 调用；直接访问 core 的 9102 端口即可回查 payload、伪造上报结果回调。
- **风险**：若 core 端口暴露到不可信网络，可被伪造回调篡改 `biz_report_record` / `biz_fill_data` 状态。
- **建议方案**：
  - 部署层面：core/file 只在内网，外部流量只走 gateway(9100)，gateway 不配置 `/internal/**` 路由（当前已如此，但需保证 9102 不对外暴露）；
  - 代码层面（可选）：增加内部共享密钥头（如 `X-Internal-Token`），core 校验、file-service Feign 的 `RequestInterceptor` 自动带上；密钥放 Nacos 配置。

### 2. 生产配置与默认凭据
- **现状**：`JwtProperties` 代码里有默认 secret，Nacos 配置里的 secret 是明文；`seed-data.sql` 内置 admin/admin123、approver/123456、filler/123456 三个演示账号。
- **建议**：
  - 生产环境替换为高熵随机 JWT secret（Nacos 按环境隔离命名空间/加密配置）；
  - 上线前禁用/删除演示账号并重置管理员密码；
  - MySQL、Nacos、MinIO、RocketMQ 的默认密码全部替换，`.env`/Nacos 配置不入库。

### 3. 登录暴力破解防护
- **现状**：`/auth/login` 无失败次数限制、无验证码、无锁定。
- **建议**：接入已有 Redis，按 `账号+IP` 计数失败次数（如 5 次锁定 15 分钟），或引入网关限流；同时记录登录成功/失败审计日志。

## P2（建议尽快做）

### 4. 改密码后旧 token 仍有效
- **现状**：停用账号已通过每次请求查库校验 `status=1` 立即失效；但重置密码后旧 JWT 在有效期内（12 小时）仍可继续使用。
- **建议**：
  - `sys_user` 增加 `token_version INT`（或 `password_update_time`），签发时写入 claim，拦截器校验版本一致；改密码/重置密码时 `token_version+1`；
  - 或 Redis 黑名单记录被吊销的 `jti`（需 JWT 加 `jti`）。

### 5. 前端 token 存储方式
- **现状**：JWT 存 `localStorage`，存在 XSS 窃取风险（当前 Vue 默认转义、无 `v-html`，风险较低）。
- **建议**：生产改为 `HttpOnly + Secure + SameSite` Cookie，或短期 access token + 可吊销 refresh token；同时配置 CSP。

### 6. 网关层统一鉴权
- **现状**：只有 core 做 JWT/角色校验；若后续外部流量经过 gateway(9100)，gateway 本身目前不验 token。
- **建议**：在 gateway 增加 GlobalFilter 统一校验 JWT 并透传用户信息，core 保留二次校验；未带 token 直接 401，减轻后端压力。

## P3（可选优化）

### 7. 审计日志
- 用户管理操作（新增/停用/重置密码）、登录成功失败、任务发布、计划生成、上报重试等记录操作人与时间，便于追责与排障。

### 8. 生产传输与跨域
- 生产强制 HTTPS；限制 CORS 来源（当前开发用 Vite 代理，无跨域）；网关/服务端口不直接对外暴露。

### 9. 单角色模型
- 目前一个账号一个角色（ADMIN/APPROVER/FILLER），够演示用。若出现“既能填报又能审批”的岗位，再扩展 `sys_role`/`sys_user_role` 多对多。

## 已知设计取舍（非漏洞，不计划改）

- **不开放注册**：账号由管理员创建，符合需求。
- **单填报主体（单租户）**：`sys_user.org_id` 与 `biz_fill_data.org_id` 预留字段，但未做多租户数据隔离；多租户需单独设计，不在当前范围。
- **前端菜单/路由按角色隐藏**：仅提升体验，真正权限以后端 `@RequireRole` 拦截为准。
- **JWT 无刷新令牌**：过期需重新登录（12 小时），教学项目可接受。
- **Flowable 审批人固定为 `approver`**：BPMN 中 `flowable:assignee="approver"`；后续若要多审批人需改为候选组/动态 assignee。
