#!/usr/bin/env python3
"""Nghiệm thu local V18: scrape, trace HTTP liên service, tùy chọn phá lỗi Analytics."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import time
import urllib.parse
import urllib.request
import urllib.error

ROOT = Path(__file__).resolve().parent
COMPOSE = ["docker", "compose", "-f", "docker-compose.yml", "-f", "docker-compose.microservices.yml",
           "-f", "docker-compose.observability.yml", "--profile", "app", "--profile", "mail",
           "--profile", "distributed", "--profile", "observe"]
API = 'http://127.0.0.1:' + os.getenv('BACKEND_PORT','8080')
PROM = 'http://127.0.0.1:' + os.getenv('RELIC_PROMETHEUS_PORT','9090')
JAEGER = 'http://127.0.0.1:' + os.getenv('RELIC_JAEGER_PORT','16686')


def get(url):
    try:
        with urllib.request.urlopen(url, timeout=8) as r:
            return r.status, r.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()


def data(url):
    status, body = get(url)
    assert status == 200, f'HTTP {status}: {url}'
    return json.loads(body)


def query(expr):
    return data(PROM + '/api/v1/query?' + urllib.parse.urlencode({'query': expr}))['data']['result']


def eventually(fn, timeout=90):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            if fn(): return
        except (OSError, AssertionError, KeyError, ValueError):
            pass
        time.sleep(2)
    raise AssertionError('Không đạt điều kiện trong thời gian nghiệm thu: ' + fn.__name__)


def metrics_ready():
    up = query('up{job="relic-required"}')
    return {r['metric']['component'] for r in up if float(r['value'][1]) == 1} == {'core','notification','analytics'} and bool(query('relic_outbox_pending'))


def multi_service_trace():
    # Gọi public read API; không ghi đơn hàng hay thông tin tài khoản.
    assert get(API+'/api/v1/analytics/trending')[0] == 200
    response = data(JAEGER+'/api/traces?'+urllib.parse.urlencode({'service':'relic-backend','lookback':'10m','limit':50}))
    for trace in response.get('data', []):
        names = {p.get('serviceName') for p in trace.get('processes', {}).values()}
        if {'relic-backend','relic-analytics'} <= names: return True
    return False


def compose(*args):
    subprocess.run(COMPOSE+list(args), cwd=ROOT, check=True)


def fault():
    compose('stop','analytics-service')
    try:
        for _ in range(5): assert get(API+'/api/v1/analytics/trending')[0] == 503
        assert get(API+'/api/v1/health')[0] == 200
        eventually(lambda: any(float(r['value'][1]) == 1 for r in query('relic_remote_circuit_state{service="analytics"}')), 45)
        print('PASS: Circuit OPEN; Core health vẫn UP')
    finally:
        compose('up','-d','--wait','analytics-service')
    eventually(lambda: get(API+'/api/v1/analytics/trending')[0] == 200)
    # Hai request thành công để hoàn thành HALF_OPEN.
    assert get(API+'/api/v1/analytics/trending')[0] == 200
    eventually(lambda: any(float(r['value'][1]) == 0 for r in query('relic_remote_circuit_state{service="analytics"}')), 45)
    print('PASS: Analytics phục hồi, Circuit CLOSED')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--local-only', action='store_true', required=True)
    parser.add_argument('--fault', action='store_true', help='Tạm dừng Analytics local rồi tự bật lại')
    args = parser.parse_args()
    eventually(metrics_ready)
    print('PASS: Prometheus 3/3 required targets UP và có Outbox metrics')
    assert get(API+'/actuator/prometheus')[0] in (401,403,404)
    print('PASS: Không truy cập Actuator qua API port')
    eventually(multi_service_trace,120)
    print('PASS: Jaeger có trace cùng lúc Core và Analytics')
    if args.fault: fault()
