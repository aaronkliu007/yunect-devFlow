#!/usr/bin/env python3
"""Create or restore a paired MySQL-container and local-attachment backup."""
import datetime
import gzip
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile

import attachment_archive

NAMES = ('database.sql.gz', 'attachments.tar.gz')


class InsufficientMetadataPrivileges(ValueError):
    """The restore account cannot reliably see every target database object."""


def options(container, config, database):
    if not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9_.-]{0,127}', container):
        raise ValueError('invalid container name')
    config_path = PurePosixPath(config)
    if not config_path.is_absolute() or '..' in config_path.parts or '\n' in config or '\r' in config:
        raise ValueError('invalid MySQL configuration path')
    if not re.fullmatch(r'[A-Za-z0-9_]{1,64}', database):
        raise ValueError('invalid database name')
    return ['docker', 'exec', container], '--defaults-extra-file=' + config


def file_hash(path):
    with path.open('rb') as stream:
        return attachment_archive.digest(stream)


def backup(container, config, database, source, destination):
    command, client = options(container, config, database)
    source, point = Path(source), Path(destination)
    if source.is_symlink() or not source.is_dir():
        raise ValueError('invalid attachment root')
    source_root = source.resolve(strict=True)
    parent = point.parent.resolve(strict=True)
    try:
        inside = os.path.commonpath([str(source_root), str(parent)]) == str(source_root)
    except ValueError:
        inside = False
    if inside:
        raise ValueError('backup must be outside attachment root')
    point.mkdir(mode=0o700)  # Fails if any file or directory already exists.
    db_path = point / NAMES[0]
    dump = command + ['mysqldump', client, '--single-transaction', '--quick', '--skip-lock-tables',
                      '--no-tablespaces', '--set-gtid-purged=OFF', '--routines', '--events',
                      '--triggers', '--skip-add-drop-table', database]
    with tempfile.TemporaryFile() as errors, db_path.open('xb') as output:
        process = subprocess.Popen(dump, stdout=subprocess.PIPE, stderr=errors)
        try:
            with gzip.GzipFile(fileobj=output, mode='wb') as compressed:
                shutil.copyfileobj(process.stdout, compressed, 1024 * 1024)
            if process.wait() != 0:
                raise RuntimeError('MySQL backup failed')
        finally:
            if process.poll() is None:
                process.kill()
                process.wait()
            process.stdout.close()
    db_hash = file_hash(db_path)
    (point / (NAMES[0] + '.sha256')).write_text(db_hash + '\n', encoding='ascii')
    attachment_archive.backup(source, point / NAMES[1])
    manifest = {'format': 1, 'created_utc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
                'database': database, 'artifacts': {name: file_hash(point / name) for name in NAMES}}
    # A manifest is published only after both artifacts and checksums have completed.
    with (point / 'manifest.json').open('x', encoding='utf-8') as stream:
        json.dump(manifest, stream, ensure_ascii=False, sort_keys=True)
        stream.write('\n')


def verify(point):
    point = Path(point)
    if point.is_symlink() or not point.is_dir():
        raise ValueError('invalid restore point')
    manifest = json.loads((point / 'manifest.json').read_text(encoding='utf-8'))
    if (not isinstance(manifest, dict) or manifest.get('format') != 1
            or not isinstance(manifest.get('artifacts'), dict) or set(manifest['artifacts']) != set(NAMES)):
        raise ValueError('invalid restore point manifest')
    for name in NAMES:
        path = point / name
        expected = manifest['artifacts'][name]
        if (path.is_symlink() or not isinstance(expected, str) or not re.fullmatch(r'[0-9a-f]{64}', expected)
                or (point / (name + '.sha256')).read_text(encoding='ascii').strip() != expected
                or file_hash(path) != expected):
            raise ValueError('restore point integrity check failed')
    with gzip.open(point / NAMES[0], 'rb') as db:
        while db.read(1024 * 1024):
            pass
    with attachment_archive.verified_archive(point / NAMES[1]):
        pass
    return manifest


def empty_database_sql(database):
    if not re.fullmatch(r'[A-Za-z0-9_]{1,64}', database):
        raise ValueError('invalid database name')
    # Require direct schema grants: global/role grants may contain partial revokes.
    grantee = "CONCAT(QUOTE(SUBSTRING_INDEX(CURRENT_USER(),'@',1)),'@',QUOTE(SUBSTRING_INDEX(CURRENT_USER(),'@',-1)))"
    grants = ("SELECT COUNT(DISTINCT privilege_type) FROM information_schema.schema_privileges "
              "WHERE grantee=" + grantee + " AND table_schema='" + database + "' "
              "AND privilege_type IN ('CREATE','CREATE ROUTINE','EVENT')")
    contents = ("(SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='" + database + "')+"
                "(SELECT COUNT(*) FROM information_schema.routines WHERE routine_schema='" + database + "')+"
                "(SELECT COUNT(*) FROM information_schema.events WHERE event_schema='" + database + "')")
    return ("SELECT IF((" + grants + ")=3, IF(EXISTS(SELECT 1 FROM information_schema.schemata WHERE schema_name='" + database + "'), "
            + contents + ", -1), -2)")


def is_empty_result(value):
    if value.strip() == '-2':
        raise InsufficientMetadataPrivileges('恢复账号须对每个目标库直接授予 CREATE、CREATE ROUTINE 和 EVENT 权限。')
    return value.strip() == '0'


def restore(container, config, database, point, target):
    command, client = options(container, config, database)
    point, target = Path(point), Path(target)
    if target.is_symlink() or not target.is_dir() or any(target.iterdir()):
        raise ValueError('attachment target must be empty')
    point_root = os.path.normcase(str(point.resolve(strict=True)))
    target_root = os.path.normcase(str(target.resolve(strict=True)))
    try:
        inside_point = os.path.commonpath([point_root, target_root]) == point_root
    except ValueError:  # Different Windows drives cannot be nested.
        inside_point = False
    if inside_point:
        raise ValueError('attachment target must be outside the restore point')
    verify(point)  # Check the whole pair before writing either target.
    sql = empty_database_sql(database)
    checked = subprocess.run(command + ['mysql', client, '--batch', '--skip-column-names', '-e', sql],
                             capture_output=True, text=True, check=True)
    if not is_empty_result(checked.stdout):
        raise ValueError('target database is missing, not empty, or direct metadata privileges are insufficient')
    import_command = ['docker', 'exec', '-i', container, 'mysql', client, database]
    with tempfile.TemporaryFile() as errors:
        process = subprocess.Popen(import_command, stdin=subprocess.PIPE, stderr=errors)
        try:
            with gzip.open(point / NAMES[0], 'rb') as dump:
                shutil.copyfileobj(dump, process.stdin, 1024 * 1024)
            process.stdin.close()
            if process.wait() != 0:
                raise RuntimeError('MySQL restore failed')
        finally:
            if process.poll() is None:
                process.kill()
                process.wait()
    attachment_archive.restore(point / NAMES[1], target)


def main(args):
    if len(args) == 6 and args[0] == 'backup':
        backup(*args[1:])
    elif len(args) == 6 and args[0] == 'restore':
        restore(*args[1:])
    elif len(args) == 2 and args[0] == 'verify':
        verify(args[1])
    else:
        raise ValueError('usage: restore_point.py backup CONTAINER CNF DB ATTACHMENTS NEW_POINT | restore CONTAINER CNF EMPTY_DB POINT EMPTY_ATTACHMENTS | verify POINT')
    print('恢复点处理完成。')


if __name__ == '__main__':
    try:
        main(sys.argv[1:])
    except InsufficientMetadataPrivileges as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
    except (OSError, EOFError, ValueError, RuntimeError, subprocess.SubprocessError, tarfile.TarError, json.JSONDecodeError) as error:
        print(f'恢复点处理失败：{type(error).__name__}', file=sys.stderr)
        sys.exit(1)
