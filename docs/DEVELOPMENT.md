# AICM 开发指南

[返回项目首页](../README.md) · [本地启动](#本地启动) · [质量检查](#质量检查) · [团队分工](#团队分工) · [云端部署](../deploy/cloud.md)

## 选择运行环境

| 方式 | 访问入口 | 运行条件 |
| --- | --- | --- |
| 分别运行前后端 | [Vite](http://localhost:5173) | 本机 MySQL、Java 和 Node.js，可选 Ollama |
| 容器运行 | [Nginx](http://127.0.0.1:8080/account) | Docker Compose，MySQL 与 Ollama 使用独立数据卷 |
| 公网体验 | [登录或注册](https://aicm-campus.onrender.com/account) | 体验站已关闭 AI，识别功能可在[自建站点启用](../deploy/cloud.md#启用-deepseek) |

本地和公网使用各自的账号和数据库。请用独立的开发库，避免把真实通知或含个人信息的截图用于测试。邮件服务为可选配置，未配置时可使用恢复码。

## 本地启动

### 一键启动

1. 下载 [v1.0.1 源码包](https://github.com/Akihi06/aicm-system/releases/tag/v1.0.1) 并解压，或克隆仓库。启动 Docker Desktop，使用 Linux 容器和支持 `--wait` 的新版 Docker Compose。预留本机端口 8080。
2. Windows 双击根目录 `start-local.cmd`。macOS / Linux 在根目录运行 `bash start-local.sh`，首次需要 OpenSSL。脚本会在缺少 `.env` 时生成两个独立的 MySQL 随机密码，保留已有配置。请勿把示例密码用于运行环境。
3. 首次构建需联网下载镜像和依赖。页面及后端接口就绪后打开 [本地登录页](http://127.0.0.1:8080/account)，自行注册并保存恢复码。Windows 会自动打开浏览器。本地服务只监听回环地址。

| 常用操作 | 仓库根目录命令 |
| --- | --- |
| 查看运行状态 | `docker compose ps` |
| 查看启动失败原因 | `docker compose logs --tail 60 backend nginx mysql` |
| 停止服务并保留数据 | `docker compose stop` |
| 恢复已创建的服务 | `docker compose start` |
| 下载默认本地模型，可选 | `docker compose exec ollama ollama pull qwen3-vl:4b-instruct-q4_K_M` |

Compose 项目名为 `aicm`，同一台机器已有同名项目时会复用它的卷。升级前备份数据库，并保留原 `.env`，重新生成密码不会更改旧卷中的数据库密码。不要运行会删除卷的 `docker compose down -v`。本地账号与公网账号互不通用。默认不发邮件，未下载模型时仍可手动管理事项。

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

如需手动配置，在新克隆的仓库根目录将 `.env.example` 复制为 `.env`，填写独立的 `MYSQL_PASSWORD` 和 `MYSQL_ROOT_PASSWORD`，再执行以下命令。

```bash
docker compose up --build
```

打开 [本地版](http://127.0.0.1:8080/account)。Nginx 统一提供页面和 API 入口。MySQL 和 Ollama 均不向宿主机发布端口，Ollama 可联网下载模型。

## 质量检查

在仓库根目录的 Bash 终端中执行以下命令。

```bash
./scripts/verify-structure.sh
(cd backend && mvn verify)
(cd frontend && pnpm install --frozen-lockfile && pnpm typecheck && pnpm test:unit && pnpm build)
node --test deploy/gmail/relay.test.mjs
```

安装 Chrome 和 `playwright-core` 后，运行 `node scripts/login-transition.cjs` 可对刚构建的前端模拟慢速跳转。测试覆盖登录、密码找回、管理员和移动布局，不访问业务库。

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

- `main` 维护本地与公网两种启动配置。课程交付标签 `v1.0.0` 保留，`v1.0.1` 包含登录修复和部署入口，两者均含 Flyway V1 至 V20。
- 现有体验站跟踪 `feat/aicm-cloud`，独立于 `main`。新站通过 [Render 模板](../render.yaml) 使用 `main`，关闭自动发布。详见[云端部署说明](../deploy/cloud.md)。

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
