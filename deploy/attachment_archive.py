#!/usr/bin/env python3
"""Archive a quiescent local attachment root and restore it to an empty directory."""
import hashlib
import gzip
from contextlib import contextmanager
import os
from pathlib import Path, PurePosixPath
import shutil
import sys
import tarfile
import tempfile


def digest(stream):
    result = hashlib.sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b''):
        result.update(block)
    return result.hexdigest()


def backup(source, output):
    def fail_on_directory_error(error):
        raise error

    source, output = Path(source), Path(output)
    if source.is_symlink() or not source.is_dir() or not str(output).endswith('.tar.gz'):
        raise ValueError('invalid source or archive path')
    root = source.resolve(strict=True)
    parent = output.parent.resolve(strict=True)
    try:
        inside_source = os.path.commonpath([str(root), str(parent)]) == str(root)
    except ValueError:  # Different Windows drives cannot be nested.
        inside_source = False
    if inside_source:
        raise ValueError('archive must be outside the attachment root')
    sidecar = Path(str(output) + '.sha256')
    if os.path.lexists(output) or os.path.lexists(sidecar):
        raise FileExistsError('archive already exists')
    archive_fd, archive_tmp = tempfile.mkstemp(prefix='.devflow-attachments-', dir=parent)
    checksum_fd, checksum_tmp = tempfile.mkstemp(prefix='.devflow-checksum-', dir=parent)
    try:
        with os.fdopen(archive_fd, 'w+b') as stream, os.fdopen(checksum_fd, 'w', encoding='ascii', newline='\n') as checksum_stream:
            with tarfile.open(fileobj=stream, mode='w:gz', dereference=True) as tar:
                for current, dirs, files in os.walk(root, onerror=fail_on_directory_error, followlinks=False):
                    dirs.sort()
                    files.sort()
                    for name in dirs + files:
                        path = Path(current) / name
                        if path.is_symlink() or not (path.is_dir() or path.is_file()):
                            raise ValueError('unsupported attachment object')
                        tar.add(path, arcname=path.relative_to(root).as_posix(), recursive=False)
            stream.seek(0)
            checksum_stream.write(digest(stream) + '\n')
        os.link(archive_tmp, output)
        os.link(checksum_tmp, sidecar)
    finally:
        for item in (archive_tmp, checksum_tmp):
            try:
                os.unlink(item)
            except FileNotFoundError:
                pass


@contextmanager
def verified_archive(archive):
    archive = Path(archive)
    sidecar = Path(str(archive) + '.sha256')
    checksum = sidecar.read_text(encoding='ascii').strip()
    if len(checksum) != 64 or any(c not in '0123456789abcdef' for c in checksum):
        raise ValueError('invalid checksum')
    with archive.open('rb') as stream:
        if digest(stream) != checksum:
            raise ValueError('checksum mismatch')
        stream.seek(0)
        with gzip.GzipFile(fileobj=stream, mode='rb') as compressed:
            while compressed.read(1024 * 1024):
                pass
        stream.seek(0)
        with tarfile.open(fileobj=stream, mode='r:gz') as tar:
            members = tar.getmembers()
            names = set()
            files = set()
            for item in members:
                path = PurePosixPath(item.name)
                if (not item.name or path.is_absolute() or '..' in path.parts or not path.parts
                        or '\\' in item.name or ':' in item.name or not (item.isfile() or item.isdir())):
                    raise ValueError('unsafe archive member')
                name = path.as_posix().casefold()
                if name in names:
                    raise ValueError('duplicate archive member')
                names.add(name)
                if item.isfile():
                    files.add(name)
            for name in names:
                if any(parent.as_posix().casefold() in files for parent in PurePosixPath(name).parents if parent.as_posix() != '.'):
                    raise ValueError('archive file conflicts with directory')
            yield tar


def restore(archive, target):
    target = Path(target)
    if target.is_symlink() or not target.is_dir() or any(target.iterdir()):
        raise ValueError('target must be an empty directory')
    with verified_archive(archive) as tar:
            members = tar.getmembers()
            for item in members:
                path = target.joinpath(*PurePosixPath(item.name).parts)
                if item.isdir():
                    path.mkdir(mode=0o700, parents=True, exist_ok=True)
                else:
                    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
                    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
                    with os.fdopen(fd, 'wb') as dest, tar.extractfile(item) as source:
                        shutil.copyfileobj(source, dest, 1024 * 1024)


def main(args):
    if len(args) != 3 or args[0] not in ('backup', 'restore'):
        raise ValueError('usage: attachment_archive.py backup SOURCE OUTPUT.tar.gz | restore ARCHIVE.tar.gz EMPTY_DIRECTORY')
    (backup if args[0] == 'backup' else restore)(args[1], args[2])
    print('附件归档处理完成。')


if __name__ == '__main__':
    try:
        main(sys.argv[1:])
    except (OSError, EOFError, ValueError, tarfile.TarError) as error:
        print(f'附件归档处理失败：{error}', file=sys.stderr)
        sys.exit(1)
