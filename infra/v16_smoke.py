#!/usr/bin/env python3
"""E2E phá lỗi có chủ đích: chỉ chạy local/staging, không chạy production."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import time
import urllib.request
import urllib.error
import uuid
from v16_cutover import COMPOSE, ROOT


def compose(*args):
    subprocess.run(COMPOSE + list(args), cwd=ROOT, check=True)


def request(method, path, token=None, body=None, expected=200):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(BASE + path, data=None if body is None else json.dumps(body).encode(),
                                 headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=15) as response:
            code, raw = response.status, response.read()
    except urllib.error.HTTPError as error:
        code, raw = error.code, error.read()
    if code != expected:
        raise AssertionError(f"{method} {path}: expected {expected}, got {code}: {raw[:300]!r}")
    return json.loads(raw) if raw and code < 400 else None


def await_value(fn, timeout=75):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        value = fn()
        if value:
            return value
        time.sleep(1)
    raise AssertionError("Projection chưa cập nhật sau timeout")


def register():
    return request("POST", "/api/v1/auth/register", body={"email": f"v16-{uuid.uuid4()}@example.com", "password": "smoke-test-123"}, expected=201)


def main():
    admin = request("POST", "/api/v1/auth/login", body={"email": os.environ["V16_ADMIN_EMAIL"], "password": os.environ["V16_ADMIN_PASSWORD"]})["accessToken"]
    buyer = register(); other = register(); token = buyer["accessToken"]
    collections = request("GET", "/api/v1/collections")
    assert collections, "Cần ít nhất một collection active"
    product = request("POST", "/api/v1/admin/products", admin, {"slug": "v16-" + str(uuid.uuid4()), "name": "V16 smoke product", "description": "Local synthetic test", "price": 100000, "collectionSlug": collections[0]["slug"], "editionSize": 10}, 201)["id"]
    request("POST", f"/api/v1/admin/inventory/{product}/initialize", admin, {"onHand": 10})
    # Không có service token thì không được tra email, dù biết ID người dùng.
    request("GET", f"/internal/v1/notification/email/{buyer['account']['id']}", expected=401)
    compose("stop", "notification-service", "analytics-service")
    try:
        request("GET", "/api/v1/health")
        request("GET", "/api/v1/me/notices", token, expected=503)
        request("GET", "/api/v1/analytics/trending", expected=503)
        for _ in range(2):
            request("POST", f"/api/v1/analytics/views/{product}", token, expected=202)
        request("POST", "/api/v1/cart/items", token, {"productId": product, "quantity": 2})
        order = request("POST", "/api/v1/orders/checkout", token, expected=201)["orderId"]
        confirmed = request("POST", f"/api/v1/orders/{order}/confirm", admin)
        assert confirmed["status"] == "CONFIRMED", "Checkout/confirm phải hoạt động khi hai worker tắt"
    finally:
        compose("up", "-d", "--wait", "notification-service", "analytics-service")
    def notices():
        rows = request("GET", "/api/v1/me/notices", token)
        matches = [n for n in rows if n["orderId"] == order and n["type"] == "ORDER_CONFIRMED"]
        return matches or None
    found = await_value(notices)
    assert len(found) == 1
    notice_id = found[0]["id"]
    request("PATCH", f"/api/v1/me/notices/{notice_id}/read", other["accessToken"], expected=404)
    assert request("PATCH", f"/api/v1/me/notices/{notice_id}/read", token)["read"]
    def rank():
        rows = request("GET", "/api/v1/analytics/trending?limit=20")
        return next((r for r in rows if r["productId"] == product and r["confirmedUnits"] == 2 and r["views"] == 1), None)
    result = await_value(rank)
    assert result["score"] == 11
    print("PASS: Core checkout khi worker tắt; RabbitMQ/Kafka phục hồi; notice ownership; dedup view; trending")


if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--local-only",action="store_true")
    parser.add_argument("--base",default="http://localhost:8080")
    args=parser.parse_args()
    if not args.local_only:
        parser.error("Chỉ chạy trên stack demo với --local-only")
    BASE=args.base.rstrip("/")
    main()
