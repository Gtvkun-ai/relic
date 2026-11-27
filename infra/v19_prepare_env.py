#!/usr/bin/env python3
"""Tạo cấu hình staging riêng tư, không ghi đè file cũ và không in secret."""
import argparse
import os
from pathlib import Path
import secrets
import urllib.parse

KEYS = ('POSTGRES_PASSWORD', 'RABBITMQ_PASSWORD', 'REDIS_PASSWORD', 'RELIC_JWT_SECRET',
        'RELIC_BOOTSTRAP_ADMIN_PASSWORD', 'RELIC_NOTIFICATION_TOKEN', 'RELIC_ANALYTICS_TOKEN',
        'RELIC_NOTIFICATION_DB_PASSWORD', 'RELIC_ANALYTICS_DB_PASSWORD', 'RELIC_AI_TOKEN',
        'RELIC_GRAFANA_PASSWORD')


def generate(template, origin, admin, client):
    url = urllib.parse.urlsplit(origin)
    if (url.scheme != 'https' or not url.hostname or url.username or url.password or
            url.path not in ('', '/') or url.query or url.fragment):
        raise ValueError('Origin phải là HTTPS origin, không chứa path hoặc credentials')
    if '@' not in admin or any(c.isspace() or c in '$#\'"\\' for c in admin + client + origin):
        raise ValueError('Admin/client/origin không hợp lệ cho env file')
    origin = origin.rstrip('/')
    values = {k: secrets.token_hex(32) for k in KEYS}
    values.update(RELIC_BOOTSTRAP_ADMIN_EMAIL=admin, RELIC_FRONTEND_URL=origin+'/',
                  RELIC_CORS_ALLOWED_ORIGINS=origin, VNPAY_RETURN_URL=origin+'/api/v1/payments/vnpay/return',
                  GOOGLE_CLIENT_ID=client, RELIC_MAIL_ENABLED='false', RELIC_AI_ENABLED='false',
                  VNPAY_TMN_CODE='', VNPAY_HASH_SECRET='', OPENAI_API_KEY='', RELIC_TRACE_SAMPLE_RATE='0.1')
    lines = []
    for line in template.splitlines():
        key = line.split('=', 1)[0]
        lines.append(key + '=' + values.pop(key) if key in values else line)
    lines += [f'{k}={v}' for k, v in values.items()]
    return '\n'.join(lines) + '\n'


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('output', type=Path)
    p.add_argument('--origin', required=True)
    p.add_argument('--admin-email', required=True)
    p.add_argument('--google-client-id', default='')
    a = p.parse_args()
    output = a.output.resolve()
    root = Path(__file__).resolve().parent.parent
    if output.is_relative_to(root):
        raise ValueError('Env phải nằm ngoài repo')
    content = generate((root/'infra/.env.example').read_text(), a.origin, a.admin_email, a.google_client_id)
    fd = os.open(output, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, 'w') as f:
        f.write(content)
    print('Đã tạo env riêng tư, xem tại host; không in hoặc commit secret.')


if __name__ == '__main__':
    main()
