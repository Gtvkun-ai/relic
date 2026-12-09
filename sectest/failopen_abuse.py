#!/usr/bin/env python3
"""failopen_abuse.py — chung minh luan diem #4: fail-open khi service phu qua tai.

LOCAL-ONLY: chi tro vao RELIC chay tren may cua BAN (local Docker).
KHONG tro vao VPS / VNPay that / host ban khong so huu.

Y tuong (xac minh tu CollectorAssistant.java + RemoteCallGuard.java):
  - Assistant goi AI qua RemoteCallGuard (circuit breaker + bulkhead 4 slot).
  - Khi AI loi/qua tai (hoac bi reject), assistant KHONG bao loi ma rot ve
    che do FILTER (loc bang PostgreSQL) -> mode = 'FILTER'/'NO_MATCH'/'NEED_CONTEXT'.
  - Checkout (cart -> /orders/checkout) KHONG phu thuoc AI -> van 2xx.

Kich ban:
  1) Flood POST /assistant/recommend dong thoi (ep bulkhead/circuit lam viec).
  2) Ngay sau do: cart -> checkout THAT -> phai van 201 (fail-open giu).
  3) Xac nhan assistant van tra mode FILTER (khong 5xx).

GHI CHU TRUNG THUC: mac dinh local RELIC_AI_ENABLED=false (application.yml),
nen ai==null va assistant LUON chay nhanh o che do FILTER — circuit breaker se
KHONG mo vi khong co loi goi AI. Day van chung minh fail-open (assistant khong
bao loi, checkout doc lap voi AI). De thay circuit breaker mo that su, bat
RELIC_AI_ENABLED=true + tro RELIC_AI_URL vao mot AI service dang loi/cham.
"""
from __future__ import annotations

import argparse
import asyncio

import aiohttp

from _guard import DEFAULT_BACKEND, print_banner, require_localhost

TIMEOUT = aiohttp.ClientTimeout(total=30)
GOOD_MODES = {"AI", "FILTER", "NO_MATCH", "NEED_CONTEXT"}


async def hammer(session: aiohttp.ClientSession, base: str, token: str, n: int):
    headers = {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}
    body = {"preference": "figure anime limited edition poster kaiju", "limitedOnly": False}

    async def one():
        try:
            async with session.post(base + "/api/v1/assistant/recommend",
                                    headers=headers, json=body) as r:
                data = {}
                try:
                    data = await r.json()
                except (aiohttp.ContentTypeError, ValueError):
                    pass
                return r.status, data.get("mode")
        except (aiohttp.ClientError, asyncio.TimeoutError) as exc:
            return f"ERR:{type(exc).__name__}", None

    return await asyncio.gather(*[one() for _ in range(n)])


async def checkout_flow(session: aiohttp.ClientSession, base: str, token: str, product_id: str):
    headers = {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}
    async with session.post(base + "/api/v1/cart/items", headers=headers,
                            json={"productId": product_id, "quantity": 1}) as r:
        cart_status = r.status
        await r.read()
    async with session.post(base + "/api/v1/orders/checkout", headers=headers) as r:
        checkout_status = r.status
        await r.read()
    return cart_status, checkout_status


async def assistant_once(session: aiohttp.ClientSession, base: str, token: str):
    headers = {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}
    body = {"preference": "figure anime poster", "limitedOnly": False}
    async with session.post(base + "/api/v1/assistant/recommend",
                            headers=headers, json=body) as r:
        data = {}
        try:
            data = await r.json()
        except (aiohttp.ContentTypeError, ValueError):
            pass
        return r.status, data.get("mode")


async def run(base: str, token: str, product_id: str | None, flood: int):
    connector = aiohttp.TCPConnector(limit=0)
    async with aiohttp.ClientSession(timeout=TIMEOUT, connector=connector) as session:
        print(f"[i] Flood {flood} request toi /assistant/recommend ...")
        results = await hammer(session, base, token, flood)
        statuses = [s for s, _ in results]
        ok = sum(1 for s in statuses if s == 200)
        server_err = sum(1 for s in statuses if isinstance(s, int) and s >= 500)
        modes = {}
        for s, m in results:
            if m:
                modes[m] = modes.get(m, 0) + 1
        print(f"    200={ok}  5xx={server_err}  modes={modes}")

        issues = 0

        # Assistant khong duoc tra 5xx duoi flood (fail-open, khong bao loi).
        if server_err:
            print(f"[!] Assistant tra {server_err} loi 5xx duoi flood — chua fail-open.")
            issues += 1
        else:
            print("[+] Assistant khong tra 5xx nao duoi flood.")

        # Sau flood: assistant van o che do hop le (FILTER/AI/...), khong error.
        a_status, a_mode = await assistant_once(session, base, token)
        if a_status == 200 and a_mode in GOOD_MODES:
            print(f"[+] Sau flood: assistant HTTP {a_status}, mode={a_mode} "
                  "(rot ve FILTER/degrade thay vi loi).")
        else:
            print(f"[!] Sau flood: assistant HTTP {a_status}, mode={a_mode} — bat thuong.")
            issues += 1

        # Checkout van phai 2xx (doc lap voi AI).
        if product_id:
            cart_status, checkout_status = await checkout_flow(session, base, token, product_id)
            if checkout_status in (200, 201):
                print(f"[+] Checkout van thanh cong (cart={cart_status}, "
                      f"checkout={checkout_status}) — fail-open giu: core doc lap voi AI.")
            elif checkout_status == 409:
                print(f"[i] Checkout 409 (cart={cart_status}) — het hang/da co don; "
                      "khong phai loi fail-open. Dung san pham con hang de xac nhan 2xx.")
            else:
                print(f"[!] Checkout tra {checkout_status} (cart={cart_status}) — "
                      "core bi keo nga theo service phu?")
                issues += 1
        else:
            print("[i] Bo qua buoc checkout: khong co --product-id.")

        return issues


def main() -> int:
    parser = argparse.ArgumentParser(description="RELIC fail-open abuse (localhost only)")
    parser.add_argument("--base-url", default=DEFAULT_BACKEND)
    parser.add_argument("--customer-token", required=True, help="Bearer token CUSTOMER")
    parser.add_argument("--product-id", default=None,
                        help="(Khuyen nghi) UUID san pham CON HANG de checkout that sau flood")
    parser.add_argument("--flood", type=int, default=60, help="So request flood (mac dinh 60)")
    args = parser.parse_args()

    print_banner()
    base = require_localhost(args.base_url)
    print(f"[i] Target: {base}")
    print("[i] GHI CHU: mac dinh local RELIC_AI_ENABLED=false -> assistant chay che do "
          "FILTER, circuit breaker khong mo. Van chung minh fail-open (assistant khong loi, "
          "checkout doc lap).\n")

    issues = asyncio.run(run(base, args.customer_token, args.product_id, args.flood))

    print()
    if issues:
        print("[!] Fail-open chua duoc giu tron ven (xem muc [!] tren).")
        return 1
    print("[+] Luan diem #4 giu vung: service phu bi flood khong lam assistant loi "
          "(rot ve FILTER) va khong keo checkout nga theo.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
