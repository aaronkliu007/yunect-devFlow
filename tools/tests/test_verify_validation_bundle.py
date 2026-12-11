import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / 'verify-validation-bundle.py'

class VerifyBundleTest(unittest.TestCase):
    def run_verify(self, root):
        return subprocess.run([sys.executable, str(SCRIPT), str(root)], capture_output=True, text=True)

    def test_detects_modified_missing_and_unsafe_entries(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            file = root / 'web' / 'index.html'
            file.parent.mkdir()
            file.write_bytes(b'original')
            entry = {'path': 'web/index.html', 'sha256': hashlib.sha256(b'original').hexdigest()}
            manifest = root / 'manifest.json'
            def save(): manifest.write_text(json.dumps({'purpose': 'standalone-development-validation', 'files': [entry]}), encoding='utf-8')
            save()
            self.assertEqual(self.run_verify(root).returncode, 0)
            file.write_bytes(b'modified')
            self.assertNotEqual(self.run_verify(root).returncode, 0)
            file.unlink()
            self.assertNotEqual(self.run_verify(root).returncode, 0)
            entry['path'] = '../outside'
            save()
            self.assertNotEqual(self.run_verify(root).returncode, 0)

    def test_rejects_duplicate_and_empty_file_lists(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            manifest = root / 'manifest.json'
            for files in ([], [{'path': 'a', 'sha256': '0' * 64}] * 2):
                manifest.write_text(json.dumps({'purpose': 'standalone-development-validation', 'files': files}), encoding='utf-8')
                self.assertNotEqual(self.run_verify(root).returncode, 0)

if __name__ == '__main__':
    unittest.main()
