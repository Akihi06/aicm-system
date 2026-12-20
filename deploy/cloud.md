# 在 Render 自建 AICM 公网站点

[![一键部署独立公网版到 Render](https://render.com/images/deploy-to-render-button.svg)](https://render.com/deploy?repo=https://github.com/Akihi06/aicm-system)

只想体验时可直接[登录现有站点](https://aicm-campus.onrender.com/account)。上方按钮会使用 [main 分支的模板](../render.yaml) 新建独立服务 `aicm-web`。原体验站 `aicm-campus` 使用 `feat/aicm-cloud`。请勿复用它的服务、数据库或凭据。

## 建站

1. 在 TiDB Cloud 新建空库 `aicm`，为该库创建可执行 Flyway 迁移的专用用户。模板使用 4000 端口并验证 TLS 主机名。
2. 点击按钮，使用有权访问此仓库的 GitHub 账号连接 Render。私有仓库需授权 [Render GitHub App](https://github.com/apps/render)。若使用自己的仓库，请在 Render 选择 **New → Blueprint**，选择自己的仓库和 `main` 分支。
3. 按提示填写 `TIDB_HOST`（不含协议和端口）、`TIDB_USER` 和 `TIDB_PASSWORD`。数据库名由模板的 `TIDB_DATABASE` 指定。检查预览只会新建自己的服务，确认区域、费用和资源后再应用。不要将凭据填进 Git 文件、Issue、截图或发布包。
4. 等待状态变为 Live，在新网址检查 `/actuator/health` 返回 `UP`，再进入 `/account` 注册账号。可运行 `./scripts/check-public.ps1 -BaseUrl https://你的域名` 检查网页与会话接口。新站默认可用基础功能，无需 AI 或邮件密钥。
5. 如需超级管理员，先注册并核验专用账号归属。临时设置 `AICM_SUPER_ADMIN_USERNAME`，重新部署并核验「管理员管理」后移除该变量。只支持一名超级管理员。

模板将 Vue 页面打入 Spring Boot 镜像，使用 `cloud` 配置。自动发布已关闭，后续代码更新需从自己的服务手动部署。使用前阅读 [Render 按钮说明](https://render.com/docs/deploy-to-render) 和 [免费服务限制](https://render.com/docs/free)。免费实例休眠期间，应用内的定时扫描不会运行，不能保证按时发送提醒。

### 可选邮件

以下配置只保存在自己的服务环境中。SMTP 使用 `SPRING_MAIL_HOST`、`SMTP_PORT`、`SMTP_USERNAME`、`SMTP_PASSWORD` 和 `SMTP_FROM`。按照服务商要求设置 `SMTP_AUTH`、`SMTP_SSL`、`SMTP_STARTTLS`。确认主机支持相应出站端口。模板关闭启动时的强制发信检查，需另行实测收件。

也可选择 [Gmail 中继](gmail/README.md) 或 Brevo（`SMTP_FROM`、`BREVO_API_KEY`）。请只选一个通道。SMTP 和 Brevo 的详情邮件优先链接到 `AICM_PUBLIC_URL`，默认使用 Render 提供的 `RENDER_EXTERNAL_URL`。自定义地址应为 HTTPS 站点根地址。未配置邮件时可用恢复码找回密码。

### 云端识别

新站默认关闭识别。需要时，在自己的 Render Environment 中设置 `DEEPSEEK_API_KEY` 和全站每日次数 `AICM_AI_DAILY_LIMIT`（例如 `20`），保存并重新部署。使用合成通知验证，不要上传含个人信息的资料。

## 管理员权限

超级管理员与普通管理员均可处置举报并复核他人审核的案件。只有超级管理员可邀请、禁用、启用或删除普通管理员。删除保留历史关联，账号不能重新启用。两级管理员均不能进入成员工作台。

云端分支的 V12 将 TiDB 的加列、建索引和添加约束拆开执行。不要在同一个已迁移的数据库混用本机版与云端版的迁移文件。升级前备份，核验 Flyway 版本，不向已有业务表重复导入演示数据。

## 额度和数据

全站共享识别次数。设为 `-1` 时只统计用量，设为正整数时按北京时间自然日限次，设为 `0` 暂停。重启不会清零，失败或取消的外发请求也计次。次数上限不能保证金额上限。识别时向 DeepSeek 发送通知、截图和日期，智能更新还会发送目标事项的标题、要求和截止时间。邮件服务商会接收目标邮箱及对应邮件正文。

## 复测

按发布提交核对 Flyway 迁移记录，课程交付版 `v1.0.0` 应包含 V1 至 V20。检查健康接口、首页、刷新 /tasks、注册与登录、私人和共享事项、普通账号权限。使用非敏感的文字与截图核对待确认草稿。检查限额提示、退出登录、重启后数据和额度是否保留。发信配置完成后使用自有邮箱复测绑定和找回。免费服务休眠或重启会清除内存会话与未使用的邮箱验证码。
