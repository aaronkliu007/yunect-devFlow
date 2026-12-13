# 租户模块数据库迁移入口

状态：本地验证中的迁移能力。租户模块模式的应用启动保护仍然开启，运行迁移不代表隔离或试点准备完成。

本地账号显示名称需要控制库的 local_auth V6 迁移。隔离模式升级时先备份并使用原控制库迁移账号执行 `--devflow-migrate-control`，完成后再启动新应用；原账号没有显示名称时继续使用登录名展示。迁移不会修改登录名或 API 密钥。

隔离模式首次初始化控制库时，先确认 `SPRING_DATASOURCE_URL` 指向专门的控制库、账号具备迁移权限，并设置 `DEVFLOW_DATA_ISOLATION_MODE=tenant-module`；如果启用个人工作台，还须设置 `DEVFLOW_MODULES_PERSONAL_WORKBENCH_ENABLED=true`，再执行 `java -jar devflow-app.jar --devflow-migrate-control`。该命令迁移租户、本地认证，以及启用时的个人工作台结构，可重复执行；它不会创建数据库、模块账号或迁移租户业务库。完成后可在同一控制库配置下交互执行 `--devflow-bootstrap-account` 和 `--devflow-bootstrap-tenant`。隔离模式启动只读核验上述迁移历史，缺失或待迁移时拒绝启动，不由运行账号执行结构迁移。这些命令不会核验控制库与租户库是否独立，部署前必须自行确认目标和备份；控制库迁移不解除启动保护。迁移及初始化仅在临时 MySQL 和模拟终端验证，真实交付环境待验收。

隔离模式的个人工作台迁移已拆分：控制库只建立跨租户的偏好、最近项目、排序和视图表，租户 `personal-workbench` 资源只建立该租户的稍后处理标记表。共享库模式保留原迁移。若目标库已存在旧版 `flyway_personal_schema_history`，拆分迁移会拒绝执行并保留原数据；**目前尚无已验证的旧数据转换入口**，不要删除历史表或手工改写迁移记录，须先备份并制定数据转换与回退方案。此变更仅对新建隔离测试库验证，不代表旧环境可直接升级。

容量模块也按数据归属拆分：启用容量时，设置 `DEVFLOW_MODULES_CAPACITY_ENABLED=true` 后执行控制库迁移，控制库建立个人容量记录；租户 `capacity` 资源迁移建立项目计划、快照及策略表。应用启动只读校验控制库迁移，运行账号不需要建表权限。原共享库迁移不变；存在 `flyway_capacity_schema_history` 的旧库拒绝拆分迁移，当前没有已验证的数据转换工具，不可删除历史表或手工修改迁移记录。仅新建隔离测试库已验证，正式升级和试点部署仍待验收。

隔离模式的 `--devflow-bootstrap-tenant` 和 `--devflow-provision-tenant` 在写入租户前校验该租户启用模块的资源、数据库身份和迁移历史。须先创建数据库与运行账号、完成租户模块迁移，并为每个运行账号授予本模块 Flyway 历史表的 SELECT。命令加载 Spring Boot 配置文件、profile、进程环境变量和 Java 系统属性；必须使用与应用一致的配置文件位置、profile 和模块开关。命令不接受附加命令行配置参数：若应用使用命令行参数覆盖配置，须将相同值通过环境变量或 Java 系统属性提供给命令。控制库 URL、账号和密码仍由 `SPRING_DATASOURCE_*` 环境变量提供。命令不动态更新已运行实例，开通成功后需重启服务加载相同资源配置；预检不证明全部业务权限和实际部署已就绪。

`--devflow-migrate-tenant-modules` 读取单独的 `devflow.migration` 资源清单，逐个迁移指定租户的指定模块数据库；它不会通过默认数据源迁移其他模块。该命令加载 Spring Boot 配置文件、profile、环境变量和 Java 系统属性，不接受额外命令行参数；执行前须确认生效配置指向预期目标，应用的命令行配置覆盖不会自动传给该命令。迁移账号配置与应用运行账号配置分离，使用的数据库账号必须分别连接对应模块的数据库，并具备执行该模块 Flyway 迁移所需的权限。迁移过程按资源逐个执行，不具备跨库原子性；失败后应检查已完成的库，再用相同配置重试。

本地可复现独立 JAR 命令验证（需要 JDK 21、Maven 和 Docker；测试使用临时 MySQL）：

```shell
mvn -o -q -pl devflow-app -am -DskipTests package
mvn -o -q -pl devflow-app -am '-Dtest=TenantModulePackagedCommandsTest' '-Ddevflow.packaged-commands-test=true' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

该测试仅覆盖一个租户的项目模块和临时数据库，不代替实际部署或全部模块的验收。

建议同时配置应用的 `devflow.data-isolation.resources` 运行账号清单及连接预算，并设置 `DEVFLOW_MIGRATION_VERIFY_RUNTIME_TARGETS=true`。命令在执行任何模块迁移前，按租户和模块比较迁移账号与运行账号连接到的 MySQL `server_uuid` 和数据库名；目标不一致或运行资源缺失时拒绝迁移。两套账号可以不同。该检查只核对已列入迁移清单的目标，不检查数据库权限、数据正确性或复制拓扑；未启用时命令会明确提示未核对运行目标。实际迁移前仍需核对清单及备份。

可用 Python 3 生成两套对应的资源配置，减少重复填写。例如：

```sh
python3 deploy/generate-isolation-config.py --tenant team-a --module project --module work-item \
  --jdbc-template 'jdbc:mysql://db.example:3306/{database}?sslMode=VERIFY_IDENTITY' \
  --output /secure/devflow-resources.properties
```

Windows 可使用 `python` 代替 `python3`。按实际启用模块重复 `--module`，按已准备的租户重复 `--tenant`。示例产生 `df_team_a_project`、`df_team_a_work_item` 两个库名；对 `project` 分别设置 `DF_DB_TEAM_A_PROJECT_RUNTIME_USER`、`DF_DB_TEAM_A_PROJECT_RUNTIME_PASSWORD`、`DF_DB_TEAM_A_PROJECT_MIGRATION_USER` 和 `DF_DB_TEAM_A_PROJECT_MIGRATION_PASSWORD`，其他资源按生成文件中的占位符设置。账号和密码通过安全方式注入环境，不放入文件或 JDBC 地址。可用 `SPRING_CONFIG_ADDITIONAL_LOCATION=file:/secure/devflow-resources.properties` 将文件加入迁移和运行命令；控制库、模块开关及其他配置仍须另行提供。输出文件已存在时工具拒绝覆盖。

如采用同一租户的模块共库方案，可在上述命令中加入 `--layout tenant`。此时项目和工作项都指向 `df_team_a`，其他租户仍指向各自的库；每个模块的运行和迁移账号占位符仍各不相同。默认 `--layout module` 保持每个租户模块使用独立数据库。共库时必须按模块所属表配置运行账号权限，并核对不能读取或修改其他模块的表；仅指定不同账号并不能形成隔离。迁移所需授权需单独配置，迁移完成后应按实际运维方案收回或限制。

该工具只生成配置，不创建数据库、账号或授权，不启用模块，也不运行迁移。请先核对生成的库名、实际服务器、TLS 配置和权限；库名或环境变量规范化后冲突、名称过长或资源超限时工具拒绝生成。生成清单覆盖指定租户与模块的笛卡尔积，按清单分配资源和连接预算；上线前仍须完成隔离、备份和恢复验收，且当前试点启动保护保持开启。

示例环境变量（仅为格式说明，地址和账号须由部署人员配置）：

```text
DEVFLOW_DATA_ISOLATION_MODE=tenant-module
DEVFLOW_MIGRATION_MAXCONNECTIONS=2
DEVFLOW_MIGRATION_RESOURCES_0_TENANT=tenant-a
DEVFLOW_MIGRATION_RESOURCES_0_MODULE=requirement
DEVFLOW_MIGRATION_RESOURCES_0_URL=jdbc:mysql://db-host:3306/tenant_a_requirement
DEVFLOW_MIGRATION_RESOURCES_0_USERNAME=<独立迁移账号>
DEVFLOW_MIGRATION_RESOURCES_0_PASSWORD=<通过安全方式注入>
DEVFLOW_MIGRATION_RESOURCES_0_MAXPOOLSIZE=1
DEVFLOW_MIGRATION_RESOURCES_1_TENANT=tenant-a
DEVFLOW_MIGRATION_RESOURCES_1_MODULE=work-item
DEVFLOW_MIGRATION_RESOURCES_1_URL=jdbc:mysql://db-host:3306/tenant_a_workitem
DEVFLOW_MIGRATION_RESOURCES_1_USERNAME=<独立迁移账号>
DEVFLOW_MIGRATION_RESOURCES_1_PASSWORD=<通过安全方式注入>
DEVFLOW_MIGRATION_RESOURCES_1_MAXPOOLSIZE=1
```

```sh
java -jar devflow-app.jar --devflow-migrate-tenant-modules
```

当前支持的模块为 `project`、`work-item`、`requirement`、`time`、`personal-workbench`、`baseline`、`release`、`weekly`、`capacity`、`test-management`、`design-artifact`、`attachments`、`code-reference` 和 `ai-runtime`。未知模块会在任何迁移执行前拒绝；资源加载时检查连接的 MySQL 服务器、数据库和账号身份。按试点方案，同一租户的不同模块可以使用同一数据库，但必须使用不同账号；不同租户不得共用同一个数据库，同一服务器上的账号不得复用。 为避免 MySQL 数据库名大小写规则差异造成别名绕过，同一服务器上仅大小写不同的库名会被保守视为同一库；控制库和租户库也不能仅以大小写区分。MySQL 中 schema 和 database 是同一概念，同库内的模块边界需要通过表级授权等措施落实。这些身份检查不验证实际授权范围、迁移权限、物理拓扑或跨模块读取权限；通过预检不代表试点隔离已完成。

租户注册、本地账户等产品级数据不在此命令范围内；个人工作台中的跨租户数据与完整运行时路由也仍需完成隔离设计和验收。当前测试使用临时 MySQL 上的独立账号，覆盖两租户需求库、工作项库、重复迁移和错误模块拒绝；并单独检查环境变量绑定。

2026-12-10：另在两个租户数据库中分别使用项目、工作项独立迁移账号，对同一租户数据库执行两个模块的完整迁移及重复迁移，检查各自 Flyway 历史表；对项目授权表和工作项表单独授权的运行账号，验证跨模块和跨租户查询被拒。测试迁移账号拥有各自租户数据库的完整权限，运行账号仅用于两张表的只读权限抽查；这不证明所有业务表的最小权限、应用完整运行或生产部署。尚未在真实部署环境执行。
