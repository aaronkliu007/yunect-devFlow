#!/usr/bin/env python3
"""Check listed files against a standalone development bundle's manifest."""
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import sys


def verify(root):
    root = Path(root)
    manifest = root / 'manifest.json'
    if root.is_symlink() or not root.is_dir() or manifest.is_symlink() or not manifest.is_file():
        raise ValueError('invalid bundle or manifest')
    data = json.loads(manifest.read_text(encoding='utf-8-sig'))
    if not isinstance(data, dict) or data.get('purpose') != 'standalone-development-validation':
        raise ValueError('invalid bundle manifest')
    entries = data.get('files')
    if not isinstance(entries, list) or not entries:
        raise ValueError('empty bundle manifest')
    seen = set()
    for entry in entries:
        if not isinstance(entry, dict) or set(entry) != {'path', 'sha256'}:
            raise ValueError('invalid manifest entry')
        name, expected = entry['path'], entry['sha256']
        if not isinstance(name, str) or not name or '\\' in name or ':' in name or '\x00' in name:
            raise ValueError('invalid manifest path')
        parts = name.split('/')
        if any(part in ('', '.', '..') for part in parts) or PurePosixPath(name).is_absolute() or name == 'manifest.json':
            raise ValueError('invalid manifest path')
        key = name.casefold()
        if key in seen or not isinstance(expected, str) or not re.fullmatch('[0-9a-f]{64}', expected):
            raise ValueError('duplicate path or invalid hash')
        seen.add(key)
        path = root
        for part in parts:
            path = path / part
            if path.is_symlink():
                raise ValueError('symbolic link in manifest path')
        if not path.is_file():
            raise ValueError('listed file missing')
        digest = hashlib.sha256()
        with path.open('rb') as stream:
            for block in iter(lambda: stream.read(1024 * 1024), b''):
                digest.update(block)
        if digest.hexdigest() != expected:
            raise ValueError('listed file changed')
    return len(entries)


if __name__ == '__main__':
    try:
        if len(sys.argv) > 2:
            raise ValueError('usage: python verify-validation-bundle.py [bundle-directory]')
        count = verify(Path(sys.argv[1]) if len(sys.argv) == 2 else Path(__file__).resolve().parent)
        print(f'Bundle integrity verified: {count} listed files')
    except (ValueError, OSError, json.JSONDecodeError) as error:
        print(f'Bundle verification failed: {error}', file=sys.stderr)
        sys.exit(1)
