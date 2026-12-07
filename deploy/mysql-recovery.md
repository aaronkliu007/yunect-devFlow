# DevFlow MySQL 备份与恢复（当前共享库模式）

本流程将一个 MySQL 数据库恢复到事先创建的**专用空库**，并可将本地附件目录恢复到专用空目录，不覆盖现有数据。不包含身份服务、部署配置或密钥，也不支持按租户或模块单独恢复。数据库脚本需要 Bash、MySQL 8 客户端、`gzip`、`sha256sum`、`awk` 和 `mktemp`；附件脚本需要 Python 3。两个备份输出均要求文件系统支持硬链接。

## 准备

1. 确认目标环境和数据库，备份、恢复账号及文件目录均由管理员独立配置。使用仅对相关人员可读的 MySQL 客户端配置文件，例如 `chmod 600 /secure/devflow-mysql.cnf`。配置文件通过 MySQL 的 `--defaults-extra-file` 读取，避免把密码写入命令参数、仓库和镜像。备份账号需能读取相关表、视图、触发器、事件和例程；恢复账号需具备在专用目标库创建对象及导入数据的权限。
2. 为保证数据库与附件的一致性，在同一维护窗口停止所有业务写入、后台任务及上传，再分别备份数据库和 `devflow.attachments.local-root` 对应的实际持久化存储。`--single-transaction` 对 InnoDB 提供事务快照，但不能替代附件快照、非事务表保护或阻止并发 DDL。记录软件版本、迁移版本、附件存储位置及备份时间，并将备份加密保存到受控位置。
3. 本流程生成 `.sql.gz` 和同名 `.sha256` 文件；两者必须一起保存。校验和只能发现意外损坏，不证明备份来源可信。只恢复来自可信渠道的备份；数据库导出可能包含视图、事件、触发器和例程及其 `DEFINER`，恢复环境应核对兼容性和账号权限。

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
