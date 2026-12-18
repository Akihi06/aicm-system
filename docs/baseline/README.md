# 设计基线

课程交付源码 [`v1.0.0`](https://github.com/Akihi06/aicm-system/tree/v1.0.0) 对应提交 `efca4ae`。同批课程材料包括以下文档。

- 《AI协同事项管理系统需求分析说明书》V2.0
- 《AI协同事项管理系统系统概要设计说明书》V1.5
- 《AI协同事项管理系统系统测试用例与记录》V2.1

概要设计记录的是数据库 V19。交付源码还包含 [V20 迁移](../../backend/src/main/resources/db/migration/V20__calendar_deadlines.sql)，为私人事项、共享事项、AI 草稿和修改建议增加 `due_date` 字段，用于区分只指定日期与指定具体时刻的截止要求。复现交付版本时请使用标签内的整套迁移。

原始 DOCX 由课程资料目录统一保存，避免把多个历史修订版混入代码仓库。若基线版本变化，必须同时更新：

1. 本页的版本号；
2. `docs/architecture/design-alignment.md`；
3. `docs/openapi/openapi.yaml`；
4. 受影响的数据库迁移与测试。

