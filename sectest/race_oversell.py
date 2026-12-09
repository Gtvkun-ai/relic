#!/usr/bin/env python3
"""race_oversell.py — chung minh luan diem #1: khong oversell duoi checkout dua nhau.

LOCAL-ONLY: chi tro vao RELIC chay tren may cua BAN (local Docker).
KHONG tro vao VPS / VNPay that / host ban khong so huu.

Flow THAT (xac minh tu CartController + OrderingController):
  moi worker:  POST /api/v1/cart/items {productId, quantity}
               -> POST /api/v1/orders/checkout   (checkout DOC gio hien tai, body rong)
Dem HTTP 201 (thanh cong) vs 409 (conflict / het hang / optimistic lock).
Neu so thanh cong > ton kho kha dung  -> [!] OVERSOLD (luan diem gay).
Neu <= ton kho                        -> [+] optimistic lock (@Version) giu vung.

Checkout tra 201 CREATED khi thanh cong; 409 CONFLICT khi INSUFFICIENT_STOCK /
CONCURRENT_MODIFICATION / het hang (xac minh tu OrderingExceptionHandler).
"""
from __future__ import annotations

import argparse
import asyncio

import aiohttp

from _guard import DEFAULT_BACKEND, print_banner, require_localhost

TIMEOUT = aiohttp.ClientTimeout(total=20)


async def one_worker(session: aiohttp.ClientSession, base: str, token: str,
                     product_id: str, quantity: int, gate: asyncio.Event):
    headers = {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}
    result = {"cart": None, "checkout": None, "error": None}
    try:
        # 1) Nap gio truoc (ngoai vung dua) de checkout chi con viec doc gio.
        async with session.post(base + "/api/v1/cart/items", headers=headers,
                                json={"productId": product_id, "quantity": quantity}) as r:
            result["cart"] = r.status
            await r.read()
        if result["cart"] not in (200, 201):
            return result
        # 2) Dong bo tat ca worker roi checkout cung luc -> tao dua that su.
        await gate.wait()
        async with session.post(base + "/api/v1/orders/checkout", headers=headers) as r:
            result["checkout"] = r.status
            await r.read()
    except aiohttp.ClientError as exc:
        result["error"] = f"{type(exc).__name__}: {exc}"
    except asyncio.TimeoutError:
        result["error"] = "timeout"
    return result


async def run(base: str, tokens: list[str], product_id: str, quantity: int, stock: int):
    gate = asyncio.Event()
    connector = aiohttp.TCPConnector(limit=0)
    async with aiohttp.ClientSession(timeout=TIMEOUT, connector=connector) as session:
        tasks = [asyncio.create_task(one_worker(session, base, t, product_id, quantity, gate))
                 for t in tokens]
        await asyncio.sleep(0.3)  # cho moi worker nap gio xong
        gate.set()                 # mo cong: checkout dong loat
        return await asyncio.gather(*tasks)


def main() -> int:
    parser = argparse.ArgumentParser(description="RELIC oversell race (localhost only)")
    parser.add_argument("--base-url", default=DEFAULT_BACKEND)
    parser.add_argument("--product-id", required=True, help="UUID san pham ton kho thap")
    parser.add_argument("--quantity", type=int, default=1, help="So luong moi worker mua")
    parser.add_argument("--stock", type=int, required=True,
                        help="Ton kho kha dung hien tai cua san pham (de so sanh)")
    parser.add_argument("--token", action="append", default=[], dest="tokens",
                        help="Bearer token CUSTOMER (lap lai nhieu lan cho nhieu worker)")
    args = parser.parse_args()

    print_banner()
    base = require_localhost(args.base_url)

    if len(args.tokens) < 2:
        print("[x] Can >= 2 token CUSTOMER khac nhau de tao dua. Dung --token nhieu lan.")
        return 2

    print(f"[i] Target        : {base}")
    print(f"[i] Product       : {args.product_id}")
    print(f"[i] Workers       : {len(args.tokens)} (quantity={args.quantity} moi worker)")
    print(f"[i] Ton kho khai  : {args.stock}\n")

    results = asyncio.run(run(base, args.tokens, args.product_id, args.quantity, args.stock))

    success = sum(1 for r in results if r["checkout"] in (200, 201))
    conflict = sum(1 for r in results if r["checkout"] == 409)
    errors = [r for r in results if r["error"]]
    units_sold = success * args.quantity

    for i, r in enumerate(results):
        print(f"  worker#{i}: cart={r['cart']} checkout={r['checkout']}"
              + (f" error={r['error']}" if r["error"] else ""))

    print()
    print(f"[i] Checkout 2xx thanh cong : {success}  (= {units_sold} don vi)")
    print(f"[i] Checkout 409 conflict   : {conflict}")
    if errors:
        print(f"[i] Loi mang/timeout        : {len(errors)}")

    print()
    if units_sold > args.stock:
        print(f"[!] OVERSOLD: ban {units_sold} don vi > ton kho {args.stock}. "
              "Luan diem #1 (@Version/optimistic lock) KHONG giu.")
        return 1
    print(f"[+] Khong oversell: {units_sold} don vi <= ton kho {args.stock}. "
          "Optimistic lock (@Version) + source_cart_id UNIQUE giu vung duoi dua.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
