# 本地容器烟测

## 后端自动验证入口

`.github/workflows/backend.yml` 提供手动触发的后端 `mvn clean verify`，包括需要 Docker 的 Testcontainers 测试。该工作流只接受 `self-hosted`、`linux`、`x64`、`devflow-ci` 标签的专用运行器，**尚未配置或在 GitHub 上运行验证**。

运行器需要 JDK 21、Maven 3.9.11、Docker 和到公司 Foundation 制品仓库的网络连接，并由运维在运行器上安全配置 Maven 认证及仓库镜像。当前 POM 引用内网 HTTP 制品地址；应由组织提供可信的 HTTPS 制品代理和运行器 Maven 设置，不要将密码、访问令牌或全局关闭 HTTP 限制的设置提交到仓库。执行前确认 `0.1.0-rc.13` 及全部依赖可从该环境解析。运行器应为隔离、可清理的专用环境；工作流不会在 push 或 pull request 时自动执行，禁止将可接触内网和 Docker 的运行器用于不可信 PR。

在 GitHub 的 Actions 中选择 **Backend verification** 手动运行，并核对测试结果。工作流未配置发布、部署、数据库持久化恢复或真实身份联调，不能单独作为试点验收依据。

当前正式租户模块分库尚未接入，`pilot`、`prod` 和 `production` profile 会拒绝启动；镜像默认使用 `pilot`，因此不能直接用于试点或生产。以下烟测仅使用 `local-smoke` 测试 profile 和临时共享数据库，不能作为隔离验收。

## 分库资源身份预检

在隔离测试环境构建后端 JAR 后，可通过 `java -jar <devflow-app.jar> --devflow-validate-resources` 单独检查数据库连接和资源身份。该命令只读取进程环境变量与 Java 系统属性，不加载 `application.yml`，也不启动业务服务。例如第一项配置的环境变量为：

```text
DEVFLOW_DATA_ISOLATION_MAX_CONNECTIONS=8
DEVFLOW_DATA_ISOLATION_RESOURCES_0_TENANT=team-a
DEVFLOW_DATA_ISOLATION_RESOURCES_0_MODULE=project
DEVFLOW_DATA_ISOLATION_RESOURCES_0_URL=jdbc:mysql://db-host/team_a_project
DEVFLOW_DATA_ISOLATION_RESOURCES_0_USERNAME=<专用账号>
DEVFLOW_DATA_ISOLATION_RESOURCES_0_PASSWORD=<由安全渠道注入>
DEVFLOW_DATA_ISOLATION_RESOURCES_0_MAX_POOL_SIZE=2
```

其他资源从索引 `1` 开始依次配置；账号密码不得写入仓库或命令参数。成功只表示连接及所观察到的数据库、账号身份符合检查，**不证明权限最小化、迁移完整、物理拓扑隔离或业务路由可用**。预检不会创建表或更改数据，也不能用于解除试点/生产启动闸门。

测试用例检索增加了租户模块路由原型：在临时 MySQL 的两个独立测试库、受限账号和同一用例 UUID 下验证了查询、编号、跨租户拒绝与项目撤权。项目授权在该测试中使用测试替身；该原型尚未接入应用装配，不能说明生产路由或完整测试业务已实现分库。

当前共享 MySQL 和本地附件的备份恢复演练入口见 [备份恢复说明](mysql-recovery.md)；正式环境切换不包含在脚本中。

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
