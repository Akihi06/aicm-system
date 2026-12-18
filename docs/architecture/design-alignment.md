# 概要设计与代码框架对照

本文对照系统概要设计 V1.5 说明模块边界。系统采用浏览器与服务器结构、前后端分离和模块化单体。每个环境使用独立数据库，交付源码与设计文档的迁移版本差异见[设计基线](../baseline/README.md)。

## 技术栈对照

| 设计约束 | 框架实现 |
| --- | --- |
| Vue 3 + TypeScript + Vite | `frontend/` |
| Java 17 + Spring Boot 3 + MyBatis | `backend/pom.xml` |
| 本地 MySQL 8、公网 TiDB Cloud | `compose.yaml`、`application-cloud.yml` 与 Flyway 迁移 |
| 本地 Ollama、公网 DeepSeek | `ai` 模块负责生成候选结果，由用户确认后写入 |
| Nginx、Docker Compose、Git | `deploy/nginx/`、`compose.yaml`、Git 仓库 |

## 八个设计模块

| 编号 | 设计模块 | 代码边界 |
| --- | --- | --- |
| AICM-1 | Web 客户端 | `frontend/src/` |
| AICM-2 | 账号与会话 | `backend/.../account/` |
| AICM-3 | 事项管理 | `backend/.../task/` |
| AICM-4 | 空间协作 | `backend/.../space/` |
| AICM-5 | AI 编排 | `backend/.../ai/` |
| AICM-6 | 平台治理 | `backend/.../governance/` |
| AICM-7 | 通知与审计 | `backend/.../notification/`、`backend/.../audit/` |
| AICM-8 | 数据与公共基础 | `backend/.../shared/`、各模块的 `infrastructure` 包 |

## 分层规则

业务模块内部使用 `api`、`application`、`domain`、`infrastructure` 四层：

- `api` 只处理 HTTP 契约、输入校验和响应转换；
- `application` 负责用例编排、鉴权复核和事务边界；
- `domain` 保存权限、状态转换和业务不变量，不依赖 Web 或 MyBatis；
- `infrastructure` 实现数据库、文件、通知和 Ollama 等端口。

模块不得直接修改其他模块的数据表。跨模块协作通过应用服务或明确的领域端口完成。

## 强制架构约束

1. 正式业务数据只有应用服务可以写入。
2. AI 模型不得直接访问数据库，模型输出必须经过结构校验、用户确认和当前权限复核。
3. AI 不可用时，账号、事项、空间和治理能力仍须可用。
4. 重要空间或共享事项变更必须将目标对象、变更记录和逐接收人通知放入同一事务。
5. 普通接口使用服务端会话和 HttpOnly Cookie，不以 JWT 替代既定方案。
6. API 使用 `/api/v1`、ISO 8601 带时区时间、不可预测标识和统一响应包络。
7. 创建与处置类操作使用 `Idempotency-Key`；更新使用版本号或 `If-Match`。
8. 数据库结构只允许通过版本化迁移脚本变更。
9. 系统管理员与普通空间角色隔离，对象级权限必须由服务端复核。
10. MySQL 与 Ollama 不直接暴露给客户端。

## 当前实现范围

当前实现已覆盖账号与会话、私人及共享事项、空间和成员协作、AI 草稿与更新建议、平台治理、通知与审计。AI 输出仍须经过结构校验和用户确认；文字与截图均可用于新建草稿或针对已选事项生成修改建议。所有写接口继续遵循“OpenAPI 契约、数据库迁移、领域规则、应用服务、接口、测试”的顺序维护，并使用服务端会话、CSRF 令牌、幂等键或版本号保护状态变更。

