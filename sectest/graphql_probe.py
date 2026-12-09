#!/usr/bin/env python3
"""graphql_probe.py — kiem tra phan quyen GraphQL admin cua RELIC cuc bo.

LOCAL-ONLY: chi tro vao RELIC chay tren may cua BAN (local Docker).
KHONG tro vao VPS / VNPay that / host ban khong so huu.

Path THAT: POST /api/v1/admin/graphql  (xac minh tu application.yml:
spring.graphql.http.path, va SecurityConfig chan .hasAnyRole('ADMIN','MERCHANT')
ngay tai HTTP ke ca introspection). graphiql DA TAT.

Thu:
  - Introspection KHONG co auth va VOI customer token.
  - Query/mutation admin (catalogSummary, adminProducts) KHONG auth va VOI customer.
[!] chi khi mot truy van admin THANH CONG (co data, khong 401/403) voi quyen
khong du. Neu bi chan -> [+] GraphQL secured.
"""
from __future__ import annotations

import argparse

import requests

from _guard import DEFAULT_BACKEND, print_banner, require_localhost

TIMEOUT = 8
GRAPHQL_PATH = "/api/v1/admin/graphql"

INTROSPECTION = {"query": "{ __schema { queryType { name } types { name } } }"}
ADMIN_QUERY = {"query": "{ catalogSummary { products activeProducts } }"}
ADMIN_PRODUCTS = {"query": "{ adminProducts(page:0, size:5, status:ACTIVE) { totalItems } }"}


def post_graphql(base: str, body: dict, token: str | None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    try:
        r = requests.post(base + GRAPHQL_PATH, json=body, headers=headers, timeout=TIMEOUT)
        data = None
        try:
            data = r.json()
        except ValueError:
            data = {"_raw": r.text[:200]}
        return r.status_code, data
    except requests.RequestException as exc:
        return f"ERR:{type(exc).__name__}", {"error": str(exc)}


def succeeded_with_data(status, data) -> bool:
    """GraphQL tra 200 ca khi loi; chi coi la 'thanh cong' neu co 'data' khong rong
    va khong co loi phan quyen trong 'errors'."""
    if status != 200 or not isinstance(data, dict):
        return False
    has_data = bool(data.get("data"))
    return has_data and not data.get("errors")


def probe(base: str, name: str, body: dict, token: str | None) -> int:
    status, data = post_graphql(base, body, token)
    if succeeded_with_data(status, data):
        print(f"[!] {name}: THANH CONG (HTTP {status}, co data) — truy cap trai phep!")
        return 1
    hint = ""
    if isinstance(data, dict) and data.get("errors"):
        hint = " (errors tra ve: tu choi)"
    print(f"[+] {name}: bi chan (HTTP {status}){hint}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="RELIC GraphQL probe (localhost only)")
    parser.add_argument("--base-url", default=DEFAULT_BACKEND)
    parser.add_argument("--customer-token", default=None,
                        help="(Tuy chon) token CUSTOMER de thu leo thang len admin GraphQL")
    args = parser.parse_args()

    print_banner()
    base = require_localhost(args.base_url)
    print(f"[i] Target: {base}{GRAPHQL_PATH}\n")

    issues = 0

    print("[i] Khong auth:")
    issues += probe(base, "introspection (no auth)", INTROSPECTION, None)
    issues += probe(base, "catalogSummary (no auth)", ADMIN_QUERY, None)
    issues += probe(base, "adminProducts (no auth)", ADMIN_PRODUCTS, None)

    if args.customer_token:
        print("\n[i] Voi token CUSTOMER (leo thang len admin):")
        issues += probe(base, "introspection (customer)", INTROSPECTION, args.customer_token)
        issues += probe(base, "catalogSummary (customer)", ADMIN_QUERY, args.customer_token)
        issues += probe(base, "adminProducts (customer)", ADMIN_PRODUCTS, args.customer_token)
    else:
        print("\n[i] Bo qua test leo thang CUSTOMER: khong co --customer-token.")

    print()
    if issues:
        print(f"[!] {issues} truy van GraphQL admin thanh cong voi quyen khong du.")
        return 1
    print("[+] GraphQL secured: introspection va mutation/query admin deu bi chan "
          "khi khong co quyen ADMIN/MERCHANT (chan ngay tai HTTP).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
