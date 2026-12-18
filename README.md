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

每个方向负责本模块的接口设计、数据库迁移、后端实现、前端页面、自动化测试和文档。

| 方向 | 主要模块 | 协作职责 |
| --- | --- | --- |
| 账号、个人事项与平台治理 | 账号与会话（AICM-2）、私人事项与「我的事项」（AICM-3）、举报与申诉复核（AICM-6） | 维护公共基础（AICM-8）、跨模块接口与治理审计，负责版本集成、持续集成和验收协调 |
| 共享空间与协作 | 空间成员与权限（AICM-4）、共享事项、分工和执行状态（AICM-3） | 维护协作通知（AICM-7），处理并发更新与数据一致性 |
| AI 智能录入与更新 | 通知识别、草稿与修改建议（AICM-5） | 维护模型适配、输出校验、用户确认和模型不可用时的手动操作流程 |

Web 客户端（AICM-1）由各方向共同维护。涉及公共组件、跨模块交互或数据规范的变更由相关模块共同评审。

### 协作规则

1. 开发时依次更新 OpenAPI、数据库迁移、领域与应用服务、页面和测试。
2. 每项功能指定一个主责方向。跨模块改动先在 Issue 中确认接口和数据边界。
3. Pull Request 由其他方向的成员交叉评审。
4. 涉及权限、通知对象、AI 写入、治理处置或数据库结构的改动，至少由另一名成员复核，并通过全部 CI 后才能合并。
5. 每个里程碑由全组共同核对需求、演示端到端流程并进行回归验收。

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

