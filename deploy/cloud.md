# AICM 课程站点

本机仍用 Compose 或 Vite、Spring Boot、MySQL 和 Ollama。仓库根目录 Dockerfile 用于独立云端部署，将 Vue 页面打进 Spring Boot，使用 cloud 配置，登录后直接使用智能录入。请勿上传本机数据库、演示邮箱、密码、令牌或本机环境文件。

## 建站

1. 在 TiDB Cloud Starter 创建独立的 MySQL 兼容免费实例，不开通付费扩容。使用空库 `aicm` 和只管理此库的用户。数据库授权需支持 Flyway 表结构迁移。不要连接 SpaceHub 数据库。
2. 在 Render 选择此仓库的 `feat/aicm-cloud` 分支，使用根目录 render.yaml 创建免费服务。核对区域、计划、已用额度和费用后再确认。若改用手动 Web Service，选择 Docker、根目录 Dockerfile、免费实例、健康路径 `/actuator/health`，关闭自动发布。
3. 仅在平台环境变量中填写 `TIDB_HOST`（不含端口）、`TIDB_DATABASE`、`TIDB_USER`、`TIDB_PASSWORD`、`DEEPSEEK_API_KEY`。数据库使用 4000 端口并校验 TLS 主机名。云端 Cookie 要求 HTTPS。
4. 邮件可单独启用。在 Brevo 验证发件邮箱，将该地址填入 Render 的 `SMTP_FROM`，将 Brevo API 密钥填入 `BREVO_API_KEY`，重新部署。服务端使用 HTTPS 投递。未配置时仍能用恢复码。不要设置演示模式或启用共享测试收件箱。
5. 新库只创建普通账号。先注册并核验受控账号归属，再用临时环境变量 `AICM_ADMIN_USERNAME` 指定该账号，重新部署并核验角色后移除变量。不要预设尚未注册的公开用户名。

## 额度和数据

全站所有登录用户共享 DeepSeek 配额。环境变量 `AICM_AI_DAILY_LIMIT` 默认值为 20，设为 0 可暂停识别。按北京时间自然日累计请求，服务重启不清零。失败或取消的外发请求也占用次数。次数无法保证金额上限。云端只将主动提交的通知、截图和日期发给 DeepSeek，智能更新还发送目标的标题、要求及截止时间。请使用脱敏资料。账号绑定和找回邮件会向 Brevo 提供目的邮箱和验证码。

## 复测

确认 Flyway V1 至 V11 成功，检查健康接口、首页、刷新 /tasks、注册与登录、私人和共享事项、普通账号权限。使用非敏感的文字与截图核对待确认草稿。检查限额提示、退出登录、重启后数据和额度是否保留。发信配置完成后使用自有邮箱复测绑定和找回。免费服务休眠或重启会清除内存会话与未使用的邮箱验证码。
