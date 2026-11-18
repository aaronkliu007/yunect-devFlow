# 云基智研 Yunect DevFlow

> 当前仓库处于 G1 第一迭代。已具备可构建、可测试的后端基础骨架，但尚未达到生产发布条件。

## 当前已实现

- Java 21 多模块 Maven 工程，以及基础模块不可关闭、可选业务模块可插拔的装配校验。
- 可信租户上下文、默认拒绝的租户边界守卫，以及 Foundation `PrincipalContext` 契约适配。
- 项目授权与工作项命令的公开模块契约；模块间只通过 `*-api` 交互。
- MySQL 8.4 租户注册表、模块自有 Flyway 迁移和 Testcontainers 集成测试。
- Spring Boot 组合根、Actuator 健康能力，以及只读装配状态接口 `GET /api/v1/system/assembly`。
- Foundation Kernel 与 Web 公共契约的固定版本依赖；DevFlow 业务语义和业务数据仍归 DevFlow 所有。
- Vue 3 + TypeScript 响应式产品壳；桌面、窄桌面与移动端导航均由后端装配清单驱动。
- `ai-copilot` 为可选能力入口：只有后端实际装配该模块时，前端才显示 AI 协作入口。

## 当前限制

- Foundation `0.1.0-rc.7` 已通过本地源码构建并安装到本机 Maven 仓库，但共享 Nexus 尚无对应制品，因此当前构建属于本地候选验证，不是可供团队复现的正式发布。
- Foundation OIDC 源码版本与 BOM 管理版本不一致，真实统一身份/OIDC 尚未接入和联调。
- 项目与工作项当前仍使用内存实现；只有租户注册表完成了 MySQL 持久化验证。
- AI 运行中心和业务技能目前只有研究与模块规划，尚未实现模型调用或任何自动写入。
- 前端真实业务交互、外部服务联调、部署与生产运行验收尚未完成。

## Foundation 依赖规则

DevFlow 只消费 Foundation 发布的、业务无关的公共能力。若现有 Foundation 不能满足通用能力需求：

1. 在本地 Foundation 源码中实现业务无关能力并完成测试；
2. 发布一个新的、不可变的 Foundation 版本制品，不覆盖已有版本；
3. 更新 DevFlow `pom.xml` 中的 Foundation 版本；
4. 基于新制品重新执行 DevFlow 全量测试与构建。

租户、项目、工作项、业务权限、业务状态与业务表不得下沉到 Foundation，也不得通过跨仓源码依赖绕过制品边界。

## 文档入口

1. [多角色模拟评审与优先级](docs/product/01-多角色评审与优先级.md)
2. [技术选型记录](docs/architecture/01-技术选型记录.md)
3. [总体架构与关键设计](docs/architecture/02-总体架构与关键设计.md)
4. [模块组装与数据边界规范](docs/architecture/03-模块组装与数据边界规范.md)
5. [首版范围与实施路线](docs/roadmap/01-首版范围与实施路线.md)
6. [G1 Foundation 实施计划](docs/superpowers/plans/2026-11-18-g1-foundation.md)
7. [TAPD AI 研究与 DevFlow AI 原生协作规划](docs/product/02-TAPD-AI研究与DevFlow能力规划.md)

## 已确认边界

- 三个研发中心各有租户；项目归属一个中心，其他中心人员由项目管理员邀请；集团汇总与详情分权。
- 产品按独立模块组装；默认单体装配、必要时可独立部署。模块只能通过公开接口或事件交互，不能交叉访问其他模块的数据库和表。
- 新平台独立设计，不直接复制 Redmine、现有受限插件或 TAPD 的代码与视觉资产。
- `117.62.238.173` 新服务器不用于本项目开发、测试、验证或试点。
- 文档中的角色评审为模拟视角；真实负责人仍需确认优先级、技术栈、隔离方式、试点和排期。
