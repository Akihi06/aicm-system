# 在 Render 自建 AICM 公网站点

| 模板 | 新服务 | 识别设置 |
| --- | --- | --- |
| [部署基础版](https://render.com/deploy?repo=https://github.com/Akihi06/aicm-system) | `aicm-web`（`main`） | 默认关闭 |
| [部署 DeepSeek 版](https://render.com/deploy?repo=https://github.com/Akihi06/aicm-system/tree/deploy-deepseek) | `aicm-deepseek`（`deploy-deepseek`） | 自备密钥，默认全站每天 50 次 |

只想体验手动录入和协作时可直接[登录现有站点](https://aicm-campus.onrender.com/account)。体验站 `aicm-campus` 使用 `feat/aicm-cloud`，已关闭 AI。自建时请使用独立的数据库和凭据。已有自己的站点可直接[启用 DeepSeek](#启用-deepseek)，无需重新建站。

## 建站

1. 在 TiDB Cloud 新建空库 `aicm`，为该库创建可执行 Flyway 迁移的专用用户。模板使用 4000 端口并验证 TLS 主机名。
2. 选择上方模板，使用有权访问此仓库的 GitHub 账号连接 Render。私有仓库需授权 [Render GitHub App](https://github.com/apps/render)。若使用自己的仓库，请在 Render 选择 **New → Blueprint**，选择自己的仓库和对应分支。仅有 `main` 时可先部署基础版，再按下文开启 AI。
3. 按提示填写 `TIDB_HOST`（不含协议和端口）、`TIDB_USER` 和 `TIDB_PASSWORD`。数据库名由模板的 `TIDB_DATABASE` 指定。检查预览只会新建自己的服务，确认区域、费用和资源后再应用。不要将凭据填进 Git 文件、Issue、截图或发布包。
4. DeepSeek 版还需在首次部署时填写自己的 `DEEPSEEK_API_KEY`。等待状态变为 Live，在新网址检查 `/actuator/health` 返回 `UP`，再进入 `/account` 注册账号。可运行 `./scripts/check-public.ps1 -BaseUrl https://你的域名` 检查网页与会话接口。
5. 如需超级管理员，先注册并核验专用账号归属。临时设置 `AICM_SUPER_ADMIN_USERNAME`，重新部署并核验「管理员管理」后移除该变量。只支持一名超级管理员。

模板将 Vue 页面打入 Spring Boot 镜像，使用 `cloud` 配置。自动发布已关闭，后续代码更新需从自己的服务手动部署。使用前阅读 [Render 按钮说明](https://render.com/docs/deploy-to-render) 和 [免费服务限制](https://render.com/docs/free)。免费实例休眠期间，应用内的定时扫描不会运行，不能保证按时发送提醒。

### 可选邮件

以下配置只保存在自己的服务环境中。SMTP 使用 `SPRING_MAIL_HOST`、`SMTP_PORT`、`SMTP_USERNAME`、`SMTP_PASSWORD` 和 `SMTP_FROM`。按照服务商要求设置 `SMTP_AUTH`、`SMTP_SSL`、`SMTP_STARTTLS`。确认主机支持相应出站端口。模板关闭启动时的强制发信检查，需另行实测收件。

也可选择 [Gmail 中继](gmail/README.md) 或 Brevo（`SMTP_FROM`、`BREVO_API_KEY`）。请只选一个通道。SMTP 和 Brevo 的详情邮件优先链接到 `AICM_PUBLIC_URL`，默认使用 Render 提供的 `RENDER_EXTERNAL_URL`。自定义地址应为 HTTPS 站点根地址。未配置邮件时可用恢复码找回密码。

### 启用 DeepSeek

新建 DeepSeek 版时，模板已将 `AICM_AI_DAILY_LIMIT` 设为 `50`。使用自己的密钥，调用费用由密钥持有人承担。全站用户按北京时间自然日共享额度，次数上限无法限定消费金额。

已有基础版可在 [Render 控制台](https://dashboard.render.com/) 打开自己的服务，进入 **Environment**，添加或修改以下变量，保存并重新部署。

| 变量 | 填写内容 |
| --- | --- |
| `DEEPSEEK_API_KEY` | 自己的 DeepSeek API 密钥，只填在 Render 中 |
| `AICM_AI_DAILY_LIMIT` | `50` 表示全站每天最多 50 次，`0` 暂停识别 |

服务上线后，用普通账号进入「智能录入 → 从通知创建」，用[示例通知](../README.md#试一条群通知)生成草稿验证。验证会消耗额度，请勿上传个人信息。要暂停识别，将每日限额改为 `0` 并重新部署即可。

## 管理员权限

超级管理员与普通管理员均可处置举报并复核他人审核的案件。只有超级管理员可邀请、禁用、启用或删除普通管理员。删除保留历史关联，账号不能重新启用。两级管理员均不能进入成员工作台。

云端分支的 V12 将 TiDB 的加列、建索引和添加约束拆开执行。不要在同一个已迁移的数据库混用本机版与云端版的迁移文件。升级前备份，核验 Flyway 版本，不向已有业务表重复导入演示数据。

## 额度和数据

全站共享识别次数。设为 `-1` 时只统计用量，设为正整数时按北京时间自然日限次，设为 `0` 暂停。重启不会清零，失败或取消的外发请求也计次。次数上限不能保证金额上限。识别时向 DeepSeek 发送通知、截图和日期，智能更新还会发送目标事项的标题、要求和截止时间。邮件服务商会接收目标邮箱及对应邮件正文。

## 复测

按发布提交核对 Flyway 迁移记录，课程交付版 `v1.0.0` 应包含 V1 至 V20。检查健康接口、首页、刷新 /tasks、注册与登录、私人和共享事项、普通账号权限。使用非敏感的文字与截图核对待确认草稿。检查限额提示、退出登录、重启后数据和额度是否保留。发信配置完成后使用自有邮箱复测绑定和找回。免费服务休眠或重启会清除内存会话与未使用的邮箱验证码。
