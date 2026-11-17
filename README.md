# AI协同事项管理系统

本仓库是 AI 协同事项管理系统（AICM）的实现仓库。当前版本建立与需求分析 V4.7、系统概要设计 V1.4 对齐的可运行骨架，采用前后端分离、模块化单体和本地 AI 推理架构。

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

