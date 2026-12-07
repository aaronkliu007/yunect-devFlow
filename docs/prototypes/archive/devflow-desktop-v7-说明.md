# DevFlow 桌面交互原型 V7

打开 [devflow-desktop-v7.html](devflow-desktop-v7.html)。本版以 V6 和当前前端已有页面为依据，参考 TAPD 的桌面端信息密度和操作方式，供后续评审和实现使用。

## 页面范围

| 范围 | 原型覆盖 | 对照实现 |
| --- | --- | --- |
| 个人工作 | 工作台、角色视角与组件定制、项目、工时、个人统计 | `PersonalPortfolio`、`WorkbenchCustomizer`、`PersonalTime`、`PersonalMetrics` |
| 项目执行 | 项目概览、需求及需求树、工作项、缺陷 | `ProjectWorkspace`、`RequirementWorkspace`、`WorkItemWorkspace` |
| 测试与交付 | 测试用例、测试计划、迭代、版本、周报 | `TestManagement`、`TestPlans`、`ProjectIterations`、`ProjectReleaseVersions`、`WeeklyReport` |
| 交付管理 | 工作项、需求、测试执行、工时、周报、行动项、快照、基线视图 | `Delivery*Overview`、`DeliverySnapshotCenter` |
| 项目设置 | 工作流、代码仓库、工时规则、项目基线入口 | `ProjectWorkflowSettings`、`ProjectRepositories`、`ProjectTimePeriodLock`、`ProjectBaseline` |

## 交互原则

- 主导航负责切换个人工作、项目和交付管理；项目导航保留项目上下文，不额外重复项目页标题。
- 需求、工作项、缺陷、测试用例及测试计划采用相近的筛选、创建、表格和标题下钻方式；用编号或标题检索。
- 详情保留与当前对象相关的信息及操作；个人统计和项目、交付统计分别按各自范围展示。
- 角色模板和组件定制服务于个人工作台；保持需求、任务、缺陷、测试用例编号可辨识。
- 不将即时聊天作为 DevFlow 主功能；AI 不是核心流程的前置条件。

## 实现边界

这是独立静态原型，浏览器会话内的交互不连接服务端。V7 新增页面重点表达信息结构与常用路径，测试执行、复杂筛选、权限边界、错误与空状态、基线变更、周报提交和各配置项的完整流程仍需继续细化；不能以原型行为推断实际系统已经实现或通过验证。当前源代码中的能力会受模块、权限和后端条件限制。
