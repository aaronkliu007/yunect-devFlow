# 本地容器烟测

## 独立开发验证包

在已安装 JDK 21、Maven、Node.js、pnpm 和 Python 3.9 或更新版本，且依赖可用的 Windows 开发环境，可从仓库根目录执行：

```powershell
pwsh -NoProfile -File tools/build-standalone-validation-bundle.ps1 -OutputDirectory C:\temp\devflow-validation
```

也可以使用 Python 3.9 或更新版本运行跨平台入口，仍需预先安装上述构建工具并准备依赖：

```sh
python3 tools/build_standalone_validation_bundle.py /tmp/devflow-validation
```

Windows 可将 `python3` 换为 `python`，并使用 Windows 输出路径。跨平台入口已在 Windows 和本地 Linux 容器执行完整构建；Linux 验证使用工作区副本、本地 Maven 缓存及按锁文件安装的前端依赖，macOS 和实际部署环境尚未验证。

输出目录必须不存在或为空。脚本独立构建 DevFlow 后端与本地登录前端，输出 JAR、静态页面、镜像构建文件、数据库迁移与恢复材料和 SHA-256 清单，不依赖 msgFlow 或统一身份服务。清单记录 Git HEAD 和工作区是否有未提交改动。构建前后及文件复制后会检查 HEAD、暂存区、已跟踪文件和未忽略的未跟踪文件；发现变化时拒绝生成清单。该检查不能发现期间修改后又恢复的内容，也不覆盖被 Git 忽略的依赖或生成文件，不构成可复现构建证明。构建跳过后端测试，不包含数据库和凭据，不等于业务验收，也不能解除试点/生产启动保护。

验证包内的 `deploy/compose.validation.yml` 可按包内 README 启动本机临时验证环境并交互初始化账号和租户。数据库使用临时存储，停止数据库容器后数据消失；它带固定测试密码，不得用于真实业务或作为备份。

在包目录执行 `python verify-validation-bundle.py` 可核对清单中列出的文件；校验不检查额外文件，也无法认证清单来源。

## 自动验证入口

前端的 `.github/workflows/frontend.yml` 已配置 push、pull request 和手动触发，使用 Node 24、pnpm 10.11、锁文件安装、构建及组件测试。本地运行可在 `devflow-web` 目录执行 `corepack pnpm install --frozen-lockfile`、`corepack pnpm build` 和 `corepack pnpm test:run`。当前工作区的前端全量测试尚未通过，具体结果见状态总表；尚不能据此声称 GitHub 工作流已通过。

`.github/workflows/backend.yml` 提供手动触发的后端 `mvn clean verify`，包括需要 Docker 的 Testcontainers 测试。该工作流只接受 `self-hosted`、`linux`、`x64`、`devflow-ci` 标签的专用运行器，**尚未配置或在 GitHub 上运行验证**。

运行器需要 JDK 21、Maven 3.9.11、Docker 和到公司 Foundation 制品仓库的网络连接，并由运维在运行器上安全配置 Maven 认证及仓库镜像。当前 POM 引用内网 HTTP 制品地址；应由组织提供可信的 HTTPS 制品代理和运行器 Maven 设置，不要将密码、访问令牌或全局关闭 HTTP 限制的设置提交到仓库。执行前确认根 POM 指定的 Foundation 版本及全部依赖可从该环境解析。运行器应为隔离、可清理的专用环境；工作流不会在 push 或 pull request 时自动执行，禁止将可接触内网和 Docker 的运行器用于不可信 PR。

在 GitHub 的 Actions 中选择 **Backend verification** 手动运行，并核对测试结果。工作流未配置发布、部署、数据库持久化恢复或真实身份联调，不能单独作为试点验收依据。

当前正式租户模块分库尚未验收，`pilot`、`prod` 和 `production` profile 会拒绝启动；镜像默认使用 `pilot`，因此不能直接用于试点或生产。`isolation-dev` profile 可供本地分库集成验证，要求 `devflow.data-isolation.mode=tenant-module`、本地认证、数据库授权、MySQL 和显式配置 `server.address=127.0.0.1` 或 `::1`，不能与试点或生产 profile 同时启用。若配置独立管理端口，还须设置 `management.server.address` 为上述回环地址。回环绑定不阻止本机反向代理或端口转发对外暴露，须自行隔离测试环境；该 profile 不得用于真实业务。以下烟测仅使用 `local-smoke` 测试 profile 和临时共享数据库，不能作为隔离验收。

离线本地账号创建、租户开通及密码重置命令使用 Spring Boot 配置文件、profile、环境变量及系统属性读取控制库连接；执行前请确认其配置与目标实例一致。数据库密码应通过安全的部署配置提供，不要提交至仓库或写入命令行参数。

本地隔离 JAR 回归可依次执行 `mvn -o -q -pl devflow-app -am -DskipTests package` 和 `mvn -o -q -pl devflow-app -am '-Dtest=TenantSharedCoreWebTest' '-Dsurefire.failIfNoSpecifiedTests=false' '-Ddevflow.isolated-jar-test=true' test`；需要可用 Docker 和已缓存的 MySQL 测试镜像。测试使用临时数据库、模拟终端和回环 HTTP，启动并停止独立 JAR 进程，覆盖需求分解、任务分派与流转、关联用例执行、工时、需求关联版本、版本发布及撤权拒绝；不覆盖浏览器、多用户并发、真实部署或生产隔离验收。2026-12-10 在含未提交改动的工作区验证通过，JAR SHA-256 为 `F9DA63AA09DEDD0E0D9030CD25F23C32496063005B28C743A2B6FC925FB2C251`，该值仅标识当次构建产物。

## 分库资源身份预检

在隔离测试环境构建后端 JAR 后，可通过 `java -jar <devflow-app.jar> --devflow-validate-resources` 单独检查数据库连接和资源身份。该命令加载 Spring Boot 配置文件、profile、进程环境变量及 Java 系统属性，不启动业务服务，也不接受额外命令行参数。须使用与应用一致的配置位置和 profile；应用通过命令行覆盖的配置须改用环境变量或 Java 系统属性提供给此命令。例如第一项配置的环境变量为：

```text
SPRING_DATASOURCE_URL=jdbc:mysql://db-host/devflow_control
SPRING_DATASOURCE_USERNAME=<控制库运行账号>
SPRING_DATASOURCE_PASSWORD=<由安全渠道注入>
DEVFLOW_DATA_ISOLATION_MAX_CONNECTIONS=8
DEVFLOW_DATA_ISOLATION_RESOURCES_0_TENANT=team-a
DEVFLOW_DATA_ISOLATION_RESOURCES_0_MODULE=project
DEVFLOW_DATA_ISOLATION_RESOURCES_0_URL=jdbc:mysql://db-host/team_a_project
DEVFLOW_DATA_ISOLATION_RESOURCES_0_USERNAME=<专用账号>
DEVFLOW_DATA_ISOLATION_RESOURCES_0_PASSWORD=<由安全渠道注入>
DEVFLOW_DATA_ISOLATION_RESOURCES_0_MAX_POOL_SIZE=2
```

其他资源从索引 `1` 开始依次配置；账号密码不得写入仓库或命令参数。预检需要控制库运行账号，并拒绝控制库与租户资源在同一 MySQL 实例上共用数据库或认证账号。成功只表示连接及所观察到的数据库、账号身份符合检查，**不证明权限最小化、迁移完整、物理拓扑隔离或业务路由可用**。预检不会创建表或更改数据，也不能用于解除试点/生产启动闸门。

隔离模式应用装配检查启动时已启用租户的模块资源覆盖和迁移历史；每个模块运行账号须对本模块的 Flyway 历史表具有 SELECT 权限。检查不执行迁移，也不验证实际表结构或全部数据权限。`--devflow-validate-resources` 仍只检查资源身份，不检查覆盖或迁移。应用启动后创建的租户不会自动加载新资源，相关开通流程仍需完善。AI 执行器尚未具备租户隔离：隔离模式即使配置启用 AI，也会将其禁用并记录启动警告，不装配接口或发布 AI 能力；项目管理核心模块不依赖 AI。此行为仅在移除启动保护的测试夹具中验证，不能解除正式启动闸门。

在准备本地分库联调时，可运行 `java -jar <devflow-app.jar> --devflow-check-isolation`，依次执行迁移状态、读取隔离和写入隔离的只读检查；任一步失败即返回非零。命令可能执行大量数据库查询，应在隔离维护环境或业务低峰运行。输出会说明未检查的对象与跨服务器资源；**检查通过不代表试点或生产环境已验收，也不解除启动闸门**。配置与凭据通过安全配置文件或环境变量提供，命令不接受附加参数。

也可单独运行 `java -jar <devflow-app.jar> --devflow-check-readiness`。该只读命令使用应用配置，检查控制库迁移历史、已启用租户的模块资源覆盖以及对应模块的 Flyway 迁移历史；没有启用租户、配置缺失或迁移未完成时失败，不执行迁移。命令不接受附加参数，配置与凭据通过安全的配置文件或环境变量提供。通过仅表示上述检查通过，**不证明数据库授权、业务路由、恢复或试点/生产环境已验收，也不解除启动闸门**。已用临时 MySQL 和打包 JAR 验证单租户缺失资源时失败，并在本地双租户恢复演练中验证项目、工作项、需求、测试、工时、发布、附件、代码关联、设计成果、个人工作台、基线、容量及周报共 26 个模块资源的成功检查；实际部署及其余模块尚未联调。

检查全部成功后，命令按租户和模块列出本次核对过的资源，例如 `checked tenant=team-a module=project`，便于与计划开通的范围对照；清单行不包含连接地址或账号密码，Flyway 等运行日志仍可能显示数据库地址，应控制日志访问权限。清单仅包含启用租户要求检查的模块，不代表未启用模块已验收。

### 跨资源只读权限抽查

使用与应用一致的配置、运行账号和 profile，可在隔离维护环境执行 `java -jar <devflow-app.jar> --devflow-audit-read-isolation`。命令先要求至少一个启用租户，核对启用租户的必需模块均已配置，再通过只读查询在同一 MySQL 服务器上逐一检查控制库及配置的租户模块账号能否读取其他资源的基础表和视图；发现可以读取即失败，无法判断时也失败。它不修改数据，但会建立数据库连接并执行大量查询，应在业务低峰运行。凭据通过安全配置文件或环境变量提供，不要写在命令行中。

该检查覆盖目标账号可见的基础表和视图；当资源位于不同数据库时，还检查读取账号在目标数据库中可见的对象，因此能发现部分列级读取误授权。同库时不能仅凭可见性判断对象归属；双方均不可见的对象、存储过程、写入权限、未配置的资源及其他 MySQL 服务器之间的访问仍未覆盖。若目标账号自身可见的对象无法读取，检查会失败而不会跳过。不同服务器的资源对会被跳过并在结果中计数；没有同服务器可比较资源时检查失败。通过不代表完整授权审计、业务路由或试点/生产验收，也不解除启动保护。请结合数据库管理员对全部授权的核对及真实隔离演练使用。

### 跨资源写权限抽查

可使用相同配置运行 `java -jar <devflow-app.jar> --devflow-audit-write-isolation`。命令检查至少一个启用租户和所需资源，随后对同一 MySQL 服务器上其他资源账号可见的基础表和可更新视图，用 `EXPLAIN` 检查跨资源的 `DELETE` 以及非生成列的 `INSERT`、`UPDATE` 权限；不同数据库还包括检查账号自身可见的目标对象，避免漏掉目标账号不可见的误授权；**不会执行写操作**。发现可写或无法判断时返回失败，输出指出资源和对象。该检查可能执行大量数据库语句，应在隔离维护环境或业务低峰运行；凭据通过安全配置文件或环境变量提供。

检查仅覆盖目标账号可见的基础表和可更新视图，以及不同数据库中检查账号可见的对象；同库中无法单凭可见性判定对象归属。不覆盖其他视图、双方均不可见的对象、存储过程、触发器带来的间接访问、其他服务器之间的访问、未配置资源或所有授权形式；生成列不作为写入目标检查。跨服务器资源对会跳过并计数，完全没有同服务器可比较的资源时检查失败。`EXPLAIN` 可涉及数据库元数据访问，检查不是完整授权审计、生产隔离证明或试点准入，也不会解除启动保护。应由数据库管理员核查实际授权并执行隔离及恢复演练。

2026-12-11：独立打包 JAR 在 `isolation-dev` 下使用临时 MySQL 验证了两个本地租户的项目、工作项及测试模块路由，真实 HTTP 覆盖登录、项目、任务、版本与测试计划关联；跨租户接口和部分跨库读取被拒绝。此验证未覆盖需求、工时、全部模块或实际部署，不能替代试点验收。

后续扩展验证了相同打包 JAR 在双租户独立数据库账号下的需求创建与任务分解、测试计划执行和工时登记；跨租户需求、工时接口及部分跨库读取被拒绝。后续已将发布评审和版本状态流转纳入相同的双租户分库 HTTP 验证；验证仍为本地临时环境，不包含浏览器或实际部署。

测试管理在 `isolation-dev` 模式通过 `TenantScopedTestManagement` 装配到各租户的测试模块资源；早期只读检索原型本身没有装配。已有临时 MySQL、受限模块账号和 MockMvc 验证创建、关联及执行用例，但这不等于真实部署的完整测试业务和全部数据权限已经验收。正式试点启动保护仍然生效。

当前共享 MySQL 和本地附件的备份恢复演练入口，以及同一 MySQL 实例多库恢复点实验入口，见 [备份恢复说明](mysql-recovery.md)；正式环境切换不包含在脚本中。

`compose.smoke.yml` 用于验证前端网关、后端进程和 MySQL 的基本连通，不提供正式登录或业务验收。数据库使用临时内存目录，容器停止后数据消失；文件中的固定密码只用于此测试，禁止放入真实数据。

先在仓库根目录构建后端，再构建前端：

```sh
mvn -pl devflow-app -am package -DskipTests
cd devflow-web
pnpm install --frozen-lockfile
pnpm build
cd ..
docker compose -p devflow-smoke -f deploy/compose.smoke.yml up -d --build
docker compose -p devflow-smoke -f deploy/compose.smoke.yml port web 8080
```

使用输出的本地端口访问首页和 `/api/v1/system/assembly`。前端 `/healthz` 只表示网关进程可用，后端正常启动可通过其日志与装配接口确认。测试完成后执行：

```sh
docker compose -p devflow-smoke -f deploy/compose.smoke.yml down --rmi local
```

2026-12-02 的本机测试使用已有 Maven、pnpm 和容器镜像缓存，验证了首页、单页路由、真实后端装配接口及缺失资源 404；停止后端时 API 返回 502。此环境未接入真实 OIDC、未打开业务 API，也未验证持久化备份、数据隔离或生产安全配置。前端身份参数在构建时注入，正式环境必须重新配置并构建。

镜像默认 profile 调整为 `pilot` 后，同日本机以 `local-smoke` profile 重新运行临时 Compose：数据库健康，首页、网关 `/healthz` 和经网关访问的装配接口均返回 200；临时实例和本次构建镜像已清理。该验证仍不覆盖登录或业务 API。


## 可选 Redis 健康检查

DevFlow 默认不要求 Redis，应用自带配置关闭 Redis 健康检查；数据库健康检查仍启用。部署确实接入并依赖 Redis 时，应配置连接并显式设置 `MANAGEMENT_HEALTH_REDIS_ENABLED=true`。如使用 `spring.config.location` 完全替换应用自带配置，应在外部配置中明确设置该项；`spring.config.additional-location` 可以保留应用默认配置。健康检查通过不代表数据隔离或试点验收通过。

## 本地认证与核心业务联调

该入口使用临时共享数据库和本地账号，数据库容器停止后数据消失；仅供本地开发联调，不能放入真实业务数据，也不能作为试点数据隔离验收。保持 `pilot` / `prod` 启动保护。

在仓库根目录执行（PowerShell）：

```powershell
mvn -o -pl devflow-app -am '-DskipTests' package
Push-Location devflow-web
$env:VITE_LOCAL_AUTH = 'true'
pnpm build
Remove-Item Env:VITE_LOCAL_AUTH
Pop-Location
docker compose -p devflow-local-demo -f deploy/compose.smoke.yml -f deploy/compose.local-auth.yml up -d --build
```

后端首次启动需要完成数据库迁移，可通过 `docker compose -p devflow-local-demo -f deploy/compose.smoke.yml -f deploy/compose.local-auth.yml logs -f devflow-api` 查看。完成后在交互式终端依次运行：

```powershell
docker compose -p devflow-local-demo -f deploy/compose.smoke.yml -f deploy/compose.local-auth.yml exec devflow-api java -jar /app/devflow.jar --devflow-bootstrap-account
docker compose -p devflow-local-demo -f deploy/compose.smoke.yml -f deploy/compose.local-auth.yml exec devflow-api java -jar /app/devflow.jar --devflow-bootstrap-tenant
docker compose -p devflow-local-demo -f deploy/compose.smoke.yml -f deploy/compose.local-auth.yml port web 8080
```

按提示输入账号、密码和租户信息，使用输出的本地端口访问并登录。账号和租户初始化各执行一次；重新创建临时数据库后需重新初始化。结束后使用相同项目名执行 `docker compose -p devflow-local-demo -f deploy/compose.smoke.yml -f deploy/compose.local-auth.yml down --rmi local`，仅清理这套测试实例。

2026-12-03 本地验证：使用缓存依赖构建，临时 MySQL 与容器启动后交互初始化账号和租户，通过 HTTP 完成登录、项目、需求、需求分解任务、关联测试用例及执行、版本、发布评审和工时登记。该验证未覆盖真实浏览器、真实用户、多用户并发或正式分库。

同日应用集成测试进一步通过真实项目成员权限接口授予复测权限，验证普通成员不能授权、管理员可以授权，随后完成失败测试关联缺陷、复测退回及复测通过。测试使用临时 MySQL 和 MockMvc，本地账号与项目授权，不依赖 Identity 或 AI；它不代表真实浏览器或生产隔离已验收。

### 可选：后端同时接受本地会话和 OIDC 令牌

本地账号默认可独立使用。如需联调外部 OIDC 资源服务器，可在现有本地账号和数据库授权配置之外设置：

```properties
devflow.local-auth.enabled=true
yun.oidc.mode=resource-server
yun.oidc.external-security-chain=true
yun.oidc.issuer=https://identity.example.com
yun.oidc.audience=devflow
yun.oidc.jwk-set-uri=https://identity.example.com/oauth2/jwks
```

将示例地址和受众替换为身份服务实际配置，签发方不能使用 DevFlow 保留的 `https://devflow.local.invalid`。外部用户仍须按 DevFlow 租户和项目权限授权；Open API 仍使用 DevFlow API Key。该配置是后端联调入口，真实身份服务、前端登录流程和生产部署尚需各自验收；不启用 OIDC 时保持 `yun.oidc.mode=off`。
