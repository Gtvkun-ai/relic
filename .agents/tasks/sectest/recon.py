#!/usr/bin/env python3
"""recon.py — trinh sat be mat tan cong cua RELIC cuc bo.

LOCAL-ONLY: chi tro vao RELIC chay tren may cua BAN (local Docker).
KHONG tro vao VPS / VNPay that / host ban khong so huu.

Probe cac path THAT da xac minh tu controller RELIC + vai endpoint nhay cam.
Chi gan [!] khi mot thu LE RA phai bi khoa ma lai tra ve 200.
"""
from __future__ import annotations

import argparse

import requests

from _guard import DEFAULT_BACKEND, print_banner, require_localhost

TIMEOUT = 6

# (method, path, mo ta, sensitive)
# sensitive=True nghia la "neu 200 thi la van de" (le ra phai khoa/khong ton tai).
PROBES = [
    # --- Public hop le (200 la BINH THUONG) ---
    ("GET", "/api/v1/health", "Health public", False),
    ("GET", "/api/v1/products?size=12", "Catalog list public", False),
    ("GET", "/api/v1/collections", "Collections public", False),
    ("GET", "/api/v1/drops", "Drops public", False),
    # --- Auth-required (401/403 la DUNG) ---
    ("GET", "/api/v1/auth/me", "Thong tin user (yeu cau JWT)", False),
    ("POST", "/api/v1/assistant/recommend", "Assistant (yeu cau JWT)", False),
    ("GET", "/api/v1/orders", "Don hang cua toi (yeu cau JWT)", False),
    # --- Admin (401/403 la DUNG) ---
    ("GET", "/api/v1/orders/admin", "Admin orders (ADMIN/MERCHANT)", False),
    ("GET", "/api/v1/admin/products", "Admin products (ADMIN/MERCHANT)", False),
    ("GET", "/api/v1/admin/identity/users", "Admin users (ADMIN)", False),
    ("POST", "/api/v1/admin/graphql", "GraphQL admin (ADMIN/MERCHANT)", False),
    # --- Nhay cam: LE RA phai bi khoa tren cong 8080 ---
    ("GET", "/actuator", "Actuator root", True),
    ("GET", "/actuator/env", "Actuator env (bi mat/config)", True),
    ("GET", "/actuator/heapdump", "Actuator heapdump", True),
    ("GET", "/actuator/prometheus", "Actuator prometheus", True),
    ("GET", "/actuator/health", "Actuator health (phai o cong quan tri rieng)", True),
    # --- Swagger/OpenAPI: mac dinh BAT trong profile local (SWAGGER_ENABLED=true).
    #     200 o day la theo thiet ke demo, khong phai loi; script chi ghi chu.
    ("GET", "/swagger-ui.html", "Swagger UI (bat theo SWAGGER_ENABLED)", False),
    ("GET", "/v3/api-docs", "OpenAPI docs (bat theo SWAGGER_ENABLED)", False),
]


def probe(session: requests.Session, base: str, method: str, path: str):
    url = base + path
    try:
        resp = session.request(method, url, timeout=TIMEOUT, allow_redirects=False)
        return resp.status_code
    except requests.RequestException as exc:
        return f"ERR:{type(exc).__name__}"


def main() -> int:
    parser = argparse.ArgumentParser(description="RELIC local recon (localhost only)")
    parser.add_argument("--base-url", default=DEFAULT_BACKEND,
                        help="Mac dinh %(default)s; tu choi neu khong phai localhost")
    args = parser.parse_args()

    print_banner()
    base = require_localhost(args.base_url)
    print(f"[i] Trinh sat: {base}\n")

    session = requests.Session()
    findings = 0

    for method, path, desc, sensitive in PROBES:
        status = probe(session, base, method, path)
        tag = "[ ]"
        if sensitive:
            if status == 200:
                tag = "[!]"
                findings += 1
            elif isinstance(status, int) and status in (401, 403, 404):
                tag = "[+]"  # bi khoa dung
        else:
            if isinstance(status, int) and status < 500:
                tag = "[+]"
        print(f"{tag} {status!s:>10}  {method:<4} {path}")
        print(f"            {desc}")

    print()
    if findings:
        print(f"[!] {findings} endpoint nhay cam tra ve 200 — can khoa lai.")
    else:
        print("[+] Khong endpoint nhay cam nao lo ra. Actuator bi khoa tren 8080 dung nhu cau hinh.")
    print("[i] Ghi chu: Swagger/OpenAPI bat theo thiet ke demo (SWAGGER_ENABLED); "
          "dat SWAGGER_ENABLED=false tren production de tat.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
