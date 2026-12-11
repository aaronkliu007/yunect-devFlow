# GitLab 提交与业务对象关联

开发人员在提交说明中填写 DevFlow 的类型编号，例如 `fix: BUG-00123 修复登录问题`、`TASK-00123`、`REQ-00001`、`CASE-00001` 或 `DESIGN-00001`。数字前导零可省略；类型编号可以紧邻中文，也可以在前面加 `#`。一条提交可包含多个编号。

对于工作项，也可填写 `#` 加完整 UUID。当前推送处理 **不会提取裸 `#123`**：不同类型可能有同一个数字。个人搜索中按数字查找与提交自动关联是不同功能。请使用包含类型前缀的完整编号，不要依赖纯数字关联。

## 接入前提

1. 启用项目 API、代码引用模块与 GitLab Webhook：`devflow.project.api.enabled=true`、`devflow.modules.code-reference.enabled=true`、`devflow.gitlab.webhook.enabled=true`。相应需求、测试或设计模块也须启用，才能解析对应类型。
2. 在项目中登记仓库、建立 GitLab 绑定，将页面给出的 Webhook 路径与 DevFlow 对外地址组合，并在 GitLab 配置凭证及 Push events。绑定凭证仅在创建时显示，按系统现有流程保存。
3. 启用 `devflow.gitlab.auto-link.enabled=true`，配置 `devflow.gitlab.auto-link.issuer` 与 `devflow.gitlab.auto-link.subject`。该身份须有项目查看权限和相应操作权限：工作项需更新工作项，需求及设计需编辑需求，测试用例需维护测试用例。项目管理员可在 GitLab 接入页面检查当前配置、权限和模块来源状态；检查通过不代表关联已经处理完成。

自动关联默认在启动后延迟一分钟，并以一分钟间隔处理；可分别通过 `devflow.gitlab.auto-link.initial-delay` 和 `devflow.gitlab.auto-link.interval` 配置 ISO-8601 时长。接收推送与后台关联是两个阶段，推送接收成功后可能仍需等待。

## 未出现关联时

先确认提交说明的类型与编号，再在项目的 GitLab 推送记录中确认推送和提交已被接收，查看候选引用及其状态。检查后台自动关联开关、服务身份项目授权与相应业务模块。历史事件可在支持该功能的配置下使用“重新提取引用”；提取后仍需由已启用的后台任务处理。原始推送若没有包含该提交，重新提取不能凭空恢复缺失内容。

本说明依据当前源码整理；模拟推送的本地分库回归曾覆盖需求、任务、缺陷和测试用例，尚未完成真实 GitLab 环境联调。试点部署及权限配置应在目标环境单独验证。
