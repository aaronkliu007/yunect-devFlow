# DevFlow 独立开发验证包

本包由本地源码构建，前端启用本地登录；不包含数据库、账号、凭据或 msgFlow。
`manifest.json` 列出产物的 SHA-256 和构建时 Git 状态。生成前对已跟踪与未忽略的源码、Git HEAD 和暂存区进行前后比对；该检查不覆盖被忽略的依赖、生成文件或期间修改后恢复的内容。
使用 `python verify-validation-bundle.py` 核对清单中的文件；校验不检查额外文件，也不能验证清单来源或防止清单与文件一起被篡改。
此包仅用于开发验证；构建跳过后端测试，未验证真实部署，pilot/prod 启动保护仍生效。
数据库迁移与隔离配置见 `docs/database-migration.md`，备份恢复见 `deploy/mysql-recovery.md`；HTTPS 和实际环境仍须另行准备和验收。
在本目录可分别使用 `docker build -f deploy/backend.Dockerfile .` 和 `docker build -f deploy/frontend.Dockerfile .` 构建镜像。
本地一次性验证可执行 `docker compose -p devflow-validation -f deploy/compose.validation.yml up -d --build`，并通过 `docker compose -p devflow-validation -f deploy/compose.validation.yml logs -f devflow-api` 等待迁移完成。
在交互式终端依次执行 `docker compose -p devflow-validation -f deploy/compose.validation.yml exec devflow-api java -jar /app/devflow.jar --devflow-bootstrap-account` 和同一命令末尾改为 `--devflow-bootstrap-tenant`，按提示创建账号与租户；使用 `docker compose -p devflow-validation -f deploy/compose.validation.yml port web 8080` 查询本机访问端口。
使用 `docker compose -p devflow-validation -f deploy/compose.validation.yml down` 停止本次验证，临时数据库数据会消失。该配置含固定测试密码，仅绑定本机端口，禁止用于真实数据。

## 推荐：一条命令安装持久化联调环境

在使用常规 rootful Docker（未启用用户命名空间映射）和 Compose 的 Linux 主机上，进入可信验证包的解包目录，执行：

```sh
sudo python3 deploy/install-isolated.py --tenant team-a
```

需要 Python 3.9 或更新版本和可用的基础镜像。首次执行会创建独立数据库卷，迁移项目、需求、工作项、测试、版本发布、工时、个人工作台和附件模块，并通过终端提示创建账号和租户。按提示输入相同租户标识。默认网关地址为 `http://127.0.0.1:18080`，远程访问可使用 SSH 转发。首装可用 `--port` 指定其他端口。

安装状态、数据库凭据和附件位于 `/var/lib/devflow-isolated`，数据库存放在该实例专属的 Docker 外部卷。安装中断后可使用同一目录再次执行原命令；脚本复用原凭据并检查已完成的初始化步骤。升级已有数据前请先备份。默认仅本机可访问，供持久化联调。数据库及附件的备份恢复见 `deploy/mysql-recovery.md`。后文保留临时体验入口及各阶段手动操作说明。

### 给团队提供 HTTPS 访问

已装好上面的持久化实例后，可在同一台 Linux 服务器的 Nginx 上添加一个独立站点。将团队域名解析到服务器，准备该域名的完整证书链和私钥，并让员工电脑信任签发机构。管理员须有宿主机 Nginx 配置权限，以下示例适用于已加载 `/etc/nginx/conf.d/*.conf` 的系统。

1. 将包内 `deploy/nginx.team-https.conf` 复制到一个尚未使用的站点配置文件（例如 `/etc/nginx/conf.d/devflow.conf`）。把 `devflow.example.com` 和两处证书路径换成实际值。如果安装时改过端口，也将 `proxy_pass` 中的 18080 换成安装端口。
2. 在宿主机执行 `sudo nginx -t && sudo systemctl reload nginx`。从员工网络放通此站点的 TCP 443，保留 DevFlow 网关的回环绑定。使用独立域名的根路径访问；如果只进行本机验证，仍可使用原 SSH 转发。
3. 从员工电脑访问 `https://你的域名/`，使用 DevFlow 本地账号登录。在个人工作台打开已分派任务并接手，刷新后核对负责人和计划完成日期。未获项目授权的其他成员应只看到自己的可见范围。

### 升级已有的持久化实例

将新版解压到独立目录，并保留旧包。在维护窗口暂停外部写库和附件导入，保持原实例运行。在新版解包目录执行下面的命令。恢复点名称请固定下来以便中断后重试。

```sh
sudo install -d -m 0700 /var/backups/devflow
sudo python3 deploy/install-isolated.py upgrade --output /var/backups/devflow/before-upgrade-001
```

自定义安装目录需追加原来的 `--state /绝对路径`。升级复用原租户、端口、数据库卷及附件目录。命令会停止 API 写入、创建并校验全库和附件恢复点、迁移并更新容器，最后等待 API 就绪。完成后用原账号登录，核对一个已有任务并下载其附件。

若备份失败，命令会尝试重新启动原 API。若恢复点已校验并进入升级阶段，遇错后请先执行 `status`，排除故障后用**同一新版安装包、同一状态目录和同一恢复点路径**重试原命令。需要回退时，在原版本解包目录使用下文的 `restore` 命令将升级前恢复点还原到新实例并验证后切换；恢复点格式须受原版本支持。

### 日常启停与状态

在原解包目录执行。使用自定义安装目录的实例需在命令后加上原来的 `--state /绝对路径`。

```sh
sudo python3 deploy/install-isolated.py status
sudo python3 deploy/install-isolated.py stop
sudo python3 deploy/install-isolated.py start
```

`status` 列出该实例的数据库、共享网络容器、网关、API 及端口。`stop` 保留容器、数据库卷和附件。`start` 启动已有容器并等待 API 就绪。各常驻服务使用 `unless-stopped` 重启策略；请确保 Docker 服务已配置为随 Linux 启动。手动停用的实例用上述 `start` 命令恢复。

### 手工备份持久化实例

在维护窗口执行。实例须已启动，管理员先暂停直接写库、外部导入及数据库结构变更。输出目录的父目录须已存在，并有足够空间存放全部业务库和附件。以下示例将恢复点放在服务器的 `/var/backups` 下。

```sh
sudo install -d -m 0700 /var/backups/devflow
sudo python3 deploy/install-isolated.py backup --output "/var/backups/devflow/point-$(date +%Y%m%d-%H%M%S)"
```

命令从运行实例读取库清单，核对 MySQL 身份、数据库范围和附件挂载，然后暂停 API 写入。导出结束后自动启动 API，等待健康检查通过并校验恢复点。服务中断期间请勿操作页面。若服务器断电或进程被强制结束，使用 `status` 核对实例，用 `start` 恢复服务，重新备份到新目录。

恢复点包含数据库内容和本地附件。另行受控保存安装包和安装配置（含凭据），并将备份复制至独立存储。

### 将恢复点还原到新的持久化实例

在解包目录执行下面这条命令，把 `point-001` 换成实际的可信恢复点目录。目标安装目录必须尚未存在；同机演练时选用空闲端口，以便两个实例同时核对。

```sh
sudo python3 deploy/install-isolated.py restore --from /var/backups/devflow/point-001 --state /var/lib/devflow-restored --port 18081
```

命令从恢复点识别租户，校验数据库和附件，在新的 Docker 卷中创建数据库及独立凭据，导入数据，设置附件属主并启动网关。该入口适用于本安装器生成的单租户八模块分库恢复点。使用恢复前的本地账号登录新的回环地址 `http://127.0.0.1:18081`，核对项目、工时、附件下载和上传。后续启停与备份请带上同一个 `--state /var/lib/devflow-restored`。

导入中断后，保留失败实例，可用 `stop --state /var/lib/devflow-restored` 停止其服务，排查后指定新的安装目录重试。如果导入已完成而端口占用导致启动失败，释放所选端口后执行 `sudo python3 deploy/install-isolated.py --state /var/lib/devflow-restored` 继续安装。其他库布局或手工映射请参见包内 `deploy/mysql-recovery.md`。

## 在 Linux 服务器上运行验证包

服务器需要 Docker Engine、Docker Compose v2、Python 3 和 curl。解包后进入含 `manifest.json` 的目录，在交互式终端执行：

```sh
sh deploy/linux-validation.sh start
sh deploy/linux-validation.sh init
```

首次启动会构建两个应用镜像，可能需要从镜像仓库下载基础镜像。`start` 检查包内文件，并检查网关端口并等待后端健康接口就绪。再次进入同一实例时只需运行 `sh deploy/linux-validation.sh address` 查询端口。首次初始化分两步创建本地账号和租户。如果账号成功但租户初始化中断，单独运行本文上方的租户命令即可。

网关只监听服务器回环地址。在自己的电脑上运行以下命令，将 `端口` 替换成启动输出的端口号：

```sh
ssh -N -L 18080:127.0.0.1:端口 用户名@服务器
```

保持 SSH 窗口打开，在本机浏览器访问 `http://127.0.0.1:18080`。服务器执行 `sh deploy/linux-validation.sh logs` 可查看启动日志。此实例仅供临时验证，数据库容器停止即丢失数据。

## Linux 上准备持久化分库环境

包内 `deploy/compose.isolated-db.yml` 单独管理持久化 MySQL 和控制库迁移。以下命令在解包目录执行。与临时验证包使用不同的 Compose 项目名。数据库没有宿主机端口，数据保存在运维预先创建的专用外部卷；重建数据库容器会复用此卷。业务库、附件和 Web 服务按后续步骤配置，当前仍处于试点准备阶段。

先为一个**全新部署**准备两份受控文件。第一份只含 MySQL 初始 root 密码；第二份为 UTF-8 Spring 配置，例如：

```properties
devflow.data-isolation.mode=tenant-module
devflow.modules.personal-workbench.enabled=true
devflow.modules.capacity.enabled=true
spring.datasource.url=jdbc:mysql://db:3306/devflowcontrol
spring.datasource.username=dfcontrolmigration
spring.datasource.password=<控制库迁移账号密码>
```

按实际启用模块配置个人工作台与容量开关。迁移账号只用于维护任务。将两份文件放在受限目录，允许 MySQL 容器的 mysql 用户读取第一份，允许迁移容器 UID 10001 读取第二份。采用文件绑定的 Compose 环境需在宿主机设置相应权限。示例环境变量只填写路径和卷名：

```sh
export DEVFLOW_MYSQL_ROOT_FILE=/etc/devflow/secrets/mysql-root
export DEVFLOW_CONTROL_MIGRATION_FILE=/etc/devflow/secrets/control-migration.properties
export DEVFLOW_MYSQL_VOLUME=devflow-isolated-mysql
docker volume create "$DEVFLOW_MYSQL_VOLUME"
dfdb() { docker compose -p devflow-isolated -f deploy/compose.isolated-db.yml "$@"; }
dfdb up -d --wait db
dfdb exec db mysql -uroot -p
```

首次在上述 MySQL 会话内创建专用控制库和迁移账号。将示例密码替换为配置中的值：

```sql
CREATE DATABASE devflowcontrol CHARACTER SET utf8mb4;
CREATE USER 'dfcontrolmigration'@'%' IDENTIFIED BY '<控制库迁移账号密码>';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, INDEX, REFERENCES
ON devflowcontrol.* TO 'dfcontrolmigration'@'%';
```

退出 MySQL 会话后运行：

```sh
dfdb run --rm --build migrate-control
```

成功退出后，控制库已具备租户、本地账号和所启用模块的全局表。业务库初始化、应用运行账号和租户开通见 `docs/database-migration.md`。已有部署升级前须备份并核实目标卷、数据库和账号，复用原配置；MySQL 初始化密码文件只在空卷首次启动时设置密码。

### 创建租户业务库并迁移

以下示例为租户 `team-a` 创建项目、工作项、个人工作台和附件四个独立库。每个启用的租户模块都需配置一份资源；可重复指定 `--tenant`、`--module`。在解包目录及上节相同的 shell 中执行。将输出放在受保护且可写的目录，避免进入源码、镜像构建目录或版本控制。

```sh
secret_dir=/etc/devflow/secrets/team-a-initial
python3 deploy/generate-isolation-config.py --tenant team-a --module project --module work-item --module personal-workbench --module attachments \
  --jdbc-template 'jdbc:mysql://db:3306/{database}' --prepare-directory "$secret_dir"
export DEVFLOW_MODULE_MIGRATION_FILE="$secret_dir/modules-migration.properties"
dfmodules() { docker compose -p devflow-isolated -f deploy/compose.isolated-db.yml -f deploy/compose.module-migration.yml "$@"; }
```

生成器为每个库创建独立的迁移账号和运行账号，并把随机密码写入受限文件。SQL 中的库名由租户和模块标识派生，可通过 SQL 注释核对归属。目录已存在时会拒绝覆盖。首次在新库执行授权，再用维护容器迁移：

```sh
dfdb exec -T db sh -c 'MYSQL_PWD="$(cat /run/secrets/mysql_root)" exec mysql -uroot' < "$secret_dir/provision.sql"
# 仅给维护容器用户读取迁移配置的权限；按宿主机 UID 映射调整
setfacl -m u:10001:r "$DEVFLOW_MODULE_MIGRATION_FILE"
dfmodules run --rm --build migrate-modules
```

建库授权只执行一次。若中途失败，保留原凭据并核对已完成的 SQL 后继续；重复生成密码会使现有账号与配置失配。迁移作业可重复执行，并会在迁移前核对迁移账号与运行账号连接的目标库。业务进程仅需 `modules-runtime.properties` 及单独的控制库运行配置。将凭据纳入受控备份，`provision.sql` 和迁移配置仅供维护人员使用。此步骤完成后还需开通租户、部署应用及附件存储，并按实际启用模块验证业务流程。

### 启动持久化 Web 联调环境

使用上两节同一开发数据库和已迁移的四个模块。以下默认只启用项目、工作项、个人工作台和附件；其他业务模块需增加对应资源并在控制库运行配置中启用。此入口面向本机或 SSH 隧道验证，保留 `isolation-dev` 回环绑定及试点启动保护。

先在 MySQL 管理会话中为控制库单独创建运行账号：

```sql
CREATE USER 'dfcontrolruntime'@'%' IDENTIFIED BY '<新的运行账号密码>';
GRANT SELECT, INSERT, UPDATE, DELETE ON devflowcontrol.* TO 'dfcontrolruntime'@'%';
```

新建受限文件 `/etc/devflow/secrets/control-runtime.properties`，填写以下内容并替换密码：

```properties
spring.datasource.url=jdbc:mysql://db:3306/devflowcontrol
spring.datasource.username=dfcontrolruntime
spring.datasource.password=<新的运行账号密码>
```

在解包目录使用上节的环境变量，再执行：

```sh
export DEVFLOW_CONTROL_RUNTIME_FILE=/etc/devflow/secrets/control-runtime.properties
export DEVFLOW_MODULE_RUNTIME_FILE="$secret_dir/modules-runtime.properties"
export DEVFLOW_ATTACHMENTS_DIR=/var/lib/devflow/attachments
# 首次安装时准备专用目录。使用 UID 映射的 Docker 应按实际宿主机 UID 调整。
install -d -m 0700 -o 10001 -g 10001 "$DEVFLOW_ATTACHMENTS_DIR"
chmod 0600 "$DEVFLOW_CONTROL_RUNTIME_FILE"
setfacl -m u:10001:r "$DEVFLOW_CONTROL_RUNTIME_FILE" "$DEVFLOW_MODULE_RUNTIME_FILE"
dfweb() { docker compose -p devflow-isolated -f deploy/compose.isolated-db.yml -f deploy/compose.isolated-web.yml "$@"; }
dfweb up -d --build
```

首次部署时，在交互式终端创建本地账号，再将其设为该租户的管理员。租户标识需使用生成业务库时指定的 `team-a`：

```sh
dfweb exec devflow-api java -jar /app/devflow.jar --devflow-bootstrap-account
dfweb exec devflow-api java -jar /app/devflow.jar --devflow-bootstrap-tenant
dfweb restart devflow-api
```

等待 `dfweb exec -T web wget -qO- http://127.0.0.1:8081/actuator/health` 返回 `UP`，在服务器本地访问 `http://127.0.0.1:18080`。从个人电脑访问时可执行 `ssh -N -L 18080:127.0.0.1:18080 用户名@服务器`。若端口占用，在启动前设置 `DEVFLOW_WEB_PORT` 并调整转发目标。gateway-net 持有共享网络，Nginx 和 API 各自在该网络中运行，API 仅监听回环，宿主机仅发布网关端口。

再次启动使用相同的外部数据库卷、附件目录和运行配置，并执行 `dfweb up -d`。容器重建不会重新初始化租户。备份时需同时涵盖数据库和附件目录，并单独保管凭据，操作见 `deploy/mysql-recovery.md`。
