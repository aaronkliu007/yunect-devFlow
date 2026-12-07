# 后端运行镜像

本目录提供后端 JAR 的镜像入口，不含数据库、身份服务或前端，也不表示试点或生产验收完成。仓库根目录先使用可访问 Foundation 制品的 Maven 环境执行：

- 使用 JDK 21 和 Maven，先用 `mvn -version` 确认 Maven 实际使用的 Java 版本；仅系统 `java -version` 为 21 不代表 Maven 也在使用 21。
- 根 POM 的 Foundation `0.1.0-rc.13` 来自公司内网 `yun-foundation-releases` 仓库。构建机须能访问该仓库和其他依赖来源；GitHub 公共执行器不能假定能访问内网。
- 当前仓库地址为内网 HTTP，Maven 默认 HTTP 阻止规则可能拒绝解析。由环境管理员在构建机的用户级 `settings.xml` 中，仅对已确认可信的 `yun-foundation-releases` 配置专用镜像与必要认证；不要全局解除 HTTP 限制，也不要将账号、密码或令牌写入仓库。优先使用组织提供的 HTTPS 制品代理。
- 使用全新本地 Maven 仓库验证时需要重新解析依赖；离线 `mvn -o` 只能证明已有缓存可用。制品库可用性、认证及依赖完整性需在实际构建环境核验。

```sh
mvn -pl devflow-app -am package -DskipTests
docker build -f devflow-app/deploy/Dockerfile -t devflow-api:<version> devflow-app
```

默认选择 `target/devflow-app-1.0.0-SNAPSHOT.jar`。构建其他版本时，先用相同版本的源码和依赖生成对应 JAR，再明确指定文件（路径相对于 `devflow-app` 构建上下文）：

```sh
docker build -f devflow-app/deploy/Dockerfile \
  --build-arg APP_JAR=target/devflow-app-1.0.0.jar \
  -t devflow-api:1.0.0 devflow-app
```

指定的文件不存在时构建会失败；不要用镜像标签代替对 JAR 版本及来源的核对。

镜像以非 root 用户运行，监听端口默认 8080。运行环境需注入数据库连接配置以及已验证的 OIDC、成员和项目授权配置；不要把密码或令牌写入镜像。数据库迁移目前仍由应用启动时检查并执行：默认项目和工作项模块在数据库已完成迁移后可用仅有 DML 权限的账号启动，但数据库为空时该账号会启动失败。当前数据源为共享模式，租户模块独立数据源尚未接入。

交付镜像默认启用 `pilot` profile。目前租户模块分库尚未接入，`pilot`、`prod` 和 `production` 均会拒绝启动；试点或生产不得通过切换其他 profile 绕过该限制。完成隔离装配后，试点或生产还需设置 `YUN_OIDC_MODE=resource-server`、`DEVFLOW_AUTHORIZATION_MODE=database`、以 `jdbc:mysql://` 开头的 `SPRING_DATASOURCE_URL` 和 `DEVFLOW_IDENTITY_LIVE_CHECK_ENABLED=true`。URL 前缀检查不证明数据库可连接、账号权限正确或数据已隔离；issuer、受众、实际身份服务和撤权链路也仍需另行验证。本地测试可以明确使用 `local-smoke` profile 和临时数据库。

在线检查令牌状态需通过安全的环境变量或密钥管理提供 `DEVFLOW_IDENTITY_INTROSPECTION_URI`、`DEVFLOW_IDENTITY_INTROSPECTION_CLIENT_ID` 和 `DEVFLOW_IDENTITY_INTROSPECTION_CLIENT_SECRET`。该能力使用 Foundation 0.1.0-rc.13，先进行本地 JWT 校验再向身份服务检查状态；身份服务不可用时请求不会放行。非试点／生产 profile 默认关闭在线检查；正式试点前必须与真实 Identity 服务联调，并确认客户端权限、网络信任、可用性和故障响应；不要将服务端密钥放入镜像或前端配置。

在线检查模式下，失效令牌返回 401；身份认证服务故障返回 503，客户端可提示稍后重试，而不是要求用户反复登录。该行为已在模拟身份服务、真实 MySQL 和本地嵌入式 HTTP 服务中验证，真实 Identity 与网络故障仍需联调。

## 核心表独立迁移

先用安全方式向进程环境注入迁移账号的 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_PASSWORD`，其中 URL 必须为 MySQL JDBC 地址。连接目标必须为事先确认并备份的数据库，然后执行：

```sh
docker run --rm --network <database-network> \
  -e SPRING_DATASOURCE_URL -e SPRING_DATASOURCE_USERNAME -e SPRING_DATASOURCE_PASSWORD \
  devflow-api:<version> --devflow-migrate-core
```

命令仅迁移租户、项目和工作项核心表，完成后退出，不启动 Web；可以重复执行。若同时启用需求和工时，将命令末尾替换为：

```sh
--devflow-migrate=core,requirement,time
```

模块清单必须包含 `core`；可选项为 `requirement`、`time`、`personal-workbench`、`baseline`、`release`、`weekly`、`capacity`、`test-management`、`design-artifact`、`attachments`、`code-reference`、`ai-runtime`。按实际启用的模块显式列出，未知或重复名称会被拒绝。该命令不自动启用模块，也不自动补齐模块依赖，只支持当前共享数据源模式。首次安装或升级需要执行相应迁移；后续应用仍会检查 Flyway 状态。

如果启用的模块尚未迁移，而运行账号没有建表权限，应用会启动失败，日志可能出现对应 `flyway_*_history` 表的 `CREATE command denied`。检查实际启用模块及数据库目标，使用迁移账号补跑包含该模块的迁移命令，再用受限运行账号启动；不要给运行账号添加 DDL 权限。已用工时模块在临时 MySQL 中验证该处理过程。

测试已在临时 MySQL 中覆盖全部现有模块的迁移及受限账号重复检查。预迁移后，以仅有 SELECT、INSERT、UPDATE、DELETE 权限的账号启用了需求、工时、测试、附件、设计、版本、周报、容量和个人工作台等模块，并完成需求创建、任务创建及工时登记的服务层验证；AI 运行模块关闭。测试身份服务为模拟，其余业务操作、真实身份以及生产权限仍未验收。

2026-12-02 本机使用离线 Maven 缓存构建 JAR，并使用固定摘要的 Microsoft OpenJDK 21 基础镜像构建后端镜像；以 UID 10001 连接临时 MySQL 容器启动后，`/actuator/health` 返回 `UP`。此烟测使用临时测试凭据和具有建表权限的数据库账号，没有接入真实身份服务或验证业务流程。正式交付前需在可访问镜像与制品仓库的全新环境完成构建、鉴权、迁移、升级和恢复验证。
