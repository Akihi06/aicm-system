# AICM · AI 协同事项管理系统

> 🎓 本项目为四川大学《问题求解实战》课程小组项目，完成于 2026 年秋季学期。由团队协作开发，涵盖需求分析、系统设计、软件实现、测试与部署的完整软件工程流程。

今天傍晚要选出 12 张参展照片，周五交海报，周六交作品说明。群里又发来一句「海报延期两天」。在 AICM 里，你可以让 AI 把群通知拆成待办，只改海报的截止时间，再看看小组还差谁的照片。

**[在线体验](https://aicm-campus.onrender.com/account)** · [试一条群通知](#试一条群通知) · [下载 v1.0.1](https://github.com/Akihi06/aicm-system/releases/tag/v1.0.1) · [开发指南](docs/DEVELOPMENT.md)

| 使用方式 | 从这里开始 | 数据与 AI |
| --- | --- | --- |
| **本地版** | 安装 Docker Desktop，解压源码，Windows 双击 `start-local.cmd`，macOS / Linux 运行 `bash start-local.sh`。[启动说明](docs/DEVELOPMENT.md#本地启动) | 本机 MySQL，按需安装 Ollama 模型 |
| **公网体验** | [登录现有站点](https://aicm-campus.onrender.com/account)，体验手动录入、日历与小组协作 | 体验站已关闭 AI 识别 |
| **公网自建** | 按下表选择模板，或[为已有站点启用 DeepSeek](deploy/cloud.md#启用-deepseek) | 自备 TiDB，按需配置邮件 |

### 一键部署公网版

| 基础版 · 关闭 AI | DeepSeek 版 · 启用 AI |
| --- | --- |
| [![部署基础版到 Render](https://render.com/images/deploy-to-render-button.svg)](https://render.com/deploy?repo=https://github.com/Akihi06/aicm-system) | [![部署 DeepSeek 版到 Render](https://render.com/images/deploy-to-render-button.svg)](https://render.com/deploy?repo=https://github.com/Akihi06/aicm-system/tree/deploy-deepseek) |
| 无需 API 密钥 | 自备 DeepSeek API 密钥，默认全站每天 **50 次**，费用由密钥持有人承担 |

两个按钮都会打开 Render 配置页。请先[准备空的 TiDB 数据库](deploy/cloud.md#建站) `aicm`，按提示填写连接信息。新站的账号和数据独立，邮件默认关闭。密钥只填在自己的 Render 服务中。

![林溪的「我的事项」以四川大学校园为背景，今天要完成小组选片，接下来要交海报和作品说明](docs/screenshots/agenda.png)

*「冬日江安」校园摄影展 · 截图取自 AICM 前端，账号、事项和 AI 建议均为虚构示例。时间均为北京时间。*

<details>
<summary>查看手机上的「我的事项」</summary>

<p align="center">
  <img src="docs/screenshots/mobile.png" width="350" alt="手机宽度下的事项清单，林溪的选片进度为 80%，下方是两项私人待办">
</p>

</details>

## 海报延期了，作品说明呢？

林溪收到的第一条通知里有两件事。海报要在 **12 月 18 日 20:00** 前导出为 PDF，作品说明要在 **12 月 19 日 12:00** 前交，每张照片限 50 字。她把通知粘贴到「智能录入」，对照原文逐条核对，再把两条草稿存为私人事项。

<details>
<summary>查看一条群通知拆出的两条草稿</summary>

![左侧是原始通知，右侧的海报草稿保留文件命名要求，作品说明草稿保留字数限制。两条均需确认后才会创建](docs/screenshots/draft.png)

</details>

后来，筹备组只给海报延期。林溪在「更新已有事项」里选中「提交摄影展海报」，粘贴补充通知。右侧列出了原时间、建议时间和通知原文中的依据。

![海报原定 12 月 18 日晚 8 点提交，修改建议为 12 月 20 日晚 8 点，林溪只勾选了截止时间](docs/screenshots/update.png)

点击「保存选中项」后，海报改到 **20 日晚 8 点**。作品说明仍在 **19 日中午** 截止，现在得先写说明了。

<details>
<summary>在截止日历里查看调整后的安排</summary>

![截止日历中 19 日和 20 日各有一项，选中 20 日后，下方只显示提交摄影展海报](docs/screenshots/calendar.png)

</details>

## 只有一人交齐照片，进度怎么到了 65%？

12 张照片由三人分头选。林溪负责 6 张校园风景，陈宇负责 3 张人物，苏禾负责 3 张夜景。小组按张数把工作量权重设为 **2 ∶ 1 ∶ 1**。

<p align="center">
  <img src="docs/screenshots/team.png" width="594" alt="选片事项详情。林溪完成 80%，陈宇完成 100%，苏禾尚未开始。团队加权进度 65%，完成 1 人">
</p>

陈宇已经交齐了人物照，林溪把自己的进度调到 80%，苏禾还没开始。林溪承担了一半工作，已经完成的部分占全组的 40%。加上陈宇负责的 25%，小组进度就是 **65%**。旁边的 **1 / 3 人完成** 则告诉组长，还有两个人没交齐。

## 布展换人负责，原来的分工怎么办？

林溪接下来要赶海报，想请陈宇接手布展。她在「空间设置」里发起管理权转让。陈宇打开「校园摄影展」，可以先看选片、打样和布展的进度，再决定是否接任。

![陈宇在共享空间看到管理权转让邀请，可接受或拒绝。下方保留选片、打样和布展三项任务](docs/screenshots/handover.png)

**陈宇接受前，林溪仍是空间管理员。** 接受后，陈宇在原空间管理成员和事项，林溪成为普通成员，继续完成自己的分工。

## 试一条群通知

1. 登录[已启用 DeepSeek 的自建站点](deploy/cloud.md#启用-deepseek)或[配置好 Ollama 的本地版](docs/DEVELOPMENT.md#本地启动)，打开「智能录入」中的「从通知创建」。可以粘贴文字，也可以上传通知截图。
2. 试试下面这条消息。把「原消息日期」设为今天，点击「生成待确认草稿」。

   > 明天下午 6 点前选出 12 张参展照片，每张标注拍摄地点。后天中午 12 点前交海报，文件请导出为 PDF。

3. 核对两件事的截止时间和要求。只想体验的话，可以删除草稿。确认创建后，再到「我的事项」查看日历或调整进度。

公网识别会把提交的文字或截图、原消息日期发给 DeepSeek。更新已有事项时，还会发送目标事项的标题、要求和截止时间。请使用脱敏内容。需要在本机处理时，可按[本地启动说明](docs/DEVELOPMENT.md#本地启动)配置 Ollama。两套环境的账号与数据相互独立。

## 开发与版本

前端使用 Vue 3 和 TypeScript，后端使用 Java 17、Spring Boot 和 MyBatis。Flyway 管理数据库迁移，本地使用 MySQL，公网使用 TiDB Cloud。

- [开发指南](docs/DEVELOPMENT.md) · [团队分工](docs/DEVELOPMENT.md#团队分工) · [架构设计](docs/architecture/design-alignment.md) · [接口契约](docs/openapi/openapi.yaml)
- [数据库迁移](backend/src/main/resources/db/migration/) · [设计与版本说明](docs/baseline/README.md) · [云端部署](deploy/cloud.md)

首页校园影像来自[四川大学宣传部](https://xcb.scu.edu.cn/xczy/xyfj.htm)。
