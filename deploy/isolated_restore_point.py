#!/usr/bin/env python3
"""Offline restore points: one Docker MySQL server per backup or restore operation."""
import datetime
import gzip
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile

import attachment_archive
from restore_point import InsufficientMetadataPrivileges, empty_database_sql, file_hash, is_empty_result, options

ATTACHMENTS = 'attachments.tar.gz'


class RestoreIncompleteError(RuntimeError):
    """A restore began writing; all target resources must be prepared again."""


class ManualMappingRequiresConfirmation(ValueError):
    """A manual list cannot verify the configured resource inventory."""


def validate_mapping(mapping):
    if not isinstance(mapping, list) or not mapping or len(mapping) > 128:
        raise ValueError('invalid database mapping')
    names, databases = set(), set()
    controls = 0
    for entry in mapping:
        if not isinstance(entry, dict) or set(entry) != {'name', 'database', 'tenant'}:
            raise ValueError('invalid database mapping')
        name, database, tenant = entry['name'], entry['database'], entry['tenant']
        if not isinstance(name, str) or not re.fullmatch(r'[a-z][a-z0-9_-]{0,63}', name):
            raise ValueError('invalid logical name')
        if not isinstance(database, str) or not re.fullmatch(r'[A-Za-z0-9_]{1,64}', database):
            raise ValueError('invalid database name')
        if name in names or database.casefold() in databases:
            raise ValueError('duplicate database mapping')
        if tenant is None:
            controls += 1
        elif not isinstance(tenant, str) or not re.fullmatch(r'[a-z0-9][a-z0-9_-]{0,63}', tenant):
            raise ValueError('invalid tenant')
        names.add(name); databases.add(database.casefold())
    if controls != 1:
        raise ValueError('exactly one control database is required')
    return names


def registered_tenants(command, client, database):
    result = subprocess.run(command + ['mysql', client, '--batch', '--skip-column-names', database,
                             '-e', 'SELECT tenant_id FROM tenant_registry ORDER BY tenant_id'],
                            capture_output=True, text=True, check=True)
    values = result.stdout.splitlines()
    if any(not re.fullmatch(r'[a-z0-9][a-z0-9_-]{0,63}', value) for value in values) or len(values) != len(set(values)):
        raise ValueError('invalid tenant registry')
    return set(values)


def server_uuid(command, client):
    result = subprocess.run(command + ['mysql', client, '--batch', '--skip-column-names',
                             '-e', 'SELECT @@server_uuid'], capture_output=True, text=True, check=True)
    value = result.stdout.strip().lower()
    if not re.fullmatch(r'[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}', value):
        raise ValueError('invalid MySQL server identity')
    return value


def dump_database(command, client, database, output):
    args = command + ['mysqldump', client, '--single-transaction', '--quick', '--skip-lock-tables',
                      '--no-tablespaces', '--set-gtid-purged=OFF', '--routines', '--events',
                      '--triggers', '--skip-add-drop-table', database]
    with tempfile.TemporaryFile() as errors, output.open('xb') as target:
        process = subprocess.Popen(args, stdout=subprocess.PIPE, stderr=errors)
        try:
            with gzip.GzipFile(fileobj=target, mode='wb') as compressed:
                shutil.copyfileobj(process.stdout, compressed, 1024 * 1024)
            if process.wait() != 0:
                raise RuntimeError('database backup failed')
        finally:
            if process.poll() is None:
                process.kill(); process.wait()
            process.stdout.close()


def backup(container, config, mapping, source, destination):
    expected_server = None
    if isinstance(mapping, dict):
        if set(mapping) != {'serverUuid', 'databases'} or not isinstance(mapping['serverUuid'], str) or not re.fullmatch(r'[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}', mapping['serverUuid']):
            raise ValueError('invalid backup inventory')
        expected_server = mapping['serverUuid'].lower()
        mapping = mapping['databases']
    validate_mapping(mapping)
    command, client = options(container, config, mapping[0]['database'])
    if expected_server is not None and server_uuid(command, client) != expected_server:
        raise ValueError('backup MySQL server does not match inventory')
    control = next(entry['database'] for entry in mapping if entry['tenant'] is None)
    if registered_tenants(command, client, control) != {entry['tenant'] for entry in mapping if entry['tenant'] is not None}:
        raise ValueError('tenant mapping does not match control registry')
    source, destination = Path(source), Path(destination)
    if source.is_symlink() or not source.is_dir():
        raise ValueError('invalid attachment root')
    root = os.path.normcase(str(source.resolve(strict=True)))
    parent = os.path.normcase(str(destination.parent.resolve(strict=True)))
    try:
        inside = os.path.commonpath([root, parent]) == root
    except ValueError:
        inside = False
    if inside:
        raise ValueError('backup must be outside attachment root')
    destination.mkdir(mode=0o700)
    databases = []
    for entry in sorted(mapping, key=lambda item: item['name']):
        filename = entry['name'] + '.sql.gz'
        path = destination / filename
        dump_database(command, client, entry['database'], path)
        with gzip.open(path, 'rb') as stream:
            while stream.read(1024 * 1024):
                pass
        databases.append({**entry, 'file': filename, 'sha256': file_hash(path)})
    attachment_archive.backup(source, destination / ATTACHMENTS)
    manifest = {'format': 3, 'created_utc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
                'databases': databases, 'attachments': {'file': ATTACHMENTS, 'sha256': file_hash(destination / ATTACHMENTS)}}
    with (destination / 'manifest.json').open('x', encoding='utf-8') as stream:
        json.dump(manifest, stream, ensure_ascii=False, sort_keys=True); stream.write('\n')


def verify(directory):
    directory = Path(directory)
    if directory.is_symlink() or not directory.is_dir() or (directory / 'manifest.json').is_symlink():
        raise ValueError('invalid restore point')
    manifest = json.loads((directory / 'manifest.json').read_text(encoding='utf-8'))
    if not isinstance(manifest, dict) or manifest.get('format') != 3 or not isinstance(manifest.get('databases'), list):
        raise ValueError('invalid restore point manifest')
    entries = manifest['databases']
    if any(not isinstance(entry, dict) or set(entry) != {'name', 'database', 'tenant', 'file', 'sha256'} for entry in entries):
        raise ValueError('invalid database manifest')
    validate_mapping([{'name': entry['name'], 'database': entry['database'], 'tenant': entry['tenant']} for entry in entries])
    for entry in entries:
        path = directory / (entry['name'] + '.sql.gz')
        if entry['file'] != path.name or path.is_symlink() or not isinstance(entry['sha256'], str) or not re.fullmatch(r'[0-9a-f]{64}', entry['sha256']) or file_hash(path) != entry['sha256']:
            raise ValueError('database integrity check failed')
        with gzip.open(path, 'rb') as stream:
            while stream.read(1024 * 1024):
                pass
    attachment = manifest.get('attachments')
    path = directory / ATTACHMENTS
    if not isinstance(attachment, dict) or set(attachment) != {'file', 'sha256'} or attachment['file'] != ATTACHMENTS or path.is_symlink() or (directory / (ATTACHMENTS + '.sha256')).is_symlink() or not isinstance(attachment['sha256'], str) or not re.fullmatch(r'[0-9a-f]{64}', attachment['sha256']) or file_hash(path) != attachment['sha256']:
        raise ValueError('attachment integrity check failed')
    with attachment_archive.verified_archive(path):
        pass
    return manifest


def database_empty(command, client, database):
    sql = empty_database_sql(database)
    result = subprocess.run(command + ['mysql', client, '--batch', '--skip-column-names', '-e', sql], capture_output=True, text=True, check=True)
    return is_empty_result(result.stdout)


def import_database(container, client, database, archive):
    with tempfile.TemporaryFile() as errors:
        process = subprocess.Popen(['docker', 'exec', '-i', container, 'mysql', client, database], stdin=subprocess.PIPE, stderr=errors)
        try:
            with gzip.open(archive, 'rb') as stream:
                shutil.copyfileobj(stream, process.stdin, 1024 * 1024)
            process.stdin.close()
            if process.wait() != 0:
                raise RuntimeError('database restore failed')
        finally:
            if process.poll() is None:
                process.kill(); process.wait()


def restore(container, config, mapping, directory, target):
    names = validate_mapping(mapping)
    command, client = options(container, config, mapping[0]['database'])
    directory, target = Path(directory), Path(target)
    if target.is_symlink() or not target.is_dir() or any(target.iterdir()):
        raise ValueError('attachment target must be empty')
    root = os.path.normcase(str(directory.resolve(strict=True)))
    destination = os.path.normcase(str(target.resolve(strict=True)))
    try:
        inside = os.path.commonpath([root, destination]) == root
    except ValueError:
        inside = False
    if inside:
        raise ValueError('attachment target must be outside restore point')
    manifest = verify(directory)
    if names != {entry['name'] for entry in manifest['databases']} or {entry['name']: entry['tenant'] for entry in mapping} != {entry['name']: entry['tenant'] for entry in manifest['databases']}:
        raise ValueError('restore mapping does not match restore point')
    for entry in mapping:
        if not database_empty(command, client, entry['database']):
            raise ValueError('target database missing, not empty, or direct metadata privileges insufficient')
    try:
        for entry in sorted(mapping, key=lambda item: item['name']):
            import_database(container, client, entry['database'], directory / (entry['name'] + '.sql.gz'))
        attachment_archive.restore(directory / ATTACHMENTS, target)
    except Exception as error:
        raise RestoreIncompleteError('恢复失败，目标库或附件可能已部分写入；请排查原因并重新准备全部空目标后再试，保留原恢复点。') from error


def main(args):
    manual_backup = len(args) == 7 and args[0] == 'backup' and args[1] == '--allow-unverified-map'
    if manual_backup:
        args = [args[0], *args[2:]]
    if len(args) == 6 and args[0] in ('backup', 'restore'):
        mapping = json.loads(Path(args[3]).read_text(encoding='utf-8'))
        if args[0] == 'backup' and isinstance(mapping, list) and not manual_backup:
            raise ManualMappingRequiresConfirmation()
        if args[0] == 'backup' and isinstance(mapping, list):
            print('警告：人工清单未自动核对模块库覆盖和源服务器身份，请确认已逐项核对。', file=sys.stderr)
        (backup if args[0] == 'backup' else restore)(args[1], args[2], mapping, args[4], args[5])
    elif len(args) == 2 and args[0] == 'verify':
        verify(args[1])
    else:
        raise ValueError('usage: isolated_restore_point.py backup [--allow-unverified-map] CONTAINER CNF MAP ATTACHMENTS NEW_POINT | restore CONTAINER CNF MAP POINT EMPTY_ATTACHMENTS | verify POINT')
    print('恢复点处理完成。')


if __name__ == '__main__':
    try:
        main(sys.argv[1:])
    except ManualMappingRequiresConfirmation:
        print('人工备份清单无法自动验证模块库覆盖范围。请生成资源清单，或核对后添加 --allow-unverified-map。', file=sys.stderr)
        sys.exit(1)
    except (RestoreIncompleteError, InsufficientMetadataPrivileges) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
    except (OSError, EOFError, ValueError, RuntimeError, subprocess.SubprocessError, tarfile.TarError, json.JSONDecodeError) as error:
        print(f'恢复点处理失败：{type(error).__name__}', file=sys.stderr)
        sys.exit(1)
