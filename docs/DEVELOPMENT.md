# AICM 开发指南

[返回项目首页](../README.md) · [本地启动](#本地启动) · [质量检查](#质量检查) · [团队分工](#团队分工) · [云端部署](../deploy/cloud.md)

## 选择运行环境

| 方式 | 访问入口 | 运行条件 |
| --- | --- | --- |
| 分别运行前后端 | [Vite](http://localhost:5173) | 本机 MySQL、Java 和 Node.js，可选 Ollama |
| 容器运行 | [Nginx](http://localhost:8080) | Docker Compose，MySQL 与 Ollama 使用独立数据卷 |
| 公网体验 | [登录或注册](https://aicm-campus.onrender.com/account) | 浏览器访问，站点使用 Render、TiDB Cloud 和 DeepSeek |

本地和公网使用各自的账号和数据库。请用独立的开发库，避免把真实通知或含个人信息的截图用于测试。邮件服务为可选配置，未配置时可使用恢复码。

## 本地启动

### 分别运行前后端

准备 JDK 17、Maven 3.9+、Node.js `^22.18.0 || >=24.12.0`、pnpm 11.25.0 和 MySQL 8。创建空库 `aicm`（utf8mb4），给本地应用账号授予该库的建表、迁移和读写权限。请使用独立开发库，避免连接已有演示库或公网库。

在后端终端设置环境变量 `DB_USERNAME` 和 `DB_PASSWORD`。默认连接 `localhost:3306/aicm`，其他地址可通过 `DB_URL` 指定完整 JDBC URL。首次启动时 Flyway 自动建表。需要本地识别时，启动 Ollama，执行 `ollama pull qwen3-vl:4b-instruct-q4_K_M`，并设置 `OLLAMA_BASE_URL=http://localhost:11434`。

在仓库根目录打开两个终端，分别运行以下命令。

```bash
cd backend
mvn spring-boot:run
```

```bash
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

打开 [http://localhost:5173](http://localhost:5173)，注册本地账号。Vite 将 `/api` 请求代理至后端的 8080 端口。

### 使用 Docker Compose

安装 Docker 和 Compose。在新克隆的仓库根目录将 `.env.example` 复制为 `.env`，填写独立的 `MYSQL_PASSWORD` 和 `MYSQL_ROOT_PASSWORD`，再执行以下命令。

```bash
docker compose up --build
```

打开 [http://localhost:8080](http://localhost:8080)。Nginx 统一提供页面和 API 入口。MySQL 和 Ollama 只连接内部网络，空的 Ollama 卷没有模型。需要本地 AI 时，可选用上面的分开启动方式，或预先为容器准备模型卷。默认编排未配置邮件服务。

## 质量检查

在仓库根目录的 Bash 终端中执行以下命令。

```bash
./scripts/verify-structure.sh
(cd backend && mvn verify)
(cd frontend && pnpm install --frozen-lockfile && pnpm typecheck && pnpm test:unit && pnpm build)
```

实现业务功能前，应先更新 `docs/openapi/openapi.yaml`，并检查 `docs/architecture/design-alignment.md` 中的设计约束。

## 技术基线

- 前端：Vue 3、TypeScript、Vite、Pinia、Vue Router、Vitest
- 后端：Java 17、Spring Boot 3、MyBatis、Flyway、Maven
- 数据库：本地使用 MySQL 8，公网使用 TiDB Cloud
- AI：本地使用 Ollama，默认模型 `qwen3-vl:4b-instruct-q4_K_M`，公网使用 DeepSeek
- 部署：本地使用 Nginx 和 Docker Compose，公网使用根目录 Dockerfile 打包前后端

## 仓库结构

```text
.
├── frontend/                 # AICM-1 Web 客户端
├── backend/                  # AICM-2 至 AICM-8 模块化单体
├── Dockerfile                # 云端前后端一体化镜像
├── deploy/nginx/             # 统一 Web 入口和反向代理
├── docs/baseline/            # 文档基线说明
├── docs/architecture/        # 设计到代码的映射和架构决策
├── docs/openapi/             # 可执行接口契约
├── scripts/                  # 本地校验脚本
└── compose.yaml              # 本地容器编排入口
```

## 分支与版本

- `main` 是默认开发分支。课程交付标签 `v1.0.0` 指向提交 `efca4ae`，包含 Flyway V1 至 V20。
- `feat/aicm-cloud` 是 [Render 配置](../render.yaml)指定的发布分支。更新 `main` 不会自动发布到公网。部署参数见[云端部署说明](../deploy/cloud.md)。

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
