# DevFlow MySQL 备份与恢复（当前共享库模式）

## 本地分库恢复点（实验）

`isolated_restore_point.py` 可将**同一 Docker MySQL 实例**上的控制库、多个租户库和本地附件作为一组备份。恢复时可选择另一个 Docker MySQL 实例，各次操作仍只连接一个实例。它需要 Python 3、Docker CLI、容器内 MySQL 客户端和可硬链接的备份文件系统；不会备份账号授权、应用配置、密钥或外部对象存储。试点和生产启动保护仍然生效。

本地跨实例回归可在仓库根目录使用 Java 21 和 Docker 执行：

```powershell
mvn -pl devflow-app -am '-Dtest=TenantSharedCoreWebTest' '-Ddevflow.shared-restore-test=true' '-Ddevflow.cross-server-restore-test=true' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

该测试使用两个临时 MySQL 8.4 容器和本地账号，在目标实例手工配置模块账号和授权后验证恢复与应用读取；不会自动恢复授权，也不能代替实际环境的备份恢复演练。

如需同时用独立 JAR 验证恢复后的启动，先执行 `mvn -pl devflow-app -am -DskipTests package`，再在上述测试命令中增加 `'-Ddevflow.packaged-restore-test=true'`。该测试使用本次构建的 JAR，仍运行在本地测试环境。

在同一维护窗口先停止全部业务写入、后台任务、上传和 DDL，并由管理员核对库清单、备份权限与附件路径。同一租户的模块若使用不同数据库，必须分别列出；共用同一数据库的模块只列一次。控制库也必须列入。`tenant` 为控制库中的准确租户标识，同一租户可出现在多个不同数据库条目中；控制库的 `tenant` 为 `null`；`name` 是恢复时保持不变的逻辑标识，`database` 是该环境实际库名。命令会对照控制库登记的全部租户（包括停用租户），遗漏或多列租户时拒绝备份；此检查不能发现某租户漏列了模块数据库，也不能证明库名与租户、模块的对应关系，管理员必须逐项对照运行配置核实。下面是供特殊情况使用的人工清单示例；默认备份命令要求使用后文由应用生成的清单：

```json
[
  {"name": "control", "database": "devflow_control", "tenant": null},
  {"name": "team_a_project", "database": "devflow_team_a_project", "tenant": "team-a"},
  {"name": "team_a_work", "database": "devflow_team_a_work", "tenant": "team-a"},
  {"name": "team_b", "database": "devflow_team_b", "tenant": "team-b"}
]
```

可在运行机器使用与应用相同的配置和 profile，先生成一份不含密码的数据库清单。输出路径必须不存在；此命令只读连接数据库，不启动 Web 服务：

```sh
export DEVFLOW_BACKUP_INVENTORY_PATH=/secure/backups/source-map.json
java -jar devflow-app.jar --devflow-backup-inventory
```

命令读取 `devflow.data-isolation.resources`，核对已启用租户所需模块的配置、所有已登记租户是否至少有资源，并通过实际连接核对控制库与配置资源的 MySQL `server_uuid`；同租户共享的库只输出一次。生成清单包含 `serverUuid` 和 `databases`，备份脚本会先核对 Docker 容器的 `server_uuid`，不一致时拒绝备份。手工编写的数组格式清单不含服务器标识，不会执行该校验。`server_uuid` 相同也不能证明服务器拓扑和数据状态一致，尤其是克隆或复制环境，仍须核对实际实例。生成后还应检查停用租户的所有历史模块库、未配置的历史库，以及资源配置是否与实际运行环境一致。清单只反映生成时加载的配置，不包含附件或模块与库的完整映射，也不验证数据库备份账号权限；资源变动后须重新生成并复核。输出不会覆盖已有文件。

确需使用人工数组清单时，逐项核对后在 `backup` 后加 `--allow-unverified-map`；脚本会发出警告。此选项不检查源服务器身份或模块覆盖范围。带 `serverUuid` 的清单也没有签名，必须确认来自实际运行配置，不能仅凭格式认定覆盖完整。

容器内的 `/run/secrets/backup.cnf` 应由运维安全提供，不能把密码写在命令行或清单里。路径仅为示例：

```sh
python3 deploy/isolated_restore_point.py backup devflow-mysql /run/secrets/backup.cnf source-map.json /data/devflow/attachments /secure/backups/point-001
python3 deploy/isolated_restore_point.py verify /secure/backups/point-001
```

恢复点目录必须不存在、位于附件根目录之外；全部库和附件完成后才生成 `manifest.json`。校验值只能发现损坏，不能证明备份可信或停写已经完成；恢复时只能使用可信来源。

恢复演练时，先在隔离环境创建各个**空数据库**和独占的空附件目录。使用相同的逻辑名和租户标识编写数组格式的 `target-map.json`，库名可改为演练库名；自动生成清单可取其 `databases` 数组并修改目标库名，目标映射不携带源服务器标识。必须覆盖恢复点中的全部库且目标库不得重复。运维须确保恢复全程无其他写入：

空库预检依赖恢复账号能够看到目标库的表、存储过程和事件。对每个目标库，须由数据库管理员将 `CREATE`、`CREATE ROUTINE` 和 `EVENT` **直接授予恢复账号的库级权限**；只通过角色或全局授权获得这些权限时，当前预检会拒绝恢复。导入备份可能还需要其他权限，应由管理员根据备份内容另行配置。不要将该恢复账号用于应用运行。例如，按实际库名、账号及主机范围替换下列占位值，在 MySQL 管理会话中分别为每个目标库执行：

```sql
GRANT CREATE, CREATE ROUTINE, EVENT ON `目标空库`.* TO '恢复账号'@'主机范围';
```

预检只确认这些直接授权及账号可见的对象；仍须由管理员确保目标库专用、确实为空，并在整个恢复期间禁止其他写入。

```sh
python3 deploy/isolated_restore_point.py restore devflow-mysql /run/secrets/restore.cnf target-map.json /secure/backups/point-001 /data/devflow/restore-attachments
```

使用 Linux 持久化安装包时，API 容器以 UID/GID `10001:10001` 访问附件。若上一步使用 root 恢复，在应用接入前，把**本次新建、专用于恢复的附件目录**及其内容交给该账号。例如，沿用上述目标路径执行 `sudo chown -R 10001:10001 /data/devflow/restore-attachments`。将该目录挂载给恢复后的 API，然后用原账号下载一个恢复前的附件，核对内容，并在演练项目中新上传一个附件验证写入。

备份命令必须能列出附件根目录及每个子目录并读取文件。若出现目录读取错误，本次恢复点不可用。修复读取权限后，指定一个新的恢复点目录，重新执行整组备份和校验。

恢复到另一实例时，将上述容器名和容器内配置路径换成目标实例的值；先在目标实例创建空库和授权，按目标实际库名填写映射，并确保执行命令的机器能访问完整恢复点及目标附件目录。若需跨机器转移，须安全传输完整恢复点后重新执行 `verify`；目前仅验证了同一台机器的两个独立 MySQL 容器，跨服务器传输和实际切换尚未验收。

命令先检查全部备份文件、映射、目标库及附件目录，再逐库导入、最后恢复附件。跨库恢复不是原子操作；导入或附件恢复过程中发生错误时，命令提示目标可能已部分写入。中途失败后应排查并重新准备所有空目标，不可直接对半恢复的库重试；强制终止或进程崩溃时也应按部分恢复处理。恢复后仍须配置独立账号及权限，并验证租户、需求、任务、工时与附件；不要直接覆盖线上库或自行切换生产。

2026-12-10：使用临时 MySQL 8.4 容器验证两个数据库与附件的备份、校验和恢复，验证目标库非空时其他目标不被导入；另以模拟测试检查损坏备份及重复映射。未验证多实例、并发写入、旧数据转换或真实部署切换。

本流程将一个 MySQL 数据库恢复到事先创建的**专用空库**，并可将本地附件目录恢复到专用空目录，不覆盖现有数据。不包含身份服务、部署配置或密钥，也不支持按租户或模块单独恢复。数据库脚本需要 Bash、MySQL 8 客户端、`gzip`、`sha256sum`、`awk` 和 `mktemp`；附件脚本需要 Python 3。两个备份输出均要求文件系统支持硬链接。

单库脚本和 Docker 配套恢复点也使用上述空库权限检查，恢复账号同样需要对目标库直接授予 `CREATE`、`CREATE ROUTINE` 和 `EVENT`；权限不足时会在导入前拒绝执行。

## 准备

1. 确认目标环境和数据库，备份、恢复账号及文件目录均由管理员独立配置。使用仅对相关人员可读的 MySQL 客户端配置文件，例如 `chmod 600 /secure/devflow-mysql.cnf`。配置文件通过 MySQL 的 `--defaults-extra-file` 读取，避免把密码写入命令参数、仓库和镜像。备份账号需能读取相关表、视图、触发器、事件和例程；恢复账号需具备在专用目标库创建对象及导入数据的权限。
2. 为保证数据库与附件的一致性，在同一维护窗口停止所有业务写入、后台任务及上传，再分别备份数据库和 `devflow.attachments.local-root` 对应的实际持久化存储。`--single-transaction` 对 InnoDB 提供事务快照，但不能替代附件快照、非事务表保护或阻止并发 DDL。记录软件版本、迁移版本、附件存储位置及备份时间，并将备份加密保存到受控位置。
3. 本流程生成 `.sql.gz` 和同名 `.sha256` 文件；两者必须一起保存。 单库脚本在发布失败时会尽力清理本次创建的输出，不删除其他进程的文件；强制终止或文件系统故障仍可能留下残余文件，应检查完整性后再使用。校验和只能发现意外损坏，不证明备份来源可信。只恢复来自可信渠道的备份；数据库导出可能包含视图、事件、触发器和例程及其 `DEFINER`，恢复环境应核对兼容性和账号权限。

## Docker MySQL 配套恢复点

如果 MySQL 运行在本机 Docker 容器中，可在上述停写窗口使用配套入口，一次生成数据库、附件和清单。运行机器需要 Docker CLI、Python 3 和访问附件目录的权限；客户端配置文件必须已经安全提供到 MySQL 容器内，且容器内的 MySQL 客户端可以读取该文件。下面的容器名、配置路径、库名和目录均为示例：

```sh
python3 deploy/restore_point.py backup devflow-mysql /run/secrets/backup.cnf devflow /data/devflow/attachments /secure/backups/point-20261202
```

恢复点目录必须不存在，且不能位于附件目录内。命令完成后会生成 `manifest.json`，绑定数据库文件和附件归档的校验值；无清单的目录表示备份未完整完成。清单只记录所选文件的一致性，**不能证明备份时已经停止写入**。核对恢复点时执行：

```sh
python3 deploy/restore_point.py verify /secure/backups/point-20261202
```

恢复到已创建、由运维独占的空数据库和空附件目录。附件目标必须位于恢复点目录之外：

```sh
python3 deploy/restore_point.py restore devflow-mysql /run/secrets/restore.cnf devflow_restore_check /secure/backups/point-20261202 /data/devflow/restore-attachments
```

恢复前会检查整组文件和两个目标，随后先导入数据库再恢复附件；两者不是原子事务。中途失败时保留恢复点用于排查，并重新准备空库与空目录后再试。检查完成前不要并发修改恢复点或向目标写入。该入口目前只支持本机 Docker MySQL 与本地附件，不执行停写、权限创建、生产切换或恢复后业务验收。

## 备份

在具备上述客户端工具、能够连接 MySQL 且能访问输出目录的环境执行，路径和数据库名替换为现场实际值：

```sh
bash deploy/backup-mysql.sh /secure/devflow-mysql.cnf devflow /secure/backups/devflow-20261202.sql.gz
```

输出文件和校验文件均不得已存在；脚本不覆盖它们。若执行失败，应检查临时文件和不完整输出，确认原因后使用新的文件名重新备份。脚本不负责备份保留策略。

在同一停写窗口，用服务账号备份本地附件根目录（输出必须在附件根目录之外）：

```sh
python3 deploy/attachment_archive.py backup /data/devflow/attachments /secure/backups/attachments-20261202.tar.gz
```

该命令生成归档及 `.sha256` 文件；不接受目录中的符号链接和特殊文件。数据库备份与附件归档要作为一组保存，并记录共同的停写窗口。

## 恢复演练

1. 在隔离环境新建一个空数据库，例如 `devflow_restore_check`，并保证整个恢复期间没有其他连接向该库写入。不要对现有业务库执行恢复。准备好可写入该空库的客户端配置文件。
2. 执行：

```sh
bash deploy/restore-mysql.sh /secure/devflow-restore.cnf devflow_restore_check /secure/backups/devflow-20261202.sql.gz
```

脚本在导入前检查备份校验和、gzip 完整性及目标库是否存在且为空。该检查不是数据库锁，必须由运维确保目标库独占；校验完成后不要替换备份文件。导入过程中失败可能留下部分数据，应在隔离环境排查后重新准备一个空库，不要直接反复导入同一非空库。

3. 在隔离环境创建由运行服务账号独占的空附件目录，在相同备份时点恢复：

```sh
python3 deploy/attachment_archive.py restore /secure/backups/attachments-20261202.tar.gz /data/devflow/restore-attachments
```

归档恢复前检查校验和及路径，仅接受普通文件和目录；目标必须为空，恢复过程中不得有其他进程写入。归档或文件系统故障可能导致部分文件已写入，应重新准备空目录再试。恢复后的文件以执行命令的用户身份创建，确保应用运行用户能读取。验证迁移记录、项目成员与权限、需求、工作项、工时和附件读取，再进行业务负责人验收。切换真实环境前应另行完成恢复点、停机窗口和切换方案；不要把演练库直接覆盖线上库，也不要丢弃切换后产生的新写入。

附件归档校验会完整读取压缩流并检查 gzip 完整性，也会在写入前拒绝将同一个路径同时用作文件和父目录的结构；这些检查会在配套恢复点导入数据库前执行，大归档的校验需要相应时间。它们不能排除磁盘写入失败、目标并发变化或其他运行时故障，也不证明备份来源可信。

2026-12-02 使用临时 MySQL 8.4 和本地临时目录测试了实际核心、需求、工时及附件表与附件文件的备份和恢复，并通过附件服务读取恢复文件；还测试了非空目标、损坏文件和危险归档的拒绝。未演练并发写入时的一致性、正式身份、历史版本升级、指定租户恢复或生产切换。
