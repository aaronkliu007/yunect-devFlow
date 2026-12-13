# 租户模块数据库迁移入口

状态：本地验证中的迁移能力。租户模块模式的应用启动保护仍然开启，运行迁移不代表隔离或试点准备完成。

本地账号显示名称需要控制库的 local_auth V6 迁移。隔离模式升级时先备份并使用原控制库迁移账号执行 `--devflow-migrate-control`，完成后再启动新应用；原账号没有显示名称时继续使用登录名展示。迁移不会修改登录名或 API 密钥。

隔离模式首次初始化控制库时，先确认 `SPRING_DATASOURCE_URL` 指向专门的控制库、账号具备迁移权限，并设置 `DEVFLOW_DATA_ISOLATION_MODE=tenant-module`；如果启用个人工作台，还须设置 `DEVFLOW_MODULES_PERSONAL_WORKBENCH_ENABLED=true`，再执行 `java -jar devflow-app.jar --devflow-migrate-control`。该命令迁移租户、本地认证，以及启用时的个人工作台结构，可重复执行；它不会创建数据库、模块账号或迁移租户业务库。完成后可在同一控制库配置下交互执行 `--devflow-bootstrap-account` 和 `--devflow-bootstrap-tenant`。隔离模式启动只读核验上述迁移历史，缺失或待迁移时拒绝启动，不由运行账号执行结构迁移。这些命令不会核验控制库与租户库是否独立，部署前必须自行确认目标和备份；控制库迁移不解除启动保护。迁移及初始化仅在临时 MySQL 和模拟终端验证，真实交付环境待验收。

隔离模式的个人工作台迁移已拆分：控制库只建立跨租户的偏好、最近项目、排序和视图表，租户 `personal-workbench` 资源只建立该租户的稍后处理标记表。共享库模式保留原迁移。若目标库已存在旧版 `flyway_personal_schema_history`，拆分迁移会拒绝执行并保留原数据；**目前尚无完整且经过正式验收的旧数据转换入口**，不要删除历史表或手工改写迁移记录，须先备份并制定数据转换与回退方案。此变更仅对新建隔离测试库验证，不代表旧环境可直接升级。

容量模块也按数据归属拆分：启用容量时，设置 `DEVFLOW_MODULES_CAPACITY_ENABLED=true` 后执行控制库迁移，控制库建立个人容量记录；租户 `capacity` 资源迁移建立项目计划、快照及策略表。应用启动只读校验控制库迁移，运行账号不需要建表权限。原共享库迁移不变；存在 `flyway_capacity_schema_history` 的旧库拒绝拆分迁移，当前尚无完整且经过正式验收的数据转换工具，不可删除历史表或手工修改迁移记录。仅新建隔离测试库已验证，正式升级和试点部署仍待验收。

## 旧共享库的只读盘点

对同时安装了当前版本个人工作台和容量模块的旧共享库，可在备份后使用只读数据库账号运行：

```shell
# 通过安全方式设置 SPRING_DATASOURCE_URL、SPRING_DATASOURCE_USERNAME、SPRING_DATASOURCE_PASSWORD
java -jar devflow-app.jar --devflow-inspect-legacy-split
```

连接必须明确指向待盘点的旧共享库；账号需要读取两模块的全部业务表、两张旧 Flyway 历史表和 `tenant_registry`。命令校验旧迁移历史并输出数据库服务器 UUID、库名、全局表与待拆分源表的行数、按租户归属的行数，以及无法归属或引用异常的计数；缺失表、权限或历史不匹配时失败。模块没有安装或版本尚未更新时，此入口不适用。结果可能包含租户标识，应按内部运维资料保管。Flyway 日志可能与最终 JSON 同时输出，JSON 位于最后一行。

`deferred_owners` 是该租户工作与事件引用的去重负责人数量，不是全局负责人表的行数之和；同一负责人可能属于多个租户。按租户结果中未出现的计数项表示该项为零。`unassigned` 包含未注册租户、无业务引用的延后负责人、孤立子记录，以及指向不存在或其他项目快照的采集尝试；其中未注册租户以标记计数 1 表示，其他项为记录数。报告中的零值不证明不存在其他逻辑错误或所有历史数据都可转换。

这只是一次只读快照，不生成备份、不复制数据、不校验目标库或授权，也不代表可安全切换。停写、核对备份和目标映射后应重新盘点，并逐表、逐租户对账；当前仅有下文所述的部分数据复制入口，完整旧库转换仍未验证；不能删除旧表或修改 Flyway 历史绕过保护。

## 个人工作台全局数据复制（本地验证阶段）

`--devflow-copy-legacy-personal-global` 将旧共享库的个人偏好、最近项目、手工排序、保存视图及其事件复制到新控制库对应的十张表，保留原主键、租户引用和事件记录；它处理全部用户及租户，不复制稍后处理或容量数据。须先用隔离模式控制库迁移创建新结构，并确认目标十张表为空。源、目标环境变量沿用下节 `DEVFLOW_LEGACY_SOURCE_*` 和 `DEVFLOW_SPLIT_TARGET_*`，不需要 `DEVFLOW_SPLIT_TENANT`。例如：

```shell
java -jar devflow-app.jar --devflow-copy-legacy-personal-global
```

命令核对源库与目标库的服务器 UUID、库名、两边 Flyway 历史、InnoDB 表类型以及对应表的列定义；源与目标必须是不同数据库。源账号需 SELECT 旧个人模块全部相关表，目标账号需 SELECT/INSERT 控制库中对应表以及 SELECT 迁移历史。目标十张表必须全部为空，其他控制库表不会由此命令改写。若数据存在违反目标约束的记录，复制失败并尝试回滚；完成后输出每张表的复制行数。

执行前同样必须停写、停止目标库的应用访问、确认目标映射和可恢复备份。程序不阻止并发写入，不会校验所有权限、索引或触发器，也不以行数证明数据一致。提交时连接中断的结果可能不确定，若目标非空需先对账和按既定恢复方案处理，不会自动覆盖或清空。此入口仅在同一临时 MySQL 实例的独立库及受限账号下验证；未完成真实环境、跨服务器、打包命令和全量迁移验收，不解除试点启动保护。

## 个人容量数据复制（本地验证阶段）

`--devflow-copy-legacy-capacity-global` 将旧共享库的个人容量负责人和日期修订历史两张表复制到新控制库；它处理全部人员，不复制项目容量计划、项目快照或策略。先完成控制库容量模块迁移并确认这两张目标表为空，使用下节的 `DEVFLOW_LEGACY_SOURCE_*` 与 `DEVFLOW_SPLIT_TARGET_*` 环境变量，不需要 `DEVFLOW_SPLIT_TENANT`：

```shell
java -jar devflow-app.jar --devflow-copy-legacy-capacity-global
```

该命令和上节采用相同的源目标身份、Flyway、表类型、列定义和事务检查；源账号需 SELECT 旧容量模块历史及两张个人容量表，目标账号需 SELECT/INSERT 对应两张表以及 SELECT 目标容量迁移历史。其他控制库表不参与复制。执行前仍须停写、停止目标应用访问、核实资源配置与备份；程序不阻止并发写入，不检查全部索引或触发器。提交中断时结果可能不确定，目标非空时拒绝覆盖；需先核对再按恢复方案处理。

本入口只在同一临时 MySQL 实例的独立库及受限账号下做过数据对比和回滚测试，真实环境、跨服务器和打包命令尚未验收；不解除试点启动保护。

## 项目容量的单租户复制（本地验证阶段）

`--devflow-copy-legacy-capacity-tenant` 将指定租户的项目容量计划与修订、每日快照及成员、快照策略与历史和执行记录复制到已完成容量租户迁移的空目标表。子表按父记录归属筛选，保留原标识与历史；源库发现无法归属的孤立子记录或该租户的快照引用跨项目时会拒绝复制。源账号需要 SELECT 租户登记、旧容量模块历史和七张容量表；目标账号需要对七张表的 SELECT/INSERT 及迁移历史 SELECT。目标七张表必须全部为空。

按下节配置源和目标连接、经过独立核验的服务器 UUID、库名及 `DEVFLOW_SPLIT_TENANT`，但目标地址必须指向该租户的 **capacity 模块库**，不是个人模块库。人工确认租户与目标库映射后执行：

```bash
java -jar devflow-app.jar --devflow-copy-legacy-capacity-tenant
```

该命令检查源目标身份、Flyway 版本、表类型与列定义，并在目标库中使用单个事务；它不阻止并发写入，也不校验全部索引和触发器。执行前须停止源库写入及目标应用访问并核验备份；提交时连接中断可能导致结果不确定，应先核对目标和恢复方案，不能直接重试覆盖。完成后须逐表逐租户核对内容与权限，并验证业务行为；行数不能替代对账。打包 JAR 命令已在两个独立临时 MySQL 实例验证，错误身份和非空目标拒绝通过服务方法验证；真实环境尚未验收，也不能解除试点启动保护。

## 稍后处理数据的单租户复制（本地验证阶段）

`--devflow-copy-legacy-deferred` 只复制一个租户的稍后处理工作项、操作事件及所引用的负责人；保留负责人 ID、请求 ID、时间和恢复日期。它不复制个人偏好、最近项目、排序、视图或任何容量数据，不能单独完成旧库转换。尚未在真实部署环境或打包命令中验收，试点启动保护保持开启。

准备源库只读账号与目标库 SELECT/INSERT 账号，通过安全渠道设置以下环境变量，再运行命令：

```text
DEVFLOW_LEGACY_SOURCE_URL=jdbc:mysql://<源主机>:<端口>/<旧库>
DEVFLOW_LEGACY_SOURCE_USERNAME=<源库只读账号>
DEVFLOW_LEGACY_SOURCE_PASSWORD=<安全注入>
DEVFLOW_LEGACY_SOURCE_SERVER_UUID=<独立核验的源服务器 UUID>
DEVFLOW_LEGACY_SOURCE_DATABASE=<独立核验的源库名>
DEVFLOW_SPLIT_TARGET_URL=jdbc:mysql://<目标主机>:<端口>/<租户个人模块库>
DEVFLOW_SPLIT_TARGET_USERNAME=<目标库账号>
DEVFLOW_SPLIT_TARGET_PASSWORD=<安全注入>
DEVFLOW_SPLIT_TARGET_SERVER_UUID=<独立核验的目标服务器 UUID>
DEVFLOW_SPLIT_TARGET_DATABASE=<独立核验的目标库名>
DEVFLOW_SPLIT_TENANT=<待复制租户标识>
```

```shell
java -jar devflow-app.jar --devflow-copy-legacy-deferred
```

分别连接源库和目标库执行 `SELECT @@server_uuid, DATABASE()`，结合盘点和实际资源配置独立核对上述预期身份；不要把密码或令牌放进 JDBC URL。源库需有当前个人工作台旧迁移历史及 `tenant_registry`；目标库需先完成个人工作台租户模块迁移，且三张稍后处理表全部为空。源和目标不能是同一数据库，源中对应租户必须存在且没有孤立的稍后处理记录；源表、目标表和源租户表须为 InnoDB 基础表。命令不会创建库、账号或执行迁移，也不会验证目标资源是否实际分配给所选租户；配置映射和权限仍须人工核实。

执行前必须停止源库写入及目标库的应用访问，并确认可恢复的备份；程序不能阻止其他实例并发写入。复制在目标库单个事务内完成，失败时尝试回滚，成功后输出源、目标身份及复制行数。连接在提交时中断可能导致结果不确定，非空目标将拒绝再次执行；应先核对目标数据和备份，再决定恢复或重建，不能直接删除已有表或修改迁移历史。完成后需对照旧库逐项核验数据、目标授权和应用行为，不能仅凭行数判断迁移成功。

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
