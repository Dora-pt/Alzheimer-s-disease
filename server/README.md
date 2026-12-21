# 后端服务（ad-scale-backend）

老年痴呆症量表输入系统的中心服务端：Spring Boot 3.3.5 / Java 17 / PostgreSQL 16 / Flyway / MyBatis-Plus。

接口与错误契约见 `docs/02-设计/后端设计/04_接口清单v0.6.md`（接口清单 v0.6）；字段与约束见 `docs/02-设计/后端设计/03_数据字典.md`（v1.6）。

## 目录结构

```
server/
├── pom.xml
└── src/
    ├── main/java/com/adscale/
    │   ├── common/      统一响应、全局异常出口、traceId 过滤、CryptoService（证件号 AES-GCM）
    │   ├── config/      SecurityConfig（JWT 无状态 + CORS + 401/403 信封）、MybatisPlusConfig
    │   ├── controller/  Auth、Health、Subject、Visit、Scale、Assessment、InviteCode、Fill、Informant
    │   ├── dto/         请求/响应 DTO
    │   ├── entity/      表实体
    │   ├── mapper/      MyBatis-Plus Mapper
    │   ├── service/     业务服务（机构隔离、乐观锁、邀请码、审计）
    │   └── security/    JwtUtil、JwtAuthFilter、CurrentUser、SecurityUtils、UserDetailsServiceImpl 等
    ├── main/resources/
    │   ├── application.yml
    │   └── db/migration/  V1__init.sql、V2__add_operation_event.sql、V3__seed_demo_data.sql
    └── test/java/com/adscale/           # JwtUtil、AuthController、CryptoService 单测
```

## 环境变量

| 变量 | 必填 | 说明 |
|---|---|---|
| `JWT_SECRET` | **是** | JWT 签名密钥，≥32 字节；未配置或过短时启动失败 |
| `DB_URL` | 否 | 默认 `jdbc:postgresql://localhost:5432/adscale?stringtype=unspecified`（保留该参数，uuid/jsonb 列依赖它接收字符串参数） |
| `DB_USERNAME` / `DB_PASSWORD` | 否 | 默认 `postgres` / `postgres`（仅本机开发） |
| `SERVER_PORT` | 否 | 默认 8080 |
| `APP_VERSION` | 否 | 默认 `0.0.1`，经 `/api/v1/health` 返回供客户端比对 |
| `APP_CORS_ORIGINS` | 否 | 默认 `http://localhost:*`，仅前端开发服务器需要 |
| `APP_CRYPTO_KEY` | 否 | 受试者证件号 AES-GCM 密钥；未配置时由 `JWT_SECRET` 派生（仅本机开发兜底），生产必须显式配置 |
| `SPRINGDOC_ENABLED` | 否 | 默认 `true`；生产设 `false` 关闭 Swagger |

## 本地启动（PowerShell）

```powershell
# 1. 建库（PostgreSQL 16）
createdb -U postgres adscale

# 2. 注入密钥（示例为主机随机串，不要提交到仓库）
$env:JWT_SECRET = "dev-only-secret-at-least-32-bytes-long"

# 3. 启动；Flyway 自动执行 V1、V2 迁移与 V3 演示种子
mvn spring-boot:run
```

- 健康检查：`GET http://localhost:8080/api/v1/health`
- Swagger：`http://localhost:8080/swagger-ui.html`

## 数据库迁移

- **唯一来源**：`src/main/resources/db/migration/`，由 Flyway 管理：V1 建表与种子、V2 操作事件表、V3 演示种子数据（仅本机开发）。
- `database/schema.sql` 是同源只读快照，仅供阅读/DBA 审阅，**勿手工修改**；结构变更请新增 `V4__*.sql`。

## 占位账号（仅本机开发）

骨架阶段使用内存账号，**禁止部署、禁止对外演示**；下一迭代接入 `sys_user` / `user_role` / `sys_role` 后删除。

| 用户名 | 密码 | 角色 |
|---|---|---|
| admin | admin123 | ADMIN |
| assessor | assessor123 | ASSESSOR |

## 测试

```powershell
mvn test
```

覆盖：JWT 密钥 fail-fast、token 中 `roles`/`siteId`、过期拒绝；登录成功/失败与参数校验的统一信封；证件号加解密往返。

## 安全要求（与项目约束一致）

- 仓库与日志不得出现真实患者数据；测试数据必须合成或脱敏。
- 正式刺激图卡（BNT 等）不得进入本仓库或任何第三方/云服务。
- 密码只存 BCrypt 哈希；身份证/手机号按字典要求密文存储、脱敏展示。
- 邀请码只经请求体或 `X-Invite-Code` 头传输，禁止入 URL、禁止明文落日志。
