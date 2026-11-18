# DevFlow G1 Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在 `v1.0` 分支交付可构建、可测试的 G1 第一迭代，证明模块装配边界、租户默认拒绝、MySQL 独立数据所有权和响应式 Vue 产品壳能够共同工作。

**Architecture:** 使用 Java 21 多模块 Maven 工程。业务模块只依赖其他模块的 `*-api` 制品，组合根负责装配实现；租户上下文由可信入口构造，领域服务对缺失、失效和跨租户上下文默认拒绝。MySQL 按模块数据所有权建立独立 schema 和迁移；前端采用 Vue 3 + TypeScript + Vite，以高信息密度的研发协作布局为参考，但使用独立设计令牌和响应式导航，不复制 TAPD 代码或视觉资产。

**Tech Stack:** Java 21、Maven 3.9、Spring Boot 4.1.2、JUnit 6、AssertJ、Flyway、MySQL 8.4 LTS、Testcontainers；Vue 3.5.22、TypeScript 5.9.2、Vite 7.3.6、pnpm 10.11.0。

**Spec:** `docs/architecture/02-总体架构与关键设计.md`；`docs/architecture/03-模块组装与数据边界规范.md`；`docs/roadmap/01-首版范围与实施路线.md`

## Global Constraints

- 产品按独立模块组装；默认单体装配、必要时可独立部署。
- 基础模块是产品安全与运行所必需；其他业务模块必须纵向独立并可由产品清单受控增减。缺失基础模块或被启用模块的必选依赖时装配失败。
- 模块只能通过公开接口或已发布事件交互，禁止依赖其他模块的 Service、Repository、Entity、Mapper、数据库或表。
- 任何租户标识不得仅信任外部输入；上下文缺失、失效、冲突或跨租户时默认拒绝。
- Foundation 只纳入业务无关基础能力，使用固定版本制品和公开契约；DevFlow 保留租户、项目、工作项及授权业务语义。`0.1.0-rc.7` 本地源码构建已验证，但共享 Nexus 仍返回 404，OIDC 子模块源码为 `rc.9` 而 BOM 仍管理 `rc.7`，因此只接入版本一致的 Kernel 契约，不宣称共享发布或真实 OIDC 已联调。
- Foundation 能力不足时，先在 Foundation 仓库实现业务无关能力并发布全新固定版本，再由 DevFlow 升级版本号并重跑完整构建；禁止跨仓源码依赖和覆盖已有版本。
- 数据库目标为 MySQL 8.4 LTS；迁移脚本属于数据所属模块，不允许组合根或其他模块直接维护其表。
- 前端从第一版支持桌面、约 1366px 窄桌面和移动端布局；主操作、长中文标题、长标识、空态、错误态和键盘焦点必须可用。
- 本批次只连接 Testcontainers 临时 MySQL，不连接服务器、生产数据、真实 Identity 或外部 AI 服务。

## Review Focus

- 缺失模块、依赖主版本不兼容和循环依赖必须在启动装配前失败，并给出可定位原因（Task 1）。
- 请求未携带可信上下文、主体失效或资源租户不一致时必须拒绝（Task 2）。
- 工作项模块不得通过实现类或仓储绕过项目模块公开授权接口（Task 3）。
- 相同本地项目编号位于不同租户时不得串数据或串授权（Task 3）。
- 组合根只能在完整、兼容的模块集合下启动，并公开最小健康/装配信息（Task 5）。
- DevFlow 的主体契约实现 Foundation `PrincipalContext`，但租户准入与项目授权仍由 DevFlow 安全模块裁决；Foundation 不保存或解释 DevFlow 业务权限（Task 2）。
- 未启用的可选业务模块不阻塞启动；启用模块缺少依赖时必须阻塞启动，前端菜单从装配能力清单生成（Tasks 5-6）。
- MySQL 迁移、唯一约束和租户状态读取必须在真实 MySQL 容器中验证（Task 4）。
- 前端在桌面与移动端不得出现主操作不可见、横向溢出或导航不可达（Task 6）。

---

### Task 1: Maven 基础工程与模块装配校验

**Files:**
- Create: `.gitignore`
- Create: `pom.xml`
- Create: `devflow-module-api/pom.xml`
- Create: `devflow-module-api/src/main/java/com/yunect/devflow/module/api/*.java`
- Test: `devflow-module-api/src/test/java/com/yunect/devflow/module/api/ModuleAssemblyValidatorTest.java`

**Interfaces:**
- Consumes: 无。
- Produces: `ModuleDescriptor`、`ModuleRequirement`、`ApiVersion`、`AssemblyPlan`、`ModuleAssemblyValidator#validate(Collection<ModuleDescriptor>)`。

- [x] **Step 1:** 建立仅含测试依赖的 Maven reactor 和 `devflow-module-api`，先写缺模块、主版本不兼容、循环依赖和有效拓扑顺序测试。
- [x] **Step 2:** 运行 `mvn -pl devflow-module-api test`，确认因接口/实现缺失而失败。
- [x] **Step 3:** 实现不可变模块描述和装配校验，错误信息包含模块及失败原因。
- [x] **Step 4:** 重新运行模块测试及根 reactor 测试，确认通过。
- [x] **Step 5:** 提交 `feat: add module assembly foundation`（`9a42232`）。

### Task 2: 可信租户上下文与默认拒绝

**Files:**
- Create: `devflow-security-api/pom.xml`
- Create: `devflow-security-api/src/main/java/com/yunect/devflow/security/api/*.java`
- Test: `devflow-security-api/src/test/java/com/yunect/devflow/security/api/TenantBoundaryGuardTest.java`
- Modify: `pom.xml`

**Interfaces:**
- Consumes: 无。
- Produces: `TenantId`、`SubjectRef`、`TrustedRequestContext`、`TenantBoundaryGuard#requireTenant(TrustedRequestContext, TenantId)`。

- [x] **Step 1:** 先写缺失上下文、主体失效、租户不一致拒绝以及有效上下文放行的测试。
- [x] **Step 2:** 运行 `mvn -pl devflow-security-api test`，确认因功能缺失而失败。
- [x] **Step 3:** 实现值对象和默认拒绝边界守卫，不接受空白租户/主体标识。
- [x] **Step 4:** 运行模块测试及根 reactor 测试，确认通过。
- [x] **Step 5:** 提交 `feat: enforce trusted tenant context`（`6480367`）。

### Task 3: 项目授权契约与工作项跨模块调用

**Files:**
- Create: `devflow-project-api/**`
- Create: `devflow-project-service/**`
- Create: `devflow-work-item-api/**`
- Create: `devflow-work-item-service/**`
- Test: `devflow-project-service/src/test/**`
- Test: `devflow-work-item-service/src/test/**`
- Modify: `pom.xml`

**Interfaces:**
- Consumes: `TenantBoundaryGuard#requireTenant`。
- Produces: `ProjectAccessPort#requireAccess(TrustedRequestContext, ProjectRef, ProjectAction)`；`WorkItemCommandService#create(TrustedRequestContext, CreateWorkItemCommand)`。

- [x] **Step 1:** 先写相同本地项目编号跨租户隔离、无授权拒绝、获授权放行测试。
- [x] **Step 2:** 运行项目服务测试，确认因服务缺失而失败。
- [x] **Step 3:** 实现内存项目目录和项目授权服务，只暴露 `project-api` 契约。
- [x] **Step 4:** 先写工作项创建必须调用项目公开授权端口、跨租户及无权时不落记录的测试，并确认失败。
- [x] **Step 5:** 实现内存工作项服务；其 POM 只能依赖 `project-api`，不得依赖 `project-service`。
- [x] **Step 6:** 运行四个模块测试及根 reactor 测试，确认通过。
- [x] **Step 7:** 提交 `feat: add tenant-safe project and work item contracts`（`07b86e6`）。

### Task 4: MySQL 租户注册表与模块数据所有权

**Files:**
- Create: `devflow-tenant-api/**`
- Create: `devflow-tenant-service/**`
- Create: `devflow-tenant-service/src/main/resources/db/migration/tenant/*.sql`
- Test: `devflow-tenant-service/src/test/**`
- Modify: `pom.xml`

**Interfaces:**
- Consumes: `TenantId`、`TenantBoundaryGuard`。
- Produces: `TenantRegistryPort#findById(TenantId)`、`TenantRegistryAdminPort#register(RegisterTenantCommand)`；租户模块自有 Flyway 迁移。

- [x] **Step 1:** 先写 Testcontainers MySQL 集成测试，覆盖迁移成功、注册/读取、重复租户拒绝和状态更新。
- [x] **Step 2:** 运行 `mvn -pl devflow-tenant-service -am test`，确认因仓储/迁移缺失而失败。
- [x] **Step 3:** 实现 JDBC 仓储与模块专属迁移，使用 `utf8mb4`、UTC 时间和数据库唯一约束。
- [x] **Step 4:** 运行模块测试及根 reactor 测试，确认通过。
- [x] **Step 5:** 提交 `feat: persist tenant registry on foundation baseline`（`c235c67`）。

### Task 5: Spring Boot 组合根与装配状态

**Files:**
- Create: `devflow-app/pom.xml`
- Create: `devflow-app/src/main/java/com/yunect/devflow/app/**`
- Test: `devflow-app/src/test/java/com/yunect/devflow/app/**`
- Modify: `pom.xml`
- Modify: `README.md`

**Interfaces:**
- Consumes: Task 1 模块描述/校验器、Task 2 安全契约、Task 3 项目和工作项公开契约、Task 4 租户注册契约及组合根中的实现装配。
- Produces: 可启动 `DevFlowApplication`；`GET /api/v1/system/assembly` 返回产品版本和已装配模块；Actuator 健康端点。

- [x] **Step 1:** 先写完整模块集合可启动、缺失必选依赖启动失败以及装配端点返回固定模块清单的测试。
- [x] **Step 1a:** 增加产品清单测试：基础模块不可移除，可选业务模块停用后不装配且不影响其他能力，被启用业务模块缺依赖时失败。
- [x] **Step 2:** 运行 `mvn -pl devflow-app -am test`，确认因组合根缺失而失败。
- [x] **Step 3:** 实现显式 Bean 装配、启动前模块校验和只读装配端点。
- [x] **Step 4:** 运行 `mvn test` 与 `mvn verify`，确认全 reactor 通过且使用 `maven.compiler.release=21`。
- [x] **Step 5:** 更新 README，准确标记本批次已实现与仍未验证的外部依赖。
- [x] **Step 6:** 提交 `feat: bootstrap DevFlow G1 application`。

### Task 6: Vue 响应式产品壳

**Files:**
- Create: `devflow-web/package.json`
- Create: `devflow-web/src/**`
- Create: `devflow-web/tests/**`
- Create: `devflow-web/index.html`
- Create: `devflow-web/vite.config.ts`
- Create: `devflow-web/tsconfig*.json`
- Modify: `.gitignore`
- Modify: `README.md`

**Interfaces:**
- Consumes: `GET /api/v1/system/assembly` 的只读状态模型；首批测试使用本地 fixture，不伪造已完成业务接口。
- Produces: 桌面顶部产品导航、项目上下文栏、左侧业务导航、移动端顶部/底部导航和 G1 状态页；共享设计令牌和响应式布局原语。

- [x] **Step 1:** 先写布局状态与组件测试，覆盖桌面主操作、长中文项目名、长标识、空态、错误态以及移动端导航可达。
- [x] **Step 2:** 运行 `pnpm test:run`，确认因组件/布局缺失而失败。
- [x] **Step 3:** 实现独立设计令牌、响应式产品壳和 G1 状态页；参考 TAPD 的信息组织，不复制其品牌资产。
- [x] **Step 4:** 运行 `pnpm test:run`、`pnpm typecheck`、`pnpm build`。
- [x] **Step 5:** 在宽桌面、1366px 和移动端渲染检查主操作、长文本、表格/卡片、焦点、空态和错误态。
- [x] **Step 6:** 更新 README，提交 `feat: add AI-ready responsive Vue product shell`。

