import hashlib
import gzip
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import unittest
from unittest import mock

SCRIPT = Path(__file__).resolve().parents[1] / 'attachment_archive.py'
sys.path.insert(0, str(SCRIPT.parent))
import attachment_archive
import restore_point


class AttachmentArchiveTest(unittest.TestCase):
    def command(self, *args):
        env = {**os.environ, 'PYTHONIOENCODING': 'utf-8'}
        return subprocess.run([sys.executable, str(SCRIPT), *map(str, args)], capture_output=True, text=True, encoding='utf-8', env=env)

    def test_backup_restore_and_refuse_existing_data_or_tampering(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source, target = root / 'source', root / 'target'
            (source / 'p-123').mkdir(parents=True)
            (source / 'p-123' / 'file').write_bytes(b'hello attachments')
            target.mkdir()
            archive = root / 'attachment.tar.gz'
            self.assertEqual(0, self.command('backup', source, archive).returncode)
            self.assertEqual(0, self.command('restore', archive, target).returncode)
            self.assertEqual(b'hello attachments', (target / 'p-123' / 'file').read_bytes())
            self.assertNotEqual(0, self.command('restore', archive, target).returncode)
            self.assertNotEqual(0, self.command('backup', source, archive).returncode)
            empty = root / 'empty'
            empty.mkdir()
            archive.write_bytes(archive.read_bytes() + b'bad')
            self.assertNotEqual(0, self.command('restore', archive, empty).returncode)
            self.assertEqual([], list(empty.iterdir()))

    def test_backup_fails_without_publishing_when_directory_cannot_be_read(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / 'attachments'
            hidden = source / 'private'
            hidden.mkdir(parents=True)
            (hidden / 'report.txt').write_bytes(b'project report')
            archive = root / 'attachments.tar.gz'
            scandir = os.scandir

            def read_directory(path):
                if path == str(hidden) or path == hidden:
                    raise PermissionError('cannot read attachment directory')
                return scandir(path)

            with mock.patch.object(os, 'scandir', side_effect=read_directory):
                with self.assertRaises(PermissionError):
                    attachment_archive.backup(source, archive)
            self.assertFalse(archive.exists())
            self.assertFalse(Path(str(archive) + '.sha256').exists())

    def test_rejects_path_traversal_even_with_valid_checksum(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            target = root / 'target'
            target.mkdir()
            archive = root / 'bad.tar.gz'
            with tarfile.open(archive, 'w:gz') as tar:
                item = tarfile.TarInfo('../outside')
                item.size = 3
                tar.addfile(item, io.BytesIO(b'bad'))
            Path(str(archive) + '.sha256').write_text(hashlib.sha256(archive.read_bytes()).hexdigest() + '\n')
            self.assertNotEqual(0, self.command('restore', archive, target).returncode)
            self.assertFalse((root / 'outside').exists())
            self.assertEqual([], list(target.iterdir()))

    def test_rejects_archive_links_and_backup_inside_source(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            target, source = root / 'target', root / 'source'
            target.mkdir()
            source.mkdir()
            self.assertNotEqual(0, self.command('backup', source, source / 'nested.tar.gz').returncode)
            archive = root / 'link.tar.gz'
            with tarfile.open(archive, 'w:gz') as tar:
                item = tarfile.TarInfo('outside-link')
                item.type = tarfile.SYMTYPE
                item.linkname = '../outside'
                tar.addfile(item)
            Path(str(archive) + '.sha256').write_text(hashlib.sha256(archive.read_bytes()).hexdigest() + '\n')
            self.assertNotEqual(0, self.command('restore', archive, target).returncode)
            self.assertEqual([], list(target.iterdir()))

    def test_rejects_file_as_parent_before_writing_any_files(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for index, names in enumerate((('folder', 'folder/file'), ('folder/file', 'folder'))):
                target, archive = root / f'target{index}', root / f'bad{index}.tar.gz'
                target.mkdir()
                with tarfile.open(archive, 'w:gz') as tar:
                    for name in names:
                        item = tarfile.TarInfo(name)
                        item.size = 1
                        tar.addfile(item, io.BytesIO(b'x'))
                Path(str(archive) + '.sha256').write_text(hashlib.sha256(archive.read_bytes()).hexdigest() + '\n')
                self.assertNotEqual(0, self.command('restore', archive, target).returncode)
                self.assertEqual([], list(target.iterdir()))

    def test_restore_point_rejects_path_conflict_before_connecting_to_mysql(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            point, target = root / 'point', root / 'target'
            point.mkdir()
            target.mkdir()
            database, archive = point / 'database.sql.gz', point / 'attachments.tar.gz'
            with gzip.open(database, 'wb') as stream:
                stream.write(b'SELECT 1;')
            with tarfile.open(archive, 'w:gz') as tar:
                for name in ('folder', 'folder/file'):
                    item = tarfile.TarInfo(name)
                    item.size = 1
                    tar.addfile(item, io.BytesIO(b'x'))
            hashes = {path.name: hashlib.sha256(path.read_bytes()).hexdigest() for path in (database, archive)}
            for name, value in hashes.items():
                (point / (name + '.sha256')).write_text(value + '\n')
            (point / 'manifest.json').write_text(json.dumps({'format': 1, 'artifacts': hashes}))
            with mock.patch.object(restore_point.subprocess, 'run') as connect:
                with self.assertRaises(ValueError):
                    restore_point.restore('mysql-test', '/run/secrets/mysql.cnf', 'empty_db', point, target)
                connect.assert_not_called()
            self.assertEqual([], list(target.iterdir()))

    def test_rejects_truncated_gzip_even_with_matching_checksum(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            target, archive = root / 'target', root / 'truncated.tar.gz'
            target.mkdir()
            with tarfile.open(archive, 'w:gz') as tar:
                item = tarfile.TarInfo('file')
                item.size = 3
                tar.addfile(item, io.BytesIO(b'abc'))
            archive.write_bytes(archive.read_bytes()[:-4])
            Path(str(archive) + '.sha256').write_text(hashlib.sha256(archive.read_bytes()).hexdigest() + '\n')
            self.assertNotEqual(0, self.command('restore', archive, target).returncode)
            self.assertEqual([], list(target.iterdir()))

    def test_restore_point_rejects_truncated_archive_before_connecting_to_mysql(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            point, target = root / 'point', root / 'target'
            point.mkdir()
            target.mkdir()
            database, archive = point / 'database.sql.gz', point / 'attachments.tar.gz'
            with gzip.open(database, 'wb') as stream:
                stream.write(b'SELECT 1;')
            with tarfile.open(archive, 'w:gz') as tar:
                item = tarfile.TarInfo('file')
                item.size = 3
                tar.addfile(item, io.BytesIO(b'abc'))
            archive.write_bytes(archive.read_bytes()[:-4])
            hashes = {path.name: hashlib.sha256(path.read_bytes()).hexdigest() for path in (database, archive)}
            for name, value in hashes.items():
                (point / (name + '.sha256')).write_text(value + '\n')
            (point / 'manifest.json').write_text(json.dumps({'format': 1, 'artifacts': hashes}))
            with mock.patch.object(restore_point.subprocess, 'run') as connect:
                with self.assertRaises(EOFError):
                    restore_point.restore('mysql-test', '/run/secrets/mysql.cnf', 'empty_db', point, target)
                connect.assert_not_called()
            self.assertEqual([], list(target.iterdir()))

    def test_restore_point_rejects_target_inside_backup_before_database_access(self):
        with tempfile.TemporaryDirectory() as directory:
            point = Path(directory) / 'point'
            target = point / 'restored-files'
            target.mkdir(parents=True)
            with mock.patch.object(restore_point, 'verify') as verify, mock.patch.object(restore_point.subprocess, 'run') as connect:
                with self.assertRaises(ValueError):
                    restore_point.restore('mysql-test', '/run/secrets/mysql.cnf', 'empty_db', point, target)
                verify.assert_not_called()
                connect.assert_not_called()
            self.assertEqual([], list(target.iterdir()))


if __name__ == '__main__':
    unittest.main()
