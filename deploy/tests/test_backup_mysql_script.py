import gzip
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[1]
if os.name == 'nt':
    git = shutil.which('git')
    candidate = Path(git).resolve().parents[1] / 'bin' / 'bash.exe' if git else None
    BASH = str(candidate) if candidate and candidate.is_file() else None
else:
    BASH = shutil.which('bash')


@unittest.skipUnless(BASH, 'Bash is unavailable')
class BackupMysqlScriptTest(unittest.TestCase):
    def run_backup(self, directory, failure=''):
        root = Path(directory)
        config = root / 'client.cnf'
        config.write_text('[client]\n', encoding='utf-8')
        output = root / 'backup.sql.gz'
        env_file = root / 'shell-env'
        env_file.write_text("mysqldump() { printf 'SELECT 1;\\n'; }\n" + failure, encoding='utf-8')
        env = os.environ.copy()
        env['BASH_ENV'] = env_file.as_posix()
        result = subprocess.run([BASH, (ROOT / 'backup-mysql.sh').as_posix(), config.as_posix(),
                                 'devflow', output.as_posix()], env=env, capture_output=True,
                                text=True, encoding='utf-8')
        return output, result

    def test_success_produces_a_verified_backup_pair(self):
        with tempfile.TemporaryDirectory() as directory:
            output, result = self.run_backup(directory)
            self.assertEqual(0, result.returncode, result.stderr)
            self.assertEqual(b'SELECT 1;\n', gzip.decompress(output.read_bytes()))
            self.assertEqual(hashlib.sha256(output.read_bytes()).hexdigest(),
                             Path(str(output) + '.sha256').read_text().strip())
            self.assertEqual([], list(Path(directory).glob('*.partial.*')))
            self.assertEqual([], list(Path(directory).glob('*.checksum.*')))

    def test_checksum_publish_failure_removes_own_output_but_preserves_racing_file(self):
        with tempfile.TemporaryDirectory() as directory:
            output, result = self.run_backup(directory, "ln() { if [[ ${!#} == *.sha256 ]]; then printf 'other' > \"${!#}\"; return 1; fi; command ln \"$@\"; }\n")
            self.assertNotEqual(0, result.returncode)
            self.assertFalse(output.exists())
            self.assertEqual('other', Path(str(output) + '.sha256').read_text())
            self.assertEqual([], list(Path(directory).glob('*.partial.*')))
            self.assertEqual([], list(Path(directory).glob('*.checksum.*')))

    def test_backup_publish_failure_does_not_remove_another_process_output(self):
        with tempfile.TemporaryDirectory() as directory:
            output, result = self.run_backup(directory, "ln() { printf 'other' > \"${!#}\"; return 1; }\n")
            self.assertNotEqual(0, result.returncode)
            self.assertEqual('other', output.read_text())
            self.assertFalse(Path(str(output) + '.sha256').exists())


if __name__ == '__main__':
    unittest.main()
