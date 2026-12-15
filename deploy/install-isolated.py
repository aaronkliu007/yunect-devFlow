#!/usr/bin/env python3
"""Install an isolated, loopback-only DevFlow rehearsal on a rootful Linux Docker host."""
import argparse
from contextlib import contextmanager
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import tempfile
import time
import uuid

BUNDLE = Path(__file__).resolve().parents[1]
MODULES = ('project', 'personal-workbench', 'work-item', 'attachments', 'requirement',
           'test-management', 'release', 'time')
FILES = ('compose.isolated-db.yml', 'compose.module-migration.yml', 'compose.isolated-web.yml')
LABEL = 'com.yunect.devflow.installation'


def run(args, **options):
    return subprocess.run(args, check=True, **options)


def prepare(state, tenant, port, restoring=False):
    if state.exists():
        metadata = json.loads((state / 'install.json').read_text())
        if tenant is not None and metadata['tenant'] != tenant or port is not None and metadata['port'] != port:
            raise ValueError('该目录已有安装配置，请沿用原租户标识及端口')
        return metadata
    tenant = tenant or 'team-a'
    metadata = dict(tenant=tenant, port=port or 18080, instance=uuid.uuid4().hex)
    with tempfile.TemporaryDirectory(dir=state.parent) as scratch:
        stage = Path(scratch) / 'installation'
        stage.mkdir(mode=0o700)
        args = [sys.executable, BUNDLE / 'deploy/generate-isolation-config.py', '--tenant', tenant,
                '--jdbc-template', 'jdbc:mysql://db:3306/{database}', '--prepare-directory', stage / 'modules']
        for module in MODULES:
            args.extend(('--module', module))
        run(args)
        # Files are bound individually into non-root containers; host parent stays root-only.
        root_password = stage / 'mysql-root'
        root_password.write_text(secrets.token_hex(32) + '\n')
        root_password.chmod(0o444)
        grants = ['CREATE DATABASE IF NOT EXISTS devflowcontrol CHARACTER SET utf8mb4;']
        for role in ('migration', 'runtime'):
            pw = secrets.token_hex(32)
            account = 'dfcontrol' + role
            config = stage / ('control-' + role + '.properties')
            config.write_text('spring.datasource.url=jdbc:mysql://db:3306/devflowcontrol\n'
                              f'spring.datasource.username={account}\nspring.datasource.password={pw}\n'
                              'devflow.data-isolation.mode=tenant-module\n'
                              'devflow.modules.personal-workbench.enabled=true\n'
                              'devflow.modules.requirement.enabled=true\ndevflow.requirement.api.enabled=true\n'
                              'devflow.modules.test-management.enabled=true\ndevflow.modules.release.enabled=true\n'
                              'devflow.modules.time.enabled=true\n')
            config.chmod(0o444)
            rights = 'SELECT, INSERT, UPDATE, DELETE'
            if role == 'migration':
                rights += ', CREATE, ALTER, DROP, INDEX, REFERENCES'
            grants.extend([f"CREATE USER IF NOT EXISTS '{account}'@'%' IDENTIFIED BY '{pw}';",
                           f"GRANT {rights} ON devflowcontrol.* TO '{account}'@'%';"])
        (stage / 'control.sql').write_text('\n'.join(grants) + '\n')
        for config in (stage / 'modules').glob('*.properties'):
            config.chmod(0o444)
        attachments = stage / 'attachments'
        attachments.mkdir(mode=0o700)
        os.chown(attachments, 10001, 10001)
        (stage / 'install.json').write_text(json.dumps(metadata))
        if restoring:
            (stage / 'restore-incomplete').touch()
        stage.rename(state)
    return metadata


def compose_options(state, metadata):
    instance = metadata['instance']
    project = 'devflow-' + instance
    volume = project + '-mysql'
    env = dict(os.environ, DEVFLOW_MYSQL_ROOT_FILE=str(state/'mysql-root'), DEVFLOW_MYSQL_VOLUME=volume,
               DEVFLOW_WEB_PORT=str(metadata['port']), DEVFLOW_CONTROL_MIGRATION_FILE=str(state/'control-migration.properties'),
               DEVFLOW_CONTROL_RUNTIME_FILE=str(state/'control-runtime.properties'), DEVFLOW_ATTACHMENTS_DIR=str(state/'attachments'),
               DEVFLOW_MODULE_MIGRATION_FILE=str(state/'modules/modules-migration.properties'),
               DEVFLOW_MODULE_RUNTIME_FILE=str(state/'modules/modules-runtime.properties'))
    cmd = ['docker', 'compose', '-p', project]
    for file in FILES:
        cmd.extend(['-f', str(BUNDLE / 'deploy' / file)])
    return cmd, env


def wait_for_api(cmd, env):
    for _ in range(90):
        result = subprocess.run(cmd+['exec','-T','web','wget','-q','-T','3','-O','-','http://127.0.0.1:8081/actuator/health'],
                                env=env,capture_output=True)
        if result.returncode == 0 and json.loads(result.stdout).get('status') == 'UP':
            return
        time.sleep(2)
    raise RuntimeError('应用就绪超时，请检查 API 容器日志')


def manage(action, state, metadata):
    cmd, env = compose_options(state, metadata)
    services = ('db', 'gateway-net', 'web', 'devflow-api')
    if action == 'status':
        run(cmd + ['ps', '--all', *services], env=env)
        return
    if action == 'stop':
        # Finish application shutdown before closing its database connections.
        for service in reversed(services):
            run(cmd + ['stop', service], env=env)
        return
    for service in services:
        if not run(cmd + ['ps', '--all', '--quiet', service], env=env, capture_output=True).stdout.strip():
            raise ValueError(f'缺少 {service} 容器，请在原安装目录重新执行安装命令')
    run(cmd + ['start', '--wait', '--wait-timeout', '180', 'db'], env=env)
    run(cmd + ['start', 'gateway-net'], env=env)
    run(cmd + ['start', 'web'], env=env)
    run(cmd + ['start', 'devflow-api'], env=env)
    wait_for_api(cmd, env)
    print(f"DevFlow 已就绪 http://127.0.0.1:{metadata['port']}")


@contextmanager
def mysql_client_file(db):
    config = '/dev/shm/devflow-client-' + uuid.uuid4().hex + '.cnf'
    try:
        run(['docker', 'exec', db, 'sh', '-ec',
             'umask 077; { printf "[client]\\nuser=root\\npassword="; cat /run/secrets/mysql_root; } > "$1"',
             'devflow', config])
        yield config
    finally:
        run(['docker', 'exec', db, 'rm', '-f', config])


def backup(state, metadata, destination, *, before_restart=None):
    import isolated_restore_point as points

    parent = destination.parent.resolve(strict=True)
    destination = parent / destination.name
    if os.path.lexists(destination) or destination.is_relative_to(state) or destination.is_relative_to(BUNDLE):
        raise ValueError('请指定安装目录和解包目录之外的全新恢复点目录')
    cmd, env = compose_options(state, metadata)

    def running(service):
        ids = run(cmd + ['ps', '--status', 'running', '-q', service], env=env,
                  capture_output=True, text=True).stdout.split()
        if len(ids) != 1:
            raise ValueError(f'备份需要已运行的 {service} 服务')
        return ids[0]

    api = running('devflow-api')
    db = running('db')
    running('web')
    running('gateway-net')
    attachments = state / 'attachments'
    mounts = json.loads(run(['docker', 'inspect', '--format', '{{json .Mounts}}', api],
                            capture_output=True, text=True).stdout)
    if not any(m['Type'] == 'bind' and m['Source'] == str(attachments)
               and m['Destination'] == '/var/lib/devflow/attachments' for m in mounts):
        raise ValueError('当前实例的附件挂载路径与安装目录不一致')

    inventory_file = '/tmp/devflow-inventory-' + uuid.uuid4().hex + '.json'
    try:
        run(['docker', 'exec', '-e', 'DEVFLOW_BACKUP_INVENTORY_PATH=' + inventory_file,
             api, 'java', '-jar', '/app/devflow.jar', '--devflow-backup-inventory'])
        inventory = json.loads(run(['docker', 'exec', api, 'cat', inventory_file], capture_output=True).stdout)
    finally:
        run(['docker', 'exec', api, 'rm', '-f', inventory_file])
    if inventory['serverUuid'] != (state / 'mysql.uuid').read_text().strip():
        raise ValueError('备份库清单与本次安装的 MySQL 实例不一致')
    with mysql_client_file(db) as config:
        visible = run(['docker', 'exec', db, 'mysql', '--defaults-extra-file=' + config,
                       '-NB', '-e', 'SHOW DATABASES'], capture_output=True, text=True).stdout.splitlines()
        databases = set(visible) - {'information_schema', 'mysql', 'performance_schema', 'sys'}
        if databases != {entry['database'] for entry in inventory['databases']}:
            raise ValueError('实例中存在与应用清单不一致的业务库，请核对后再备份')

        # Keep the dedicated MySQL running and quiesce the only application writer.
        try:
            run(cmd + ['stop', 'devflow-api'], env=env)
            stopped = run(['docker', 'inspect', '--format', '{{.State.Status}} {{.State.ExitCode}}', api],
                          capture_output=True, text=True).stdout.strip()
            if stopped not in ('exited 0', 'exited 143'):
                raise RuntimeError('API 未正常停止，无法创建一致恢复点')
            points.backup(db, config, inventory, attachments, destination)
            points.verify(destination)
            if before_restart is not None:
                before_restart()
        finally:
            if not (state / 'upgrade-incomplete.json').exists():
                run(cmd + ['start', 'devflow-api'], env=env)
                wait_for_api(cmd, env)
    print(f"恢复点已校验：{destination}，共 {len(databases)} 个数据库及本地附件。")


def upgrade(state, metadata, destination):
    # The marker is published only after the recovery point has passed verification,
    # while the original API is still stopped.
    import isolated_restore_point as points

    marker = state / 'upgrade-incomplete.json'
    destination = destination.parent.resolve(strict=True) / destination.name
    recovery_manifest = destination / 'manifest.json'
    receipt = {
        'manifest': hashlib.sha256((BUNDLE / 'manifest.json').read_bytes()).hexdigest(),
        'recoveryPoint': str(destination),
    }
    if marker.exists():
        saved = json.loads(marker.read_text())
        expected_digest = saved.pop('recoveryManifest', None)
        if saved != receipt:
            raise ValueError('升级未完成，请使用原升级包和同一恢复点继续')
        points.verify(destination)
        if hashlib.sha256(recovery_manifest.read_bytes()).hexdigest() != expected_digest:
            raise ValueError('恢复点已变化，请核对原恢复点后继续')
    else:
        def record_recovery_point():
            temp = marker.with_suffix('.tmp')
            receipt['recoveryManifest'] = hashlib.sha256(recovery_manifest.read_bytes()).hexdigest()
            temp.write_text(json.dumps(receipt))
            temp.replace(marker)

        backup(state, metadata, destination, before_restart=record_recovery_point)
    install(state, metadata)
    marker.unlink()


def restore_new(state, point, tenant, port):
    import isolated_restore_point as points

    if os.path.lexists(state) or state.is_relative_to(point.resolve(strict=True)):
        raise ValueError('请选择恢复点之外尚不存在的目标安装目录')
    manifest = points.verify(point)
    mapping = [{key: row[key] for key in ('name', 'database', 'tenant')} for row in manifest['databases']]
    tenants = {row['tenant'] for row in mapping if row['tenant'] is not None}
    if len(tenants) != 1 or tenant is not None and tenant not in tenants:
        raise ValueError('恢复点必须属于一个与目标一致的租户')
    tenant = tenants.pop()
    metadata = prepare(state, tenant, port, restoring=True)
    schemas = re.findall(r'^CREATE DATABASE ([a-z0-9]+) CHARACTER SET', (state/'modules/provision.sql').read_text(), re.M)
    expected = {('control', 'devflowcontrol', None)}
    for schema in schemas:
        name = 'db_' + hashlib.sha256((tenant + '\0' + schema).encode()).hexdigest()[:32]
        expected.add((name, schema, tenant))
    if {(r['name'], r['database'], r['tenant']) for r in mapping} != expected:
        raise ValueError('恢复点库清单与持久化安装配置不一致，请核对安装包和恢复点版本')
    install(state, metadata, (point, mapping))


def install(state, metadata, recovery=None):
    instance = metadata['instance']
    project = 'devflow-' + instance
    volume = project + '-mysql'
    cmd, env = compose_options(state, metadata)

    def compose(*args, **options):
        return run(cmd + list(args), env=env, **options)

    def sql(statement):
        # Avoid echoing SQL containing generated passwords even if the client fails.
        result = subprocess.run(cmd + ['exec', '-T', 'db', 'sh', '-c',
                                'MYSQL_PWD="$(cat /run/secrets/mysql_root)" exec mysql -uroot -NB'],
                                input=statement.encode(), env=env, capture_output=True)
        if result.returncode:
            code = re.search(rb'ERROR (\d+)', result.stderr)
            raise RuntimeError('控制库初始化或状态查询失败，MySQL 错误码 ' + (code[1].decode() if code else '未知'))
        return result.stdout.decode().strip()

    marker = state / 'mysql.uuid'
    existing = run(['docker', 'volume', 'ls', '--format', '{{.Name}}'], capture_output=True, text=True).stdout.splitlines()
    if recovery and volume in existing:
        raise ValueError('恢复需要全新的专用数据卷')
    if volume not in existing:
        if marker.exists():
            raise ValueError('原数据库卷缺失，请检查 Docker 主机并恢复原卷')
        run(['docker', 'volume', 'create', '--label', LABEL+'='+instance, volume])
    labels = json.loads(run(['docker','volume','inspect',volume], capture_output=True,text=True).stdout)[0]['Labels']
    if not labels or labels.get(LABEL) != instance:
        raise ValueError('数据库卷与安装记录不匹配')
    compose('up','-d','--wait','db')
    server = sql('SELECT @@server_uuid;')
    uuid.UUID(server)
    if marker.exists() and marker.read_text() != server:
        raise ValueError('MySQL 实例与安装记录不匹配')
    if not marker.exists():
        marker.write_text(server)
    if not (state/'provisioned').exists():
        modules_sql = (state/'modules/provision.sql').read_text()
        # Only replay on this installation's own volume, using the same stored passwords.
        modules_sql = modules_sql.replace('CREATE DATABASE ', 'CREATE DATABASE IF NOT EXISTS ').replace('CREATE USER ', 'CREATE USER IF NOT EXISTS ')
        sql((state/'control.sql').read_text() + modules_sql)
        (state/'provisioned').touch()
    if recovery:
        import isolated_restore_point as points

        point, mapping = recovery
        db = compose('ps', '-q', 'db', capture_output=True, text=True).stdout.strip()
        for row in mapping:
            sql(f"GRANT CREATE, CREATE ROUTINE, EVENT ON `{row['database']}`.* TO 'root'@'localhost';")
        attachments = state/'attachments'
        with mysql_client_file(db) as config:
            points.restore(db, config, mapping, point, attachments)
        for path in attachments.rglob('*'):
            os.chown(path, 10001, 10001)
        if sql("SELECT COUNT(*) FROM devflowcontrol.local_accounts;") == '0' or sql(
                f"SELECT COUNT(*) FROM devflowcontrol.tenant_registry WHERE tenant_id='{metadata['tenant']}' AND status='ACTIVE';") != '1':
            raise ValueError('恢复后的控制库缺少本地账号或活动租户')
        (state/'restore-incomplete').unlink()
    compose('build', 'migrate-control', 'migrate-modules', 'devflow-api', 'web')
    # Keep existing writers offline while either schema is being migrated.
    if compose('ps', '--status', 'running', '-q', 'devflow-api', capture_output=True, text=True).stdout.strip():
        compose('stop', 'devflow-api')
    for service in ('migrate-control','migrate-modules'):
        compose('run','--rm',service)
    # Older installations publish the host port on web itself. Release that
    # binding before creating its replacement network namespace.
    old_web = compose('ps', '--quiet', 'web', capture_output=True, text=True).stdout.strip()
    if old_web:
        bindings = run(['docker', 'inspect', '--format', '{{json .HostConfig.PortBindings}}', old_web],
                       capture_output=True, text=True)
        if json.loads(bindings.stdout):
            compose('stop', 'devflow-api', 'web')
    compose('up','-d','web')
    tenant = metadata['tenant']
    if sql('SELECT COUNT(*) FROM devflowcontrol.local_accounts;') == '0':
        compose('run','--rm','--no-deps','devflow-api','--devflow-bootstrap-account')
    if sql('SELECT COUNT(*) FROM devflowcontrol.tenant_registry;') == '0':
        print(f'首次开通，请输入刚创建的账号；租户标识填写 {tenant}', flush=True)
        compose('run','--rm','--no-deps','devflow-api','--devflow-bootstrap-tenant')
    if sql(f"SELECT COUNT(*) FROM devflowcontrol.tenant_registry WHERE tenant_id='{tenant}' AND status='ACTIVE';") != '1':
        raise ValueError('配置的租户尚未启用')
    compose('up','-d','devflow-api')
    wait_for_api(cmd, env)
    print(f"DevFlow 已就绪 http://127.0.0.1:{metadata['port']}  安装目录 {state}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', nargs='?', default='install', choices=('install', 'upgrade', 'start', 'stop', 'status', 'backup', 'restore'))
    parser.add_argument('--from', dest='point', type=Path, help='从指定恢复点还原到新的实例')
    parser.add_argument('--output', type=Path, help='新的备份恢复点目录')
    parser.add_argument('--state', type=Path, default=Path('/var/lib/devflow-isolated'))
    parser.add_argument('--tenant')
    parser.add_argument('--port', type=int)
    args = parser.parse_args()
    if (args.action in ('backup', 'upgrade')) != (args.output is not None):
        parser.error('backup 和 upgrade 必须指定 --output 恢复点目录')
    if (args.action == 'restore') != (args.point is not None):
        parser.error('restore 操作必须指定 --from，仅 restore 支持此参数')
    state = args.state.absolute()
    if os.geteuid() != 0 or sys.platform != 'linux':
        parser.error('需要在 Linux Docker 主机用 root 执行')
    if args.port is not None and not 1 <= args.port <= 65535:
        parser.error('端口须为 1 至 65535')
    if state.resolve() != state or state.is_relative_to(BUNDLE) or not state.parent.is_dir():
        parser.error('安装目录应位于解包目录之外，其父目录须存在，路径不能含符号链接')
    os.umask(0o077)
    run([sys.executable, BUNDLE/'verify-validation-bundle.py'])
    if state.parent.stat().st_uid != 0 or state.parent.stat().st_mode & 0o022:
        parser.error('安装目录的父目录须由 root 拥有且仅 root 可写')
    if state.exists() and (state.stat().st_uid != 0 or state.stat().st_mode & 0o077):
        parser.error('已有安装目录须由 root 独占')
    with (state.parent/('.'+state.name+'.install.lock')).open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        if args.action == 'restore':
            restore_new(state, args.point, args.tenant, args.port)
            return
        if (state/'upgrade-incomplete.json').exists() and args.action not in ('upgrade', 'status', 'stop'):
            raise ValueError('升级未完成，请重试原 upgrade 命令或将升级前恢复点还原到新实例')
        if (state/'restore-incomplete').exists() and args.action not in ('status', 'stop'):
            raise ValueError('目标实例恢复未完成，请保留现场并选择全新目录重新恢复')
        if args.action != 'install' and not (state / 'install.json').is_file():
            raise ValueError('未找到已有实例，请核对 --state 安装目录')
        metadata = prepare(state,args.tenant,args.port)
        if not re.fullmatch(r'[a-z0-9][a-z0-9_-]{0,63}', metadata['tenant']):
            raise ValueError('租户标识无效')
        if args.action == 'install':
            install(state,metadata)
        elif args.action == 'upgrade':
            upgrade(state, metadata, args.output)
        elif args.action == 'backup':
            backup(state, metadata, args.output)
        else:
            manage(args.action, state, metadata)


if __name__ == '__main__':
    try:
        main()
    except (ValueError, OSError, RuntimeError, subprocess.CalledProcessError) as error:
        sys.exit(f'操作未完成：{error}')
