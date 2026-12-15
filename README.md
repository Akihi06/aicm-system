# AI协同事项管理系统

本仓库是 AI 协同事项管理系统（AICM）的实现仓库。当前版本实现账号与会话、私人及共享事项、空间协作、AI 待确认工作流、平台治理、通知与审计，并与需求分析 V4.7、系统概要设计 V1.4 持续对齐。系统采用前后端分离、模块化单体和本地 AI 推理架构。

## 技术基线

- 前端：Vue 3、TypeScript、Vite、Pinia、Vue Router、Vitest
- 后端：Java 17、Spring Boot 3、MyBatis、Flyway、Maven
- 数据库：MySQL 8，UTF8MB4
- AI：Ollama，默认模型 `qwen3-vl:4b-instruct-q4_K_M`
- 部署：Nginx、Docker Compose

## 仓库结构

```text
.
├── frontend/                 # AICM-1 Web 客户端
├── backend/                  # AICM-2 至 AICM-8 模块化单体
├── deploy/nginx/             # 统一 Web 入口和反向代理
├── docs/baseline/            # 文档基线说明
├── docs/architecture/        # 设计到代码的映射和架构决策
├── docs/openapi/             # 可执行接口契约
├── scripts/                  # 本地校验脚本
└── compose.yaml              # 演示环境编排入口
```

## 团队分工

团队采用“业务域纵向负责 + 交叉评审”的协作方式。每位成员对自己负责的功能闭环负责，包括 OpenAPI 契约、数据库迁移、后端实现、前端页面、自动化测试和对应文档，不按前端、后端简单切割。

| 成员 | 主责业务与模块 | 工程职责 |
| --- | --- | --- |
| 成员 A | 账号与会话（AICM-2）；私人事项及“我的事项”（AICM-3）；平台治理、举报与申诉复核（AICM-6） | 负责公共基础与工程集成（AICM-8）、治理审计、版本整合、CI 与最终验收；维护总体架构和跨模块契约 |
| 成员 B | 共享空间、成员与权限管理（AICM-4）；共享事项、成员分工和执行状态（AICM-3） | 负责共享协作相关通知（AICM-7）、并发与一致性规则，以及所属功能的全栈实现和测试 |
| 成员 C | AI 智能录入与更新（AICM-5）；Ollama 与本地模型适配 | 负责模型输出校验、用户确认、AI 降级与安全边界，以及所属功能的全栈实现和测试 |

Web 客户端（AICM-1）不设单独负责人，各成员维护自己业务域的页面、状态与 API 调用；公共组件或全局交互由成员 A牵头，涉及三人模块时共同评审。数据与公共基础（AICM-8）由成员 A维护规范，各成员只为自己的功能提交版本化迁移。

### 协作规则

1. 开发顺序统一为：更新 OpenAPI → 编写数据库迁移 → 实现领域与应用服务 → 接入页面 → 补齐测试。
2. 一个功能由一名主责成员完成纵向闭环，跨模块改动先在 issue 中确认接口和数据边界。
3. Pull Request 采用循环评审：成员 A的改动由成员 B评审，成员 B的改动由成员 C评审，成员 C的改动由成员 A评审。
4. 涉及权限、通知对象、AI 写入、治理处置或数据库结构的改动，至少由另一名成员复核，并通过全部 CI 后才能合并。
5. 每个里程碑由三人共同执行需求追踪、端到端演示和回归验收，主责分工不替代共同质量责任。

## 开发环境

- Node.js `^22.18.0 || >=24.12.0`
- pnpm 11
- JDK 17
- Maven 3.6.3+
- Docker 与 Docker Compose

## 本地启动

复制环境变量模板并替换其中的示例口令：

```bash
cp .env.example .env
docker compose up --build
```

启动后访问 `http://localhost:8080`。前端通过同源 `/api` 调用后端，MySQL 与 Ollama 不对宿主机公开端口。

不使用 Docker 时，可分别启动：

```bash
cd backend
mvn spring-boot:run
```

```bash
cd frontend
pnpm install
pnpm dev
```

## 质量检查

```bash
./scripts/verify-structure.sh
cd backend && mvn verify
cd frontend && pnpm typecheck && pnpm test:unit && pnpm build
```

实现业务功能前，应先更新 `docs/openapi/openapi.yaml`，并检查 `docs/architecture/design-alignment.md` 中的设计约束。

