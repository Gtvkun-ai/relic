#!/usr/bin/env python3
"""Deploy staging riêng biệt, không build trên VPS, không xóa volume hay rollback schema."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
import urllib.request
import urllib.parse
from v19_release import IMAGES, COMPOSE_FILES, ROOT, compatibility

PROJECT = 'relic-staging'
ROLES = {'backend': 'core', 'frontend': 'frontend', 'notification-service': 'worker',
         'analytics-service': 'worker', 'ai-service': 'ai'}


def validate_manifest(data):
    repo = data.get('repository', '')
    if data.get('version') != 1 or not re.fullmatch(r'[a-z0-9_.-]+/[a-z0-9_.-]+', repo):
        raise ValueError('Manifest không hợp lệ')
    if not re.fullmatch(r'[0-9a-f]{40}', data.get('commit', '')):
        raise ValueError('Commit không hợp lệ')
    if set(data.get('images', {})) != set(IMAGES):
        raise ValueError('Manifest thiếu image')
    for role, ref in data['images'].items():
        if not re.fullmatch(re.escape(f'ghcr.io/{repo}/{role}') + r'@sha256:[0-9a-f]{64}', ref):
            raise ValueError('Chỉ chấp nhận GHCR digest đúng namespace')
    if data.get('compatibility') != compatibility():
        raise ValueError('Manifest không khớp schema/Compose trong checkout hiện tại')
    return data


def guard_transition(previous, candidate):
    if previous and (previous['repository'] != candidate['repository'] or
                     previous['compatibility'] != candidate['compatibility']):
        raise ValueError('Thay đổi schema/topology/repo: cần kế hoạch migration và rollback riêng')


def atomic_json(path, data):
    # Ghi state trước/sau deploy một cách nguyên tử, không chứa secret.
    with tempfile.NamedTemporaryFile(mode='w', dir=path.parent, delete=False) as f:
        json.dump(data, f, indent=2)
        f.flush()
        os.fsync(f.fileno())
        tmp = f.name
    os.replace(tmp, path)


class Stage:
    def __init__(self, envfile, manifest, ai=False):
        self.manifest = manifest
        self.ai = ai
        # Không kế thừa biến Compose/DB tùy tiện của runner; secret đọc từ env file ngoài repo.
        self.env = {k: v for k, v in os.environ.items() if k in
                    ('PATH', 'HOME', 'DOCKER_CONFIG', 'XDG_RUNTIME_DIR', 'LANG', 'SSL_CERT_FILE', 'SSL_CERT_DIR')}
        self.env.update({f'RELIC_{k.upper()}_IMAGE': v for k, v in manifest['images'].items()})
        self.base = ['docker', 'compose', '--project-name', PROJECT, '--env-file', str(envfile)]
        self.files = [ROOT / 'infra' / f for f in COMPOSE_FILES[:3]]
        self.profiles = ['--profile', 'app', '--profile', 'distributed'] + (['--profile', 'ai'] if ai else [])

    def run(self, *args, capture=False, bootstrap=False):
        files = self.files + ([ROOT / 'infra' / COMPOSE_FILES[3]] if bootstrap else [])
        cmd = self.base + [x for f in files for x in ('-f', str(f))] + self.profiles + list(args)
        return subprocess.run(cmd, env=self.env, cwd=ROOT / 'infra', check=True, text=True,
                              stdout=subprocess.PIPE if capture else None,
                              stderr=subprocess.PIPE if capture else None).stdout

    def validate(self):
        # config có secret: chỉ đọc vào RAM, không in ra log hay ghi artifact.
        cfg = json.loads(self.run('config', '--format', 'json', capture=True))['services']
        for name, service in cfg.items():
            for port in service.get('ports', []):
                if name != 'frontend' or port.get('host_ip') != '127.0.0.1' or int(port['target']) != 80:
                    raise ValueError(f'Port công khai không hợp lệ: {name}')
            if name in ROLES and (service.get('build') or service.get('image') != self.manifest['images'][ROLES[name]]):
                raise ValueError(f'Image/build không khớp manifest: {name}')
        for name in ('backend', 'frontend', 'notification-service', 'analytics-service'):
            if name not in cfg:
                raise ValueError(f'Thiếu service {name}')
        ports = cfg['frontend'].get('ports', [])
        if len(ports) != 1:
            raise ValueError('Frontend phải có đúng một loopback port')
        self.port = int(ports[0]['published'])
        env = cfg['backend']['environment']
        notice = cfg['notification-service']['environment']
        stats = cfg['analytics-service']['environment']
        secrets = [env.get(k, '') for k in ('SPRING_DATASOURCE_PASSWORD', 'REDIS_PASSWORD', 'RABBITMQ_PASSWORD',
                   'RELIC_JWT_SECRET', 'RELIC_NOTIFICATION_TOKEN', 'RELIC_ANALYTICS_TOKEN', 'RELIC_BOOTSTRAP_ADMIN_PASSWORD')]
        secrets += [notice.get('SPRING_DATASOURCE_PASSWORD', ''), stats.get('SPRING_DATASOURCE_PASSWORD', '')]
        if self.ai:
            secrets += [env.get('RELIC_AI_TOKEN', '')]
            if not cfg['ai-service']['environment'].get('OPENAI_API_KEY'):
                raise ValueError('AI profile thiếu API key')
        if env.get('GOOGLE_CLIENT_ID', '') != self.manifest.get('google_client_id', ''):
            raise ValueError('GOOGLE_CLIENT_ID staging phải khớp client ID public lúc build frontend')
        if (str(env.get('RELIC_AI_ENABLED', 'false')).lower() == 'true') != self.ai:
            raise ValueError('RELIC_AI_ENABLED phải khớp --ai')
        if any(len(s) < 24 or s.startswith(('relic-', 'relic_', 'admin-secret', 'change-me')) for s in secrets) or len(set(secrets)) != len(secrets):
            raise ValueError('Dùng secret ngẫu nhiên >=24 ký tự, riêng biệt; không dùng default local')
        if len(env['RELIC_JWT_SECRET']) < 32 or not env.get('RELIC_BOOTSTRAP_ADMIN_EMAIL'):
            raise ValueError('JWT >=32 ký tự và admin staging riêng')
        url = urllib.parse.urlsplit(env.get('RELIC_FRONTEND_URL', ''))
        origin = f'{url.scheme}://{url.netloc}'
        if (url.scheme != 'https' or not url.hostname or url.username or url.password or url.path not in ('', '/')
                or url.query or url.fragment or env.get('RELIC_CORS_ALLOWED_ORIGINS') != origin
                or env.get('VNPAY_RETURN_URL') != origin + '/api/v1/payments/vnpay/return'):
            raise ValueError('Frontend HTTPS origin, CORS và VNPay return URL phải đồng nhất')
        if env.get('VNPAY_PAY_URL') != 'https://sandbox.vnpayment.vn/paymentv2/vpcpay.html':
            raise ValueError('Staging chỉ dùng VNPay sandbox')
        if str(notice.get('RELIC_MAIL_ENABLED')).lower() != 'false':
            raise ValueError('Staging phải tắt email thật')
        if any(str(e.get('RELIC_CONSUMERS_ENABLED', 'true')).lower() != 'true' for e in (notice, stats)):
            raise ValueError('Consumer staging phải bật sau bootstrap')

    def sql(self, service, query):
        return self.run('exec', '-T', service, 'sh', '-ec',
                        'psql -X -v ON_ERROR_STOP=1 -At -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "$1"',
                        'sh', query, capture=True).strip()

    def bootstrap(self):
        # Chỉ khởi tạo staging mới, không dùng cho DB V15/V16 đang có lịch sử.
        for kind in ('volume', 'ps'):
            cmd = ['docker', 'volume', 'ls', '-q'] if kind == 'volume' else ['docker', 'ps', '-aq']
            existing = subprocess.check_output(cmd + ['--filter', f'label=com.docker.compose.project={PROJECT}'], env=self.env, text=True)
            if existing.strip():
                raise RuntimeError('Bootstrap từ chối project đã có container/volume; đối soát thủ công')
        self.run('pull')
        self.run('up', '-d', '--no-build', '--wait', 'backend', 'kafka', bootstrap=True)
        self.run('stop', 'backend', bootstrap=True)
        self.run('up', '-d', '--no-build', '--wait', 'notification-service', 'analytics-service', bootstrap=True)
        self.run('stop', 'notification-service', 'analytics-service', bootstrap=True)
        for target, tables in {'notification-db': ['notification_intents'], 'analytics-db': ['analytics_events', 'analytics_rejected_records']}.items():
            for table in tables:
                if self.sql('postgres', f'select count(*) from {table}') != '0' or self.sql(target, f'select count(*) from {table}') != '0':
                    raise RuntimeError('Projection không rỗng: không tự động cutover')
            self.sql(target, 'insert into v16_cutover(id) values(1)')
        if self.sql('postgres', 'select mode from relic_deployment_mode where id=1') != 'monolith':
            raise RuntimeError('Core marker không hợp lệ')
        self.sql('postgres', "update relic_deployment_mode set mode='microservices' where id=1")

    def activate(self):
        apps = [k for k in ROLES if k != 'ai-service' or self.ai]
        self.run('pull', *apps)
        # Không recreate DB/broker khi deploy image app. Recreate Nginx sau Core để tránh DNS cũ.
        self.run('up', '-d', '--no-build', '--wait', '--wait-timeout', '240',
                 'postgres', 'redis', 'rabbitmq', 'kafka', 'notification-db', 'analytics-db')
        self.run('up', '-d', '--no-build', '--no-deps', '--wait', '--wait-timeout', '240',
                 '--force-recreate', *[k for k in apps if k != 'frontend'])
        self.run('up', '-d', '--no-build', '--no-deps', '--wait', '--wait-timeout', '60',
                 '--force-recreate', 'frontend')
        self.health()

    def health(self):
        # Health gate đi qua frontend reverse proxy và kiểm tra dữ liệu thật của Catalog/Analytics.
        base = f'http://127.0.0.1:{self.port}'
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            try:
                for path in ('/', '/api/v1/health', '/api/v1/products', '/api/v1/analytics/trending'):
                    with urllib.request.urlopen(base + path, timeout=5) as r:
                        if r.status != 200:
                            raise RuntimeError('HTTP health gate fail')
                        if path.endswith('/health') and json.load(r).get('status') != 'UP':
                            raise RuntimeError('Core không UP')
                print('PASS: frontend, Core, Catalog, Analytics health gate')
                return
            except (OSError, ValueError, RuntimeError):
                time.sleep(3)
        raise RuntimeError('Health gate timeout')


def deploy_locked(state, envfile, candidate, previous, stage, bootstrap, ai):
    current, pending = state / 'current.json', state / 'pending.json'
    # Nhật ký pending giữ lại khi bị kill/mất điện hoặc rollback không thành công.
    atomic_json(pending, candidate)
    try:
        if bootstrap:
            stage.bootstrap()
        stage.activate()
    except Exception:
        if previous:
            print('Deploy lỗi, rollback về digest đã nghiệm thu trước đó')
            rollback = Stage(envfile, previous, ai)
            rollback.validate()
            rollback.activate()
            pending.unlink()
            print('Rollback PASS; release mới vẫn FAIL')
        else:
            print('Bootstrap/deploy đầu tiên lỗi; giữ pending và volume để đối soát')
        raise
    if previous:
        atomic_json(state / 'previous.json', previous)
    atomic_json(current, candidate)
    pending.unlink()
    print('Deploy PASS:', candidate['commit'])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('manifest', type=Path)
    parser.add_argument('--bootstrap', action='store_true', help='Chỉ staging mới, tạo database và marker lần đầu')
    parser.add_argument('--ai', action='store_true')
    parser.add_argument('--check-config', action='store_true', help='Kiểm tra config, không chạy container hay ghi state')
    args = parser.parse_args()
    envfile = Path(os.environ['RELIC_STAGE_ENV_FILE']).resolve(strict=True)
    state = Path(os.environ['RELIC_STAGE_STATE_DIR']).resolve(strict=True)
    if not envfile.is_file() or not state.is_dir():
        raise ValueError('Env file/state directory không hợp lệ')
    for path in (envfile, state):
        if path.is_relative_to(ROOT) or path.stat().st_mode & 0o077 or path.stat().st_uid != os.getuid():
            raise ValueError('Env/state phải nằm ngoài repo, quyền 600/700')
    candidate = validate_manifest(json.loads(args.manifest.read_text()))
    stage = Stage(envfile, candidate, args.ai)
    stage.validate()
    if args.check_config:
        print('PASS: staging config, digest, ports, secret policy')
        return
    head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    if head != candidate['commit']:
        raise ValueError('Checkout đúng commit trong release.json trước khi deploy')
    current = state / 'current.json'
    pending = state / 'pending.json'
    import fcntl  # Deploy trên Linux; unit test policy chạy cả trên Windows.
    with (state / 'deploy.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        if pending.exists():
            raise RuntimeError('Có deploy chưa đối soát; không ghi đè pending.json')
        previous = validate_manifest(json.loads(current.read_text())) if current.exists() else None
        guard_transition(previous, candidate)
        if previous and previous.get('ai_enabled') != args.ai:
            raise ValueError('Đổi AI profile cần kế hoạch riêng')
        if bool(previous) == args.bootstrap:
            raise ValueError('Lần đầu cần --bootstrap; update không được bootstrap lại')
        env_hash = hashlib.sha256(envfile.read_bytes()).hexdigest()
        if previous and previous.get('env_hash') != env_hash:
            raise ValueError('Env staging đã đổi; cần đối soát và backup trước khi đổi config')
        candidate['ai_enabled'] = args.ai
        candidate['env_hash'] = env_hash
        deploy_locked(state, envfile, candidate, previous, stage, args.bootstrap, args.ai)


if __name__ == '__main__':
    main()
