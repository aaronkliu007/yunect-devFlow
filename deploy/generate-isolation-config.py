#!/usr/bin/env python3
"""Generate non-secret tenant/module configuration for DevFlow isolation."""
import argparse
import hashlib
import os
import secrets
import shutil
from pathlib import Path
import re
import sys
from urllib.parse import parse_qsl, urlsplit

MODULES = frozenset(('project', 'work-item', 'requirement', 'test-management', 'time',
                     'release', 'weekly', 'baseline', 'capacity', 'design-artifact',
                     'attachments', 'code-reference', 'personal-workbench', 'ai-runtime'))
TENANT = re.compile(r'[a-z0-9][a-z0-9_-]{0,63}\Z')
PREFIX = re.compile(r'[a-z][a-z0-9_]{0,20}\Z')


def inventory(tenants, modules, template, schema_prefix='df_', pool_size=1, layout='module', *, provision_new=False):
    if not tenants or any(not TENANT.fullmatch(t) for t in tenants) or len(set(tenants)) != len(tenants):
        raise ValueError('租户标识无效或重复')
    if not modules or any(m not in MODULES for m in modules) or len(set(modules)) != len(modules):
        raise ValueError('模块无效或重复')
    if not PREFIX.fullmatch(schema_prefix):
        raise ValueError('数据库名称前缀无效')
    if layout not in ('module', 'tenant'):
        raise ValueError('数据库布局无效')
    if pool_size < 1 or pool_size > 10 or len(tenants) * len(modules) > 128 or len(tenants) * len(modules) * pool_size > 512:
        raise ValueError('资源数量或连接预算超限')
    if not template.startswith('jdbc:mysql://') or template.count('{database}') != 1 or any(c.isspace() or ord(c) < 32 or c in '\\#' for c in template) or any(c in '{}$' for c in template.replace('{database}', '')):
        raise ValueError('JDBC 模板格式无效')
    try:
        url = urlsplit(template[5:])
        valid_port = url.port is None or 1 <= url.port <= 65535
    except ValueError:
        raise ValueError('JDBC 模板格式无效') from None
    if not url.hostname or url.username is not None or url.password is not None or url.path != '/{database}' or url.fragment or not valid_port:
        raise ValueError('JDBC 模板必须指定服务器和 /{database}')
    if any(key.lower() in ('user', 'username') or 'password' in key.lower() for key, _ in parse_qsl(url.query, keep_blank_values=True)):
        raise ValueError('JDBC 模板不得包含账号或密码')
    pairs, schemas, variables = [], {}, set()
    for tenant in sorted(tenants):
        for module in sorted(modules):
            suffix = (tenant + '_' + module).replace('-', '_')
            schema = schema_prefix + (suffix if layout == 'module' else tenant.replace('-', '_'))
            if provision_new:
                # Use literal alphanumeric database names under both MySQL database GRANT modes.
                schema = 'df' + hashlib.sha256((tenant + '/' + module).encode()).hexdigest()[:24]
            variable = 'DF_DB_' + suffix.upper()
            if (len(schema) > 64 or (schema in schemas and (layout == 'module' or schemas[schema] != tenant))
                    or variable in variables):
                raise ValueError('生成的数据库名或环境变量重复或过长')
            schemas[schema] = tenant
            variables.add(variable)
            pairs.append((tenant, module, schema, variable))
    return pairs


def render(pairs, template, pool_size, layout):
    budget = len(pairs) * pool_size
    lines = ['# 配置模板不包含凭据；请分别设置下列账号及密码环境变量。',
             '# 各模块运行账号和迁移账号必须分别授权；先创建对应数据库。',
             '# 同租户共库时必须通过表级授权隔离各模块；此模板不创建账号或授权。' if layout == 'tenant' else '# 每个租户模块使用独立数据库。',
             'devflow.data-isolation.mode=tenant-module',
             f'devflow.data-isolation.max-connections={budget}',
             f'devflow.migration.max-connections={budget}',
             'devflow.migration.verify-runtime-targets=true', '']
    for index, (tenant, module, schema, variable) in enumerate(pairs):
        lines.append(f'# tenant={tenant} module={module} database={schema}')
        for section, role in (('devflow.data-isolation', 'RUNTIME'), ('devflow.migration', 'MIGRATION')):
            base = f'{section}.resources[{index}]'
            lines.extend((f'{base}.tenant={tenant}', f'{base}.module={module}',
                          f'{base}.url={template.replace("{database}", schema)}',
                          f'{base}.username=${{{variable}_{role}_USER}}',
                          f'{base}.password=${{{variable}_{role}_PASSWORD}}',
                          f'{base}.max-pool-size={pool_size}'))
        lines.append('')
    return '\n'.join(lines) + '\n'


def generate(tenants, modules, template, schema_prefix='df_', pool_size=1, layout='module'):
    pairs = inventory(tenants, modules, template, schema_prefix, pool_size, layout)
    return render(pairs, template, pool_size, layout)


def prepare(tenants, modules, template, directory, pool_size):
    # Validate the complete inventory before generating any credentials.
    pairs = inventory(tenants, modules, template, pool_size=pool_size, provision_new=True)
    config = render(pairs, template, pool_size, 'module')
    directory = Path(directory)
    directory.mkdir(mode=0o700, parents=False, exist_ok=False)
    try:
        sql = []
        variables = {}
        for tenant, module, database, prefix in pairs:
            sql.append(f'-- {tenant} / {module}\nCREATE DATABASE {database} CHARACTER SET utf8mb4;')
            for role in ('RUNTIME', 'MIGRATION'):
                user = ('dfr' if role == 'RUNTIME' else 'dfm') + database[2:]
                password = secrets.token_hex(32)
                variable = prefix + '_' + role
                variables[variable + '_USER'] = user
                variables[variable + '_PASSWORD'] = password
                rights = 'SELECT, INSERT, UPDATE, DELETE'
                if role == 'MIGRATION':
                    rights += ', CREATE, ALTER, DROP, INDEX, REFERENCES'
                sql.extend([f"CREATE USER '{user}'@'%' IDENTIFIED BY '{password}';",
                            f"GRANT {rights} ON {database}.* TO '{user}'@'%';"])
        for key, value in variables.items():
            config = config.replace('${' + key + '}', value)
        properties = [line for line in config.splitlines() if line.startswith('devflow.')]
        files = {'provision.sql': sql, 'modules-migration.properties': properties,
                 'modules-runtime.properties': [line for line in properties if not line.startswith('devflow.migration.')]}
        for name, lines in files.items():
            fd = os.open(directory / name, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
            with os.fdopen(fd, 'w', encoding='utf-8', newline='\n') as target:
                target.write('\n'.join(lines) + '\n')
    except BaseException:
        shutil.rmtree(directory)
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--tenant', action='append', required=True, help='租户标识，可重复')
    parser.add_argument('--module', action='append', choices=sorted(MODULES), required=True, help='模块名，可重复')
    parser.add_argument('--jdbc-template', required=True, help='例如 jdbc:mysql://db:3306/{database}?sslMode=VERIFY_IDENTITY')
    parser.add_argument('--schema-prefix', default='df_')
    parser.add_argument('--pool-size', type=int, default=1)
    parser.add_argument('--layout', choices=('module', 'tenant'), default='module', help='module：每模块独立库；tenant：同一租户的模块共库、账号仍独立')
    parser.add_argument('--output', help='写入新配置文件，已存在时拒绝覆盖；不指定则输出到标准输出')
    parser.add_argument('--prepare-directory', help='为全新独立模块库生成凭据、建库 SQL 和挂载配置；目录不得已存在')
    args = parser.parse_args()
    try:
        if args.prepare_directory:
            if args.output or args.layout != 'module' or args.schema_prefix != 'df_':
                raise ValueError('新建库仅支持独立模块库和自动生成的库名')
            prepare(args.tenant, args.module, args.jdbc_template, args.prepare_directory, args.pool_size)
            return 0
        result = generate(args.tenant, args.module, args.jdbc_template, args.schema_prefix, args.pool_size, args.layout)
        if args.output:
            with Path(args.output).open('x', encoding='utf-8', newline='\n') as target:
                target.write(result)
        else:
            print(result, end='')
    except (ValueError, OSError) as error:
        print(f'无法生成配置：{error}', file=sys.stderr)
        return 2
    return 0


if __name__ == '__main__':
    sys.exit(main())
