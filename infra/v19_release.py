#!/usr/bin/env python3
"""Đóng gói release GHCR theo digest; chỉ chạy sau khi CI và Trivy đã PASS."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parent.parent
IMAGES = ('core', 'worker', 'ai', 'frontend')
COMPOSE_FILES = ('docker-compose.yml', 'docker-compose.microservices.yml',
                 'docker-compose.staging.yml', 'docker-compose.staging-bootstrap.yml')


def fingerprint(paths):
    h = hashlib.sha256()
    for path in sorted(paths):
        h.update(str(path.relative_to(ROOT)).encode() + b'\0')
        h.update(hashlib.sha256(path.read_bytes()).digest())
    return h.hexdigest()


def compatibility():
    # Không tự rollback ứng dụng trên schema hoặc topology mới chưa được đánh giá.
    sql = [p for base in ('backend', 'services/worker', 'services/ai')
           for p in (ROOT / base / 'src/main/resources').rglob('*.sql')]
    if not sql:
        raise ValueError('Không tìm thấy Flyway migration')
    return {'schema': fingerprint(sql),
            'compose': fingerprint([ROOT / 'infra' / f for f in COMPOSE_FILES])}


def docker(*args):
    return subprocess.check_output(['docker', *args], text=True).strip()


def main():
    repo = os.environ['GITHUB_REPOSITORY'].lower()
    sha = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    if not re.fullmatch(r'[a-z0-9_.-]+/[a-z0-9_.-]+', repo) or not re.fullmatch(r'[0-9a-f]{40}', sha):
        raise ValueError('Repository hoặc commit SHA không hợp lệ')
    manifest = {'version': 1, 'repository': repo, 'commit': sha,
                'compatibility': compatibility(), 'google_client_id': os.getenv('GOOGLE_CLIENT_ID', ''), 'images': {}}
    for role in IMAGES:
        namespace = f'ghcr.io/{repo}/{role}'
        tag = f'{namespace}:sha-{sha}'
        docker('tag', f'relic-{role}:scan', tag)
        docker('push', tag)
        refs = json.loads(docker('image', 'inspect', '--format', '{{json .RepoDigests}}', tag))
        matches = [r for r in refs if re.fullmatch(re.escape(namespace) + r'@sha256:[0-9a-f]{64}', r)]
        if len(matches) != 1:
            raise RuntimeError(f'Không xác định được duy nhất digest của {role}')
        manifest['images'][role] = matches[0]
    # Chỉ công bố manifest khi cả bốn push hoàn tất. Không dùng tag latest.
    (ROOT / 'release.json').write_text(json.dumps(manifest, indent=2) + '\n')
    print('Release manifest:', sha)


if __name__ == '__main__':
    main()
