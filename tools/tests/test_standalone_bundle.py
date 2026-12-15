import pathlib
import ast
import hashlib
import json
import os
import subprocess
import tempfile
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[2]
SCRIPT = ROOT / 'tools' / 'build-standalone-validation-bundle.ps1'


class StandaloneBundleTest(unittest.TestCase):
    def test_nonempty_output_is_rejected_without_overwriting(self):
        with tempfile.TemporaryDirectory(prefix='devflow-bundle-test-') as directory:
            target = pathlib.Path(directory)
            marker = target / 'keep.txt'
            marker.write_text('keep', encoding='utf-8')
            result = subprocess.run(['pwsh', '-NoProfile', '-File', str(SCRIPT),
                                     '-OutputDirectory', str(target)], capture_output=True, text=True, encoding='utf-8')
            self.assertNotEqual(0, result.returncode)
            self.assertEqual('keep', marker.read_text(encoding='utf-8'))
            self.assertIn('输出目录必须不存在或为空', result.stdout + result.stderr)

    @unittest.skipUnless(os.environ.get('DEVFLOW_TEST_BUNDLE'), 'bundle path not supplied')
    def test_bundle_includes_migration_and_recovery_materials(self):
        target = pathlib.Path(os.environ['DEVFLOW_TEST_BUNDLE'])
        required = ['docs/database-migration.md', 'deploy/mysql-recovery.md', 'verify-validation-bundle.py',
                    'deploy/compose.validation.yml', 'deploy/compose.isolated-db.yml', 'deploy/compose.module-migration.yml', 'deploy/compose.isolated-web.yml', 'deploy/install-isolated.py', 'deploy/nginx.team-https.conf', 'deploy/linux-validation.sh',
                    'deploy/backup-mysql.sh', 'deploy/restore-mysql.sh',
                    'deploy/attachment_archive.py', 'deploy/restore_point.py',
                    'deploy/isolated_restore_point.py', 'deploy/generate-isolation-config.py']
        manifest = json.loads((target / 'manifest.json').read_text(encoding='utf-8-sig'))
        files = {entry['path']: entry['sha256'] for entry in manifest['files']}
        for relative in required:
            path = target / relative
            self.assertTrue(path.is_file(), relative)
            self.assertEqual(files[relative], hashlib.sha256(path.read_bytes()).hexdigest())
            if path.suffix == '.py':
                ast.parse(path.read_text(encoding='utf-8'))


if __name__ == '__main__':
    unittest.main()
