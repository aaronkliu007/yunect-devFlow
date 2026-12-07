# 租户模块数据库迁移入口

状态：本地验证中的迁移能力。租户模块模式的应用启动保护仍然开启，运行迁移不代表隔离或试点准备完成。

`--devflow-migrate-tenant-modules` 读取单独的 `devflow.migration` 资源清单，逐个迁移指定租户的指定模块数据库；它不会通过默认数据源迁移其他模块。迁移账号配置与应用运行账号配置分离，使用的数据库账号必须分别连接对应模块的数据库，并具备执行该模块 Flyway 迁移所需的权限。迁移过程按资源逐个执行，不具备跨库原子性；失败后应检查已完成的库，再用相同配置重试。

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

当前支持的模块为 `project`、`work-item`、`requirement`、`time`、`personal-workbench`、`baseline`、`release`、`weekly`、`capacity`、`test-management`、`design-artifact`、`attachments`、`code-reference` 和 `ai-runtime`。未知模块会在任何迁移执行前拒绝；资源加载时检查连接的 MySQL 服务器、数据库和账号身份，清单内不能重复使用同一个数据库或账号。这些检查不验证实际授权范围、物理拓扑或跨库读取权限。

租户注册、本地账户等产品级数据不在此命令范围内；个人工作台中的跨租户数据与完整运行时路由也仍需完成隔离设计和验收。当前测试使用临时 MySQL 上的独立账号，覆盖两租户需求库、工作项库、重复迁移和错误模块拒绝；并单独检查环境变量绑定。尚未在真实部署环境执行。
