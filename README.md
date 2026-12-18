# AI 协同事项管理系统（AICM）

[公网登录](https://aicm-campus.onrender.com/account) · [本地启动](#本地启动) · [课程交付源码](https://github.com/Akihi06/aicm-system/tree/v1.0.0) · [设计与版本说明](docs/baseline/README.md)

AICM 用于管理个人待办和小组分工。用户可以粘贴通知或上传截图，核对 AI 提取的事项、截止时间和执行人，确认后再保存。共享空间支持分配任务、拆分步骤、记录个人进度和查看变更历史。系统还提供日历、提醒、举报与申诉复核。

## 访问与版本

| 用途 | 入口 | 数据与服务 |
| --- | --- | --- |
| 公网体验 | [登录或注册](https://aicm-campus.onrender.com/account) | Render、TiDB Cloud、DeepSeek，按站点配置启用邮件 |
| 本地开发 | [Vite](http://localhost:5173) 或 [Docker Compose](http://localhost:8080) | 独立 MySQL 数据库，可接入 Ollama 和测试邮箱服务 |

两套环境的账号和事项互相独立。公网智能录入会将提交的内容发给云端模型，请使用脱敏的文字和截图。只体验普通事项时，无需使用 AI。

- `main` 是默认开发分支。课程交付标签 `v1.0.0` 指向提交 [`efca4ae`](https://github.com/Akihi06/aicm-system/commit/efca4aeaa012e3bff54e5402b9493585f67fd0a4)，包含 Flyway V1 至 V20。
- `feat/aicm-cloud` 是 [Render 配置](render.yaml)指定的发布分支。更新 `main` 不会自动发布到公网。部署参数见[云端部署说明](deploy/cloud.md)。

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

```bash
./scripts/verify-structure.sh
(cd backend && mvn verify)
(cd frontend && pnpm install --frozen-lockfile && pnpm typecheck && pnpm test:unit && pnpm build)
```

实现业务功能前，应先更新 `docs/openapi/openapi.yaml`，并检查 `docs/architecture/design-alignment.md` 中的设计约束。

