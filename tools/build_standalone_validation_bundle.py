#!/usr/bin/env python3
"""Build a portable DevFlow development-validation bundle, not a deployment release."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
RECOVERY = ('compose.validation.yml', 'compose.isolated-db.yml', 'compose.module-migration.yml', 'compose.isolated-web.yml', 'install-isolated.py', 'nginx.team-https.conf', 'linux-validation.sh', 'mysql-recovery.md', 'backup-mysql.sh', 'restore-mysql.sh',
            'attachment_archive.py', 'restore_point.py', 'isolated_restore_point.py', 'generate-isolation-config.py')


def assert_empty(output):
    if output.is_symlink() or (output.exists() and (not output.is_dir() or any(output.iterdir()))):
        raise ValueError('输出目录必须不存在或为空。')


def tool(name):
    executable = shutil.which(name)
    if not executable:
        raise RuntimeError(f'找不到构建工具：{name}')
    return executable


def digest(path):
    result = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            result.update(block)
    return result.hexdigest()


def source_snapshot(git, root, output):
    """Fingerprint tracked and non-ignored untracked files, including the Git index."""
    head = subprocess.run([git, 'rev-parse', 'HEAD'], cwd=root, capture_output=True, check=True).stdout.strip()
    index = subprocess.run([git, 'ls-files', '--stage', '-z'], cwd=root, capture_output=True, check=True).stdout
    names = subprocess.run([git, 'ls-files', '--cached', '--others', '--exclude-standard', '-z'],
                           cwd=root, capture_output=True, check=True).stdout
    result = hashlib.sha256(head + b'\0' + index)
    for name in sorted(set(names.split(b'\0')) - {b''}):
        path = root / os.fsdecode(name)
        if path.absolute().is_relative_to(output):
            continue
        result.update(len(name).to_bytes(8, 'big'))
        result.update(name)
        if path.is_symlink():
            value = os.fsencode(os.readlink(path))
            result.update(b'L' + len(value).to_bytes(8, 'big') + value)
        elif path.is_file():
            result.update(b'F' + bytes.fromhex(digest(path)))
        elif not path.exists():
            result.update(b'D')
        else:
            raise RuntimeError('无法确认源文件类型；不生成验证包。')
    return result.hexdigest()


def build(output, root=ROOT):
    root = Path(root).resolve(strict=True)
    output = Path(output).absolute()
    if output.resolve().is_relative_to((root / 'devflow-web/dist').resolve()):
        raise ValueError('输出目录不能位于前端构建产物内。')
    assert_empty(output)
    git, maven, pnpm = (tool(name) for name in ('git', 'mvn', 'pnpm'))
    head = subprocess.run([git, 'rev-parse', 'HEAD'], cwd=root, text=True, encoding='utf-8',
                          capture_output=True, check=True).stdout.strip()
    dirty = bool(subprocess.run([git, 'status', '--porcelain', '--untracked-files=normal'], cwd=root,
                                text=True, encoding='utf-8', capture_output=True, check=True).stdout)
    snapshot = source_snapshot(git, root, output)
    head_after = subprocess.run([git, 'rev-parse', 'HEAD'], cwd=root, text=True, encoding='utf-8',
                                capture_output=True, check=True).stdout.strip()
    dirty_after = bool(subprocess.run([git, 'status', '--porcelain', '--untracked-files=normal'], cwd=root,
                                      text=True, encoding='utf-8', capture_output=True, check=True).stdout)
    if head_after != head or dirty_after != dirty:
        raise RuntimeError('记录 Git 状态期间工作区发生变化，请重新构建。')
    subprocess.run([maven, '-q', '-pl', 'devflow-app', '-am', '-DskipTests', 'package'], cwd=root, check=True)
    environment = os.environ.copy()
    environment.update({'VITE_LOCAL_AUTH': 'true', 'VITE_OIDC_AUTHORITY': '', 'VITE_OIDC_CLIENT_ID': '',
                        'VITE_OIDC_SCOPE': '', 'VITE_MSGFLOW_ORIGIN': ''})
    subprocess.run([pnpm, 'build'], cwd=root / 'devflow-web', env=environment, check=True)
    jar = root / 'devflow-app/target/devflow-app-1.0.0-SNAPSHOT.jar'
    dist = root / 'devflow-web/dist'
    if not jar.is_file() or not (dist / 'index.html').is_file():
        raise RuntimeError('构建产物不完整。')
    frontend = (root / 'devflow-web/deploy/Dockerfile').read_text(encoding='utf-8')
    backend = (root / 'devflow-app/deploy/Dockerfile').read_text(encoding='utf-8')
    front_marker = 'COPY dist/ /usr/share/nginx/html/'
    back_marker = 'ARG APP_JAR=target/devflow-app-1.0.0-SNAPSHOT.jar'
    if front_marker not in frontend or back_marker not in backend:
        raise RuntimeError('镜像构建契约已变化。')
    if source_snapshot(git, root, output) != snapshot:
        raise RuntimeError('构建期间 Git 或源码发生变化，请重新构建。')
    assert_empty(output)
    output.mkdir(parents=True, exist_ok=True)
    (output / 'deploy').mkdir()
    (output / 'docs').mkdir()
    shutil.copy2(jar, output / 'devflow-app.jar')
    shutil.copytree(dist, output / 'web')
    shutil.copy2(root / 'devflow-web/deploy/nginx.conf', output / 'deploy/nginx.conf')
    for name in RECOVERY:
        shutil.copy2(root / 'deploy' / name, output / 'deploy' / name)
    shutil.copy2(root / 'docs/architecture/2026-12-04-tenant-module-migration.md', output / 'docs/database-migration.md')
    shutil.copy2(root / 'tools/verify-validation-bundle.py', output / 'verify-validation-bundle.py')
    shutil.copy2(root / 'deploy/README.validation-bundle.md', output / 'README.md')
    (output / 'deploy/frontend.Dockerfile').write_text(frontend.replace(front_marker, 'COPY web/ /usr/share/nginx/html/'), encoding='utf-8')
    (output / 'deploy/backend.Dockerfile').write_text(backend.replace(back_marker, 'ARG APP_JAR=devflow-app.jar'), encoding='utf-8')
    if source_snapshot(git, root, output) != snapshot:
        raise RuntimeError('复制期间 Git 或源码发生变化；输出目录不包含有效清单，请清理后重新构建。')
    files = [{'path': path.relative_to(output).as_posix(), 'sha256': digest(path)}
             for path in sorted(output.rglob('*')) if path.is_file()]
    manifest = {'purpose': 'standalone-development-validation', 'gitHead': head, 'dirty': dirty,
                'backendTests': 'not-run', 'files': files}
    (output / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(f'开发验证包：{output}')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output_directory')
    args = parser.parse_args()
    try:
        build(args.output_directory)
    except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError) as error:
        print(f'构建失败：{error}', file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
