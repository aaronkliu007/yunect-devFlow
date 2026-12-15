import importlib.util
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / 'generate-isolation-config.py'
spec = importlib.util.spec_from_file_location('isolation_config', SCRIPT)
generator = importlib.util.module_from_spec(spec)
spec.loader.exec_module(generator)


class IsolationConfigTest(unittest.TestCase):
    def test_new_database_files_separate_runtime_and_migration_credentials(self):
        with tempfile.TemporaryDirectory() as directory:
            target = Path(directory) / 'private'
            args = (['alpha', 'beta'], ['project', 'work-item'], 'jdbc:mysql://db/{database}', target, 1)
            generator.prepare(*args)
            migration = (target / 'modules-migration.properties').read_text()
            runtime = (target / 'modules-runtime.properties').read_text()
            sql = (target / 'provision.sql').read_text()
            self.assertNotIn('devflow.migration', runtime)
            self.assertNotIn('${', migration)
            self.assertEqual(4, sql.count('CREATE DATABASE '))
            passwords = [line.split('=', 1)[1] for line in migration.splitlines() if '.password=' in line]
            self.assertEqual(8, len(set(passwords)))
            for password in passwords:
                self.assertEqual(1, sql.count(password))
            self.assertEqual(4, sum(password in runtime for password in passwords))
            with self.assertRaises(FileExistsError):
                generator.prepare(*args)
            self.assertEqual(sql, (target / 'provision.sql').read_text())

    def test_tenant_layout_shares_only_within_tenant_and_keeps_credentials_distinct(self):
        template = 'jdbc:mysql://db:3306/{database}?sslMode=VERIFY_IDENTITY'
        text = generator.generate(['team-b', 'team-a'], ['work-item', 'project'], template, layout='tenant')
        self.assertEqual(text, generator.generate(['team-a', 'team-b'], ['project', 'work-item'], template, layout='tenant'))
        properties = dict(line.split('=', 1) for line in text.splitlines() if line and not line.startswith('#'))
        resources = [f'devflow.data-isolation.resources[{i}]' for i in range(4)]
        self.assertEqual([properties[f'{p}.url'] for p in resources], [
            'jdbc:mysql://db:3306/df_team_a?sslMode=VERIFY_IDENTITY',
            'jdbc:mysql://db:3306/df_team_a?sslMode=VERIFY_IDENTITY',
            'jdbc:mysql://db:3306/df_team_b?sslMode=VERIFY_IDENTITY',
            'jdbc:mysql://db:3306/df_team_b?sslMode=VERIFY_IDENTITY'])
        credentials = [properties[f'{p}.{field}'] for p in resources for field in ('username', 'password')]
        self.assertEqual(len(credentials), len(set(credentials)))
        for i, runtime in enumerate(resources):
            migration = f'devflow.migration.resources[{i}]'
            self.assertEqual(properties[f'{runtime}.url'], properties[f'{migration}.url'])
            self.assertNotEqual(properties[f'{runtime}.username'], properties[f'{migration}.username'])
        self.assertIn('表级授权', text)
        with self.assertRaises(ValueError):
            generator.generate(['a-b', 'a_b'], ['project'], template, layout='tenant')
        with self.assertRaises(ValueError):
            generator.generate(['a'], ['project'], template, layout='invalid')

    def test_both_resource_lists_use_the_same_target_with_distinct_credential_names(self):
        template = 'jdbc:mysql://db.example:3306/{database}?sslMode=VERIFY_IDENTITY'
        text = generator.generate(['team-b', 'team-a'], ['work-item', 'project'], template)
        self.assertEqual(text, generator.generate(['team-a', 'team-b'], ['project', 'work-item'], template))
        properties = dict(line.split('=', 1) for line in text.splitlines() if line and not line.startswith('#'))
        self.assertEqual('4', properties['devflow.data-isolation.max-connections'])
        self.assertEqual('true', properties['devflow.migration.verify-runtime-targets'])
        for index in range(4):
            runtime = f'devflow.data-isolation.resources[{index}]'
            migration = f'devflow.migration.resources[{index}]'
            for field in ('tenant', 'module', 'url', 'max-pool-size'):
                self.assertEqual(properties[f'{runtime}.{field}'], properties[f'{migration}.{field}'])
            self.assertIn('_RUNTIME_USER}', properties[f'{runtime}.username'])
            self.assertIn('_MIGRATION_USER}', properties[f'{migration}.username'])
            self.assertNotEqual(properties[f'{runtime}.password'], properties[f'{migration}.password'])
            self.assertIn('sslMode=VERIFY_IDENTITY', properties[f'{runtime}.url'])

    def test_rejects_unsafe_or_ambiguous_inputs(self):
        template = 'jdbc:mysql://db:3306/{database}'
        invalid = [(['a', 'a'], ['project'], template),
                   (['a-b', 'a_b'], ['project'], template),
                   (['a'], ['project', 'project'], template),
                   (['a'], ['unknown'], template),
                   (['a'], ['project'], 'jdbc:mysql://user:secret@db/{database}'),
                   (['a'], ['project'], template + '?%70assword=secret'),
                   (['a'], ['project'], template + '?trustCertificateKeyStorePassword=secret'),
                   (['a'], ['project'], template + '\nsecret=value'),
                   (['a'], ['project'], 'jdbc:mysql://db/{database}/other'),
                   (['a' * 64], ['work-item'], template)]
        for tenants, modules, url in invalid:
            with self.subTest(tenants=tenants, modules=modules, url=url):
                with self.assertRaises(ValueError):
                    generator.generate(tenants, modules, url)
        with self.assertRaises(ValueError):
            generator.generate(['a'], ['project'], template, pool_size=11)

    def test_writes_utf8_once_without_overwriting(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'resources.properties'
            command = [sys.executable, str(SCRIPT), '--tenant', 'team-a', '--module', 'project', '--layout', 'tenant',
                       '--jdbc-template', 'jdbc:mysql://db:3306/{database}', '--output', str(path)]
            env = {**os.environ, 'PYTHONIOENCODING': 'utf-8'}
            first = subprocess.run(command, capture_output=True, text=True, encoding='utf-8', env=env)
            self.assertEqual(0, first.returncode, first.stderr)
            content = path.read_text(encoding='utf-8')
            self.assertIn('jdbc:mysql://db:3306/df_team_a', content)
            second = subprocess.run(command, capture_output=True, text=True, encoding='utf-8', env=env)
            self.assertNotEqual(0, second.returncode)
            self.assertEqual(content, path.read_text(encoding='utf-8'))


if __name__ == '__main__':
    unittest.main()
