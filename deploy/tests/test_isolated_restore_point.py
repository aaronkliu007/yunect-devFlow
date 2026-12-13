import gzip
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import unittest
import uuid
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import isolated_restore_point as point


class IsolatedRestorePointTest(unittest.TestCase):
    def test_cli_requires_explicit_opt_in_for_manual_backup_mapping(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'map.json'
            values = [{'name': 'control', 'database': 'control', 'tenant': None}]
            path.write_text(json.dumps(values), encoding='utf-8')
            args = ['backup', 'mysql', '/run/config.cnf', str(path), '/attachments', '/point']
            with mock.patch.object(point, 'backup') as backup:
                with self.assertRaises(point.ManualMappingRequiresConfirmation):
                    point.main(args)
                backup.assert_not_called()
                point.main(['backup', '--allow-unverified-map', *args[1:]])
                backup.assert_called_once_with('mysql', '/run/config.cnf', values, '/attachments', '/point')

    def test_cli_accepts_generated_inventory_without_manual_opt_in(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'map.json'
            values = {'serverUuid': '11111111-1111-1111-1111-111111111111', 'databases': [
                {'name': 'control', 'database': 'control', 'tenant': None}]}
            path.write_text(json.dumps(values), encoding='utf-8')
            with mock.patch.object(point, 'backup') as backup:
                point.main(['backup', 'mysql', '/run/config.cnf', str(path), '/attachments', '/point'])
                backup.assert_called_once_with('mysql', '/run/config.cnf', values, '/attachments', '/point')

    def test_partial_import_failure_warns_that_all_targets_must_be_reprepared(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory); target = root / 'attachments'; target.mkdir(); restore_point = root / 'point'; restore_point.mkdir()
            manifest = {'databases': [{'name': 'control', 'tenant': None}, {'name': 'team', 'tenant': 'team'}]}
            mapping = [{'name': 'control', 'database': 'control_dst', 'tenant': None}, {'name': 'team', 'database': 'team_dst', 'tenant': 'team'}]
            with mock.patch.object(point, 'verify', return_value=manifest), \
                 mock.patch.object(point, 'database_empty', return_value=True), \
                 mock.patch.object(point, 'import_database', side_effect=[None, RuntimeError('sensitive details')]), \
                 mock.patch.object(point.attachment_archive, 'restore') as attachments:
                with self.assertRaisesRegex(RuntimeError, '可能已部分写入.*重新准备') as failure:
                    point.restore('mysql', '/run/config.cnf', mapping, restore_point, target)
                self.assertNotIn('sensitive details', str(failure.exception)); attachments.assert_not_called()

    def test_attachment_failure_after_import_also_warns_about_partial_restore(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory); target = root / 'attachments'; target.mkdir(); restore_point = root / 'point'; restore_point.mkdir()
            mapping = [{'name': 'control', 'database': 'control_dst', 'tenant': None}]
            manifest = {'databases': [{'name': 'control', 'tenant': None}]}
            with mock.patch.object(point, 'verify', return_value=manifest), \
                 mock.patch.object(point, 'database_empty', return_value=True), \
                 mock.patch.object(point, 'import_database') as imported, \
                 mock.patch.object(point.attachment_archive, 'restore', side_effect=OSError('disk full')):
                with self.assertRaisesRegex(point.RestoreIncompleteError, '可能已部分写入.*重新准备'):
                    point.restore('mysql', '/run/config.cnf', mapping, restore_point, target)
                imported.assert_called_once()

    def test_cli_loads_map_and_dispatches_restore_arguments(self):
        with tempfile.TemporaryDirectory() as directory:
            mapping = Path(directory) / 'map.json'
            values = [{'name': 'control', 'database': 'restore_control', 'tenant': None}]
            mapping.write_text(json.dumps(values), encoding='utf-8')
            with mock.patch.object(point, 'restore') as restore:
                point.main(['restore', 'mysql', '/run/config.cnf', str(mapping), '/backup', '/attachments'])
                restore.assert_called_once_with('mysql', '/run/config.cnf', values, '/backup', '/attachments')

    def test_rejects_duplicate_targets_before_inspecting_or_writing(self):
        targets = [{'name': 'control', 'database': 'same', 'tenant': None}, {'name': 'team', 'database': 'same', 'tenant': 'team'}]
        with self.assertRaises(ValueError):
            point.validate_mapping(targets)

    def test_one_tenant_can_have_multiple_module_databases(self):
        mapping = [{'name': 'control', 'database': 'control', 'tenant': None},
                   {'name': 'team_project', 'database': 'project_db', 'tenant': 'team'},
                   {'name': 'team_work', 'database': 'work_db', 'tenant': 'team'}]
        self.assertEqual({'control', 'team_project', 'team_work'}, point.validate_mapping(mapping))

    def test_generated_inventory_rejects_wrong_server_before_creating_backup(self):
        mapping = {'serverUuid': '11111111-1111-1111-1111-111111111111', 'databases': [
            {'name': 'control', 'database': 'control', 'tenant': None}]}
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory); source = root / 'source'; source.mkdir()
            with mock.patch.object(point, 'server_uuid', return_value='22222222-2222-2222-2222-222222222222'), \
                 mock.patch.object(point, 'registered_tenants') as registry, mock.patch.object(point, 'dump_database') as dump:
                with self.assertRaises(ValueError):
                    point.backup('mysql', '/run/config.cnf', mapping, source, root / 'point')
                registry.assert_not_called(); dump.assert_not_called(); self.assertFalse((root / 'point').exists())

    def test_verification_rejects_tampered_database(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            attachment = root / 'attachments.tar.gz'
            import attachment_archive
            source = root / 'source'; source.mkdir()
            attachment_archive.backup(source, attachment)
            db = root / 'control.sql.gz'
            with gzip.open(db, 'wb') as stream:
                stream.write(b'SELECT 1;')
            manifest = {'format': 3, 'databases': [{'name': 'control', 'database': 'source', 'tenant': None,
                        'file': db.name, 'sha256': point.file_hash(db)}],
                        'attachments': {'file': attachment.name, 'sha256': point.file_hash(attachment)}}
            (root / 'manifest.json').write_text(json.dumps(manifest), encoding='utf-8')
            point.verify(root)
            db.write_bytes(db.read_bytes() + b'corrupt')
            with self.assertRaises(ValueError):
                point.verify(root)

    def test_nonempty_target_prevents_all_imports(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory); target = root / 'attachments'; target.mkdir(); restore_point = root / 'point'; restore_point.mkdir()
            manifest = {'databases': [{'name': 'control', 'tenant': None}, {'name': 'team', 'tenant': 'team'}]}
            targets = [{'name': 'control', 'database': 'empty', 'tenant': None}, {'name': 'team', 'database': 'nonempty', 'tenant': 'team'}]
            with mock.patch.object(point, 'verify', return_value=manifest), \
                 mock.patch.object(point, 'database_empty', side_effect=[True, False]) as empty, \
                 mock.patch.object(point, 'import_database') as imported:
                with self.assertRaises(ValueError):
                    point.restore('mysql', '/run/config.cnf', targets, restore_point, target)
                self.assertEqual(2, empty.call_count); imported.assert_not_called()

    def test_refuses_backup_when_registry_contains_unmapped_tenant(self):
        mapping = [{'name': 'control', 'database': 'control', 'tenant': None}, {'name': 'a', 'database': 'team_a', 'tenant': 'a'}]
        with mock.patch.object(point, 'registered_tenants', return_value={'a', 'b'}), mock.patch.object(point, 'dump_database') as dump:
            with tempfile.TemporaryDirectory() as directory:
                root = Path(directory); source = root / 'source'; source.mkdir()
                with self.assertRaises(ValueError):
                    point.backup('mysql', '/run/config.cnf', mapping, source, root / 'point')
                dump.assert_not_called(); self.assertFalse((root / 'point').exists())

    def test_refuses_restore_if_logical_tenant_identity_changes(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory); target = root / 'attachments'; target.mkdir(); restore_point = root / 'point'; restore_point.mkdir()
            manifest = {'databases': [{'name': 'control', 'tenant': None}, {'name': 'team', 'tenant': 'a'}]}
            mapping = [{'name': 'control', 'database': 'control_restore', 'tenant': None}, {'name': 'team', 'database': 'team_restore', 'tenant': 'b'}]
            with mock.patch.object(point, 'verify', return_value=manifest) as verify, mock.patch.object(point, 'import_database') as imported:
                with self.assertRaises(ValueError):
                    point.restore('mysql', '/run/config.cnf', mapping, restore_point, target)
                verify.assert_called_once(); imported.assert_not_called()

    @unittest.skipUnless(os.environ.get('DEVFLOW_DOCKER_BACKUP_TEST') == '1', 'requires Docker MySQL')
    def test_restore_point_moves_between_mysql_instances(self):
        names = ['devflow-restore-cross-' + uuid.uuid4().hex[:12] for _ in range(2)]
        password = 'temporary_test_password'
        started = []
        try:
            for name in names:
                subprocess.run(['docker', 'run', '-d', '--rm', '--name', name, '-e', 'MYSQL_ROOT_PASSWORD=' + password,
                                'mysql:8.4.13'], check=True, capture_output=True)
                started.append(name)
            for name in names:
                for _ in range(90):
                    if subprocess.run(['docker', 'exec', name, 'mysql', '-uroot', '-p' + password, '-e', 'SELECT 1'], capture_output=True).returncode == 0:
                        break
                    time.sleep(1)
                else:
                    self.fail('temporary MySQL did not start')
                subprocess.run(['docker', 'exec', '-i', name, 'sh', '-c', 'umask 077; cat > /tmp/test.cnf'],
                               input='[client]\nuser=root\npassword=' + password + '\n', text=True, check=True)
            source, destination = names
            source_sql = ("CREATE DATABASE control_src; CREATE DATABASE work_src; CREATE DATABASE other_src; "
                          "CREATE TABLE control_src.tenant_registry(tenant_id VARCHAR(128) PRIMARY KEY); "
                          "INSERT INTO control_src.tenant_registry VALUES('team'),('other'); "
                          "CREATE TABLE work_src.work_items(id INT PRIMARY KEY); INSERT INTO work_src.work_items VALUES(42); "
                          "CREATE TABLE work_src.projects(id INT PRIMARY KEY); INSERT INTO work_src.projects VALUES(17); "
                          "CREATE TABLE other_src.work_items(id INT PRIMARY KEY); INSERT INTO other_src.work_items VALUES(99); "
                          "CREATE TABLE other_src.projects(id INT PRIMARY KEY); INSERT INTO other_src.projects VALUES(71);")
            target_sql = ("CREATE DATABASE control_dst; CREATE DATABASE work_dst; CREATE DATABASE other_dst; "
                          "GRANT CREATE, CREATE ROUTINE, EVENT ON control_dst.* TO 'root'@'localhost'; "
                          "GRANT CREATE, CREATE ROUTINE, EVENT ON work_dst.* TO 'root'@'localhost'; "
                          "GRANT CREATE, CREATE ROUTINE, EVENT ON other_dst.* TO 'root'@'localhost';")
            for name, sql in ((source, source_sql), (destination, target_sql)):
                subprocess.run(['docker', 'exec', '-i', name, 'mysql', '--defaults-extra-file=/tmp/test.cnf'], input=sql, text=True, check=True)
            source_map = [{'name': 'control', 'database': 'control_src', 'tenant': None}, {'name': 'work', 'database': 'work_src', 'tenant': 'team'}, {'name': 'other', 'database': 'other_src', 'tenant': 'other'}]
            target_map = [{'name': 'control', 'database': 'control_dst', 'tenant': None}, {'name': 'work', 'database': 'work_dst', 'tenant': 'team'}, {'name': 'other', 'database': 'other_dst', 'tenant': 'other'}]
            source_uuid = point.server_uuid(*point.options(source, '/tmp/test.cnf', 'control_src'))
            destination_uuid = point.server_uuid(*point.options(destination, '/tmp/test.cnf', 'control_dst'))
            self.assertNotEqual(source_uuid, destination_uuid)
            with tempfile.TemporaryDirectory() as directory:
                root = Path(directory); attachments = root / 'source'; attachments.mkdir()
                (attachments / 'file').write_text('cross-instance attachment', encoding='utf-8')
                target = root / 'target'; target.mkdir(); archive = root / 'point'
                point.backup(source, '/tmp/test.cnf', {'serverUuid': source_uuid, 'databases': source_map}, attachments, archive)
                point.restore(destination, '/tmp/test.cnf', target_map, archive, target)
                result = subprocess.run(['docker', 'exec', destination, 'mysql', '--defaults-extra-file=/tmp/test.cnf', '-N', '-e',
                                         'SELECT tenant_id FROM control_dst.tenant_registry ORDER BY tenant_id; SELECT id FROM work_dst.work_items; SELECT id FROM work_dst.projects; SELECT id FROM other_dst.work_items; SELECT id FROM other_dst.projects'],
                                        check=True, capture_output=True, text=True)
                self.assertEqual(['other', 'team', '42', '17', '99', '71'], result.stdout.splitlines())
                self.assertEqual('cross-instance attachment', (target / 'file').read_text(encoding='utf-8'))
        finally:
            for name in started:
                subprocess.run(['docker', 'stop', name], capture_output=True, check=False)

    @unittest.skipUnless(os.environ.get('DEVFLOW_DOCKER_BACKUP_TEST') == '1', 'requires Docker MySQL')
    def test_multiple_module_databases_and_attachments_round_trip(self):
        name = 'devflow-restore-test-' + uuid.uuid4().hex[:12]
        password = 'temporary_test_password'
        subprocess.run(['docker', 'run', '-d', '--rm', '--name', name, '-e', 'MYSQL_ROOT_PASSWORD=' + password,
                        'mysql:8.4.13'], check=True, capture_output=True)
        try:
            for _ in range(90):
                ready = subprocess.run(['docker', 'exec', name, 'mysql', '-uroot', '-p' + password, '-e', 'SELECT 1'], capture_output=True)
                if ready.returncode == 0:
                    break
                time.sleep(1)
            else:
                self.fail('temporary MySQL did not start')
            cnf = '[client]\nuser=root\npassword=' + password + '\n'
            subprocess.run(['docker', 'exec', '-i', name, 'sh', '-c', 'umask 077; cat > /tmp/test.cnf'], input=cnf, text=True, check=True)
            sql = ('CREATE DATABASE control_src; CREATE DATABASE team_src; CREATE DATABASE work_src; CREATE DATABASE control_dst; CREATE DATABASE team_dst; CREATE DATABASE work_dst;'
                   "CREATE TABLE control_src.tenant_registry(tenant_id VARCHAR(128) PRIMARY KEY,status VARCHAR(32)); INSERT INTO control_src.tenant_registry VALUES('team','SUSPENDED');"
                   'CREATE TABLE team_src.projects(id INT PRIMARY KEY); INSERT INTO team_src.projects VALUES(17);'
                   'CREATE TABLE work_src.work_items(id INT PRIMARY KEY); INSERT INTO work_src.work_items VALUES(42);')
            subprocess.run(['docker', 'exec', '-i', name, 'mysql', '--defaults-extra-file=/tmp/test.cnf'], input=sql, text=True, check=True)
            sql = ("CREATE DATABASE hidden_target; CREATE PROCEDURE hidden_target.existing_proc() SELECT 1; "
                   "CREATE EVENT hidden_target.existing_event ON SCHEDULE EVERY 1 DAY DO SELECT 1; "
                   "CREATE USER 'restore_limited'@'%' IDENTIFIED BY '" + password + "'; "
                   "GRANT CREATE ON hidden_target.* TO 'restore_limited'@'%';")
            subprocess.run(['docker', 'exec', '-i', name, 'mysql', '--defaults-extra-file=/tmp/test.cnf'], input=sql, text=True, check=True)
            limited = '[client]\nuser=restore_limited\npassword=' + password + '\n'
            subprocess.run(['docker', 'exec', '-i', name, 'sh', '-c', 'umask 077; cat > /tmp/limited.cnf'], input=limited, text=True, check=True)
            limited_command, limited_client = point.options(name, '/tmp/limited.cnf', 'hidden_target')
            with self.assertRaises(point.InsufficientMetadataPrivileges):
                point.database_empty(limited_command, limited_client, 'hidden_target')
            with tempfile.TemporaryDirectory() as shell_dir:
                shell_root = Path(shell_dir)
                shell_dump = shell_root / 'restore.sql.gz'
                with gzip.open(shell_dump, 'wb') as stream:
                    stream.write(b'SELECT 1;\n')
                (shell_root / 'restore.sql.gz.sha256').write_bytes((point.file_hash(shell_dump) + '\n').encode('ascii'))
                shell_script = Path(__file__).resolve().parents[1] / 'restore-mysql.sh'
                for local, remote in ((shell_script, '/tmp/restore-mysql.sh'), (shell_dump, '/tmp/restore.sql.gz'),
                                      (shell_root / 'restore.sql.gz.sha256', '/tmp/restore.sql.gz.sha256')):
                    subprocess.run(['docker', 'cp', str(local), name + ':' + remote], check=True, capture_output=True)
                shell_command = ['docker', 'exec', name, 'bash', '/tmp/restore-mysql.sh', '/tmp/limited.cnf', 'hidden_target', '/tmp/restore.sql.gz']
                rejected = subprocess.run(shell_command, capture_output=True, text=True, encoding='utf-8', errors='replace')
                self.assertNotEqual(0, rejected.returncode, 'shell restore must reject insufficient metadata privileges')
                self.assertIn('账号缺少直接授予的元数据检查权限', rejected.stderr)
            sql = ("GRANT CREATE ROUTINE, EVENT ON hidden_target.* TO 'restore_limited'@'%'; "
                   "GRANT CREATE, CREATE ROUTINE, EVENT ON control_dst.* TO 'root'@'localhost'; "
                   "GRANT CREATE, CREATE ROUTINE, EVENT ON team_dst.* TO 'root'@'localhost'; "
                   "GRANT CREATE, CREATE ROUTINE, EVENT ON work_dst.* TO 'root'@'localhost';")
            subprocess.run(['docker', 'exec', '-i', name, 'mysql', '--defaults-extra-file=/tmp/test.cnf'], input=sql, text=True, check=True)
            self.assertFalse(point.database_empty(limited_command, limited_client, 'hidden_target'), 'visible routines and events must prevent restore')
            rejected = subprocess.run(shell_command, capture_output=True, text=True, encoding='utf-8', errors='replace')
            self.assertNotEqual(0, rejected.returncode, 'shell restore must reject an existing routine or event')
            self.assertIn('目标库不存在、不为空', rejected.stderr)
            subprocess.run(['docker', 'exec', name, 'mysql', '--defaults-extra-file=/tmp/test.cnf', '-e', 'DROP PROCEDURE hidden_target.existing_proc; DROP EVENT hidden_target.existing_event'], check=True)
            self.assertTrue(point.database_empty(limited_command, limited_client, 'hidden_target'), 'empty database with direct grants must be accepted')
            shell_result = subprocess.run(shell_command, capture_output=True, text=True, encoding='utf-8', errors='replace')
            self.assertEqual(0, shell_result.returncode, 'shell restore must accept an empty database with direct grants: ' + shell_result.stderr)
            with tempfile.TemporaryDirectory() as directory:
                root = Path(directory); source = root / 'source'; source.mkdir(); (source / 'file').write_text('attachment', encoding='utf-8')
                target = root / 'target'; target.mkdir(); archive = root / 'point'
                source_map = [{'name': 'control', 'database': 'control_src', 'tenant': None}, {'name': 'team_project', 'database': 'team_src', 'tenant': 'team'}, {'name': 'team_work', 'database': 'work_src', 'tenant': 'team'}]
                target_map = [{'name': 'control', 'database': 'control_dst', 'tenant': None}, {'name': 'team_project', 'database': 'team_dst', 'tenant': 'team'}, {'name': 'team_work', 'database': 'work_dst', 'tenant': 'team'}]
                command, client = point.options(name, '/tmp/test.cnf', 'control_src')
                uuid_value = point.server_uuid(command, client)
                with self.assertRaises(ValueError):
                    point.backup(name, '/tmp/test.cnf', {'serverUuid': '00000000-0000-0000-0000-000000000000', 'databases': source_map}, source, archive)
                self.assertFalse(archive.exists())
                mapping_file = root / 'inventory.json'
                mapping_file.write_text(json.dumps({'serverUuid': uuid_value, 'databases': source_map}), encoding='utf-8')
                point.main(['backup', name, '/tmp/test.cnf', str(mapping_file), str(source), str(archive)])
                point.verify(archive)
                subprocess.run(['docker', 'exec', name, 'mysql', '--defaults-extra-file=/tmp/test.cnf', '-e', 'CREATE TABLE team_dst.existing(id INT)'], check=True)
                with self.assertRaises(ValueError):
                    point.restore(name, '/tmp/test.cnf', target_map, archive, target)
                check = subprocess.run(['docker', 'exec', name, 'mysql', '--defaults-extra-file=/tmp/test.cnf', '-N', '-e',
                                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='control_dst'"], check=True, capture_output=True, text=True)
                self.assertEqual('0', check.stdout.strip())
                self.assertEqual([], list(target.iterdir()))
                subprocess.run(['docker', 'exec', name, 'mysql', '--defaults-extra-file=/tmp/test.cnf', '-e', 'DROP TABLE team_dst.existing'], check=True)
                point.restore(name, '/tmp/test.cnf', target_map, archive, target)
                self.assertEqual('attachment', (target / 'file').read_text(encoding='utf-8'))
                result = subprocess.run(['docker', 'exec', name, 'mysql', '--defaults-extra-file=/tmp/test.cnf', '-N', '-e',
                                         'SELECT tenant_id FROM control_dst.tenant_registry; SELECT id FROM team_dst.projects; SELECT id FROM work_dst.work_items'],
                                        check=True, capture_output=True, text=True)
                self.assertEqual(['team', '17', '42'], result.stdout.splitlines())
        finally:
            subprocess.run(['docker', 'stop', name], capture_output=True, check=False)


if __name__ == '__main__':
    unittest.main()
