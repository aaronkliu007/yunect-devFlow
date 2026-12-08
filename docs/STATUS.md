# DevFlow 当前状态

基线版本：tag `baseline-2026-12-07`（2026-12-07 整理提交）。之后每次验证请写明对应的 commit；验证完成后应同步更新本表，不要只在实施计划里追加记录。

验证级别：
- **U**：单元测试或模拟测试
- **I**：Testcontainers MySQL 集成测试
- **B**：本机浏览器端到端测试
- **D**：实际环境部署验收

| 能力 | 模块 | 开关 | 最高验证级别 | 主要缺口 |
|---|---|---|---|---|
| 模块装配校验、组合根 | module-api / app | 基础模块不可关闭 | U | 组合根偏重，业务编排仍有部分留在 app 里 |
| 租户注册、成员、项目授权、跨中心邀请 | tenant / project | `devflow.authorization.mode=database` | I | 组织归属、集团汇总尚未完成 |
| 本地账号、会话、API Key | security-local | 默认开启 | I | 本地账号与 OIDC 并存未验证 |
| OIDC 统一认证 | security-oidc | 可选 | U | 没有与真实身份服务联调 |
| 工作项（层级、依赖、工作流、评论、编号） | work-item | `devflow.work-item.api.enabled` | I、B | 大规模性能未验收 |
| 需求（版本、验收条件、分解、Excel 导入） | requirement | `devflow.modules.requirement.enabled` | I | 真实 Excel 模板试点 |
| 测试管理（用例、评审、计划、执行、证据） | test / attachment | 按模块开关 | I | — |
| 工时（登记、审批、周期锁定、导出） | time | `devflow.modules.time.enabled` | I | 成本核算未做 |
| 个人工作台与跨项目聚合 | personal | 按能力显示 | I、B | 聚合有数量上限，大数据量性能未验收 |
| AI 协作（建议、运行记录、人工确认） | ai | `devflow.modules.ai-runtime.enabled` | I（模拟模型） | 没有与真实模型联调 |
| 代码引用、GitLab 自动关联、设计、发布、周报、基线、容量 | code / design / release / weekly / baseline / capacity | 可选 | U、I | 试点验收 |
| msgFlow 讨论交接 | app | `devflow.msgflow.open-api.*` | B（双产品浏览器测试） | 实际部署 |
| 租户×模块分库 | app（TenantModuleCoreRouting） | `devflow.data-isolation.mode` | I（测试夹具） | 产品包不能以分库模式启动；`pilot`/`prod` 配置会拒绝启动 |
| Foundation 依赖 | 全部 | `0.1.0-rc.18` | 见 git 记录 | 已与 msgFlow 对齐 |

## 试点前必须完成
1. 按租户分库（D1）：产品包能以分库模式启动，并验证不同租户的数据库账号相互隔离。
2. 身份：按 D2，试点只使用本地账号，OIDC 联调放到试点之后。
3. 实际部署（HTTPS、反向代理、备份与恢复演练）。
4. 与 msgFlow 在真实环境中的联合验收。
