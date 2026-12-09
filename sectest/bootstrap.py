#!/usr/bin/env python3
"""bootstrap.py — chuan bi token/id/order cho ca bo sectest (localhost only).

LOCAL-ONLY: chi tro vao RELIC chay tren may cua BAN (local Docker).
KHONG tro vao VPS / VNPay that / host ban khong so huu.

Muc dich: bo di viec juggle token/productId/orderId bang tay. Script nay:
  1) Dang ky (hoac dang nhap neu da ton tai) nhieu tai khoan CUSTOMER cua ban
     qua POST /api/v1/auth/register roi POST /api/v1/auth/login, lay 'accessToken'.
     Email mac dinh: sectest+1@relic.local ... (deterministic de chay lai nhieu lan).
  2) Lay catalog GET /api/v1/products?size=50, chon 1 san pham (uu tien
     limited-edition / editionSize nho neu co), in productId + slug.
  3) (Tuy chon) tao 1 don PENDING cho payment_forge: POST /api/v1/cart/items roi
     POST /api/v1/orders/checkout, lay orderId + subtotal (OrderingModels.OrderView).
  4) Ghi tat ca ra sectest\\.env.local.bat dang `set SECTEST_...` de .bat `call`,
     va in ra stdout.

Endpoint + field JSON xac minh tu backend source:
  - IdentityController (/api/v1/auth/register|login) -> IdentityModels.AuthResult
    {tokenType, accessToken, expiresInSeconds, account{...}}. register -> 201,
    login -> 200.
  - CatalogController (/api/v1/products) -> CatalogModels.CatalogPage
    {items:[ProductSummary{id, slug, name, price, currency, status,
    limitedEdition, editionSize, ...}], page, size, totalItems, totalPages,
    first, last}. KHONG co field ton kho (stock) -> phai dat --stock bang tay.
  - CartController (POST /api/v1/cart/items {productId, quantity}) -> 200.
  - OrderingController (POST /api/v1/orders/checkout, body rong) -> 201
    OrderingModels.OrderView {orderId, sourceCartId, status, currency,
    subtotal, version, items, ...}.

File .env.local.bat chua token song (15 phut) -> KHONG commit (da gitignore).
"""
from __future__ import annotations

import argparse
import json
import os

import requests

from _guard import DEFAULT_BACKEND, print_banner, require_localhost

TIMEOUT = 15
DEFAULT_PASSWORD = "password-123"  # >= 8 ky tu theo RegisterRequest @Size(min=8).
ENV_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".env.local.bat")


def _email(index: int) -> str:
    return f"sectest+{index}@relic.local"


def register_or_login(base: str, email: str, password: str) -> str | None:
    """Tra ve accessToken. Dang ky truoc; neu da ton tai thi dang nhap."""
    reg = requests.post(
        base + "/api/v1/auth/register",
        json={"email": email, "password": password},
        timeout=TIMEOUT,
    )
    if reg.status_code == 201:
        token = _extract_token(reg)
        if token:
            print(f"[+] Dang ky moi: {email}")
            return token

    # 'Da ton tai' (hoac register tra khac 201) -> thu dang nhap.
    login = requests.post(
        base + "/api/v1/auth/login",
        json={"email": email, "password": password},
        timeout=TIMEOUT,
    )
    if login.status_code == 200:
        token = _extract_token(login)
        if token:
            print(f"[+] Dang nhap lai: {email}")
            return token

    print(f"[!] Khong lay duoc token cho {email}: "
          f"register HTTP {reg.status_code}, login HTTP {login.status_code}")
    return None


def _extract_token(resp: requests.Response) -> str | None:
    try:
        data = resp.json()
    except ValueError:
        return None
    token = data.get("accessToken")
    return token if isinstance(token, str) and token else None


def fetch_active_products(base: str) -> list[dict]:
    """Lay danh sach san pham ACTIVE (uu tien limited-edition editionSize nho truoc)."""
    try:
        r = requests.get(base + "/api/v1/products", params={"size": 48}, timeout=TIMEOUT)
        r.raise_for_status()
        body = r.json()
    except (requests.RequestException, ValueError) as exc:
        print(f"[!] Khong lay duoc catalog: {exc}")
        return []

    items = [p for p in body.get("items", []) if p.get("id")]
    if not items:
        print("[!] Catalog rong — khong co san pham de chon.")
        return []

    active = [p for p in items if str(p.get("status", "")).upper() == "ACTIVE"] or items
    limited = sorted(
        [p for p in active if p.get("limitedEdition") and p.get("editionSize")],
        key=lambda p: p["editionSize"],
    )
    others = [p for p in active if p not in limited]
    return limited + others


def pick_product(base: str) -> dict | None:
    products = fetch_active_products(base)
    return products[0] if products else None


def create_pending_order(base: str, token: str, product_id: str) -> dict | None:
    """Xoa gio cu, them 1 san pham vao gio roi checkout -> tra OrderView (orderId, subtotal)."""
    headers = {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}
    try:
        requests.delete(base + "/api/v1/cart", headers=headers, timeout=TIMEOUT)
    except requests.RequestException:
        pass
    try:
        cart = requests.post(
            base + "/api/v1/cart/items", headers=headers,
            json={"productId": product_id, "quantity": 1}, timeout=TIMEOUT,
        )
    except requests.RequestException as exc:
        print(f"[!] Bo qua tao don: them gio loi ({exc}).")
        return None
    if cart.status_code != 200:  # CartController.addItem -> HttpStatus.OK (200)
        print(f"[!] Bo qua tao don: them gio tra HTTP {cart.status_code} "
              f"(can san pham con hang/ACTIVE).")
        return None

    try:
        out = requests.post(base + "/api/v1/orders/checkout", headers=headers, timeout=TIMEOUT)
    except requests.RequestException as exc:
        print(f"[!] Bo qua tao don: checkout loi ({exc}).")
        return None
    if out.status_code != 201:  # OrderingController.checkout -> HttpStatus.CREATED (201)
        reason = ""
        try:
            reason = f" ({out.json()})"
        except ValueError:
            pass
        print(f"[!] Bo qua tao don: checkout tra HTTP {out.status_code}{reason} "
              f"(co the het hang / drop chua mo / gio rong).")
        return None

    try:
        order = out.json()
    except ValueError:
        print("[!] Bo qua tao don: checkout tra body khong phai JSON.")
        return None
    print(f"[+] Tao don PENDING: orderId={order.get('orderId')} "
          f"subtotal={order.get('subtotal')}")
    return order


def write_env_file(path: str, variables: dict[str, str]) -> None:
    lines = [
        "@echo off",
        "REM sectest bootstrap output — LOCAL ONLY, token song 15 phut. KHONG commit.",
        "REM Sinh boi bootstrap.py; .bat/.ps1 se `call`/`&` file nay de nap bien.",
    ]
    for key, value in variables.items():
        # `set KEY=VALUE` — khong them dau cach quanh '=' (batch giu ca space).
        lines.append(f"set {key}={value}")
    with open(path, "w", encoding="ascii", errors="replace", newline="\r\n") as fh:
        fh.write("\n".join(lines) + "\n")


def main() -> int:
    parser = argparse.ArgumentParser(description="RELIC sectest bootstrap (localhost only)")
    parser.add_argument("--base-url", default=DEFAULT_BACKEND)
    parser.add_argument("--accounts", type=int, default=4,
                        help="So tai khoan CUSTOMER can tao/dang nhap (mac dinh 4)")
    parser.add_argument("--password", default=DEFAULT_PASSWORD,
                        help="Mat khau dung chung cho cac tai khoan sectest")
    parser.add_argument("--no-order", action="store_true",
                        help="Bo qua buoc tao don PENDING cho payment_forge")
    args = parser.parse_args()

    print_banner()
    base = require_localhost(args.base_url)
    print(f"[i] Target   : {base}")
    print(f"[i] Accounts : {args.accounts}")
    print(f"[i] Env file : {ENV_FILE}\n")

    # 1) Token.
    tokens: list[str] = []
    for i in range(1, max(1, args.accounts) + 1):
        try:
            token = register_or_login(base, _email(i), args.password)
        except requests.RequestException as exc:
            print(f"[!] Loi mang khi xu ly {_email(i)}: {exc}")
            token = None
        if token:
            tokens.append(token)

    if not tokens:
        print("\n[x] Khong lay duoc token nao. Kiem tra RELIC da chay tren "
              f"{base} chua.")
        return 1

    env: dict[str, str] = {}
    for idx, token in enumerate(tokens, start=1):
        env[f"SECTEST_TOKEN{idx}"] = token
    print(f"\n[i] Lay duoc {len(tokens)} token.")

    # 2) San pham & 3) Don PENDING (tu thu san pham ke tiep neu san pham dau het hang/vuot gioi han).
    candidates = fetch_active_products(base)
    product = candidates[0] if candidates else None
    order = None
    if not args.no_order and candidates:
        for cand in candidates[:10]:
            attempt = create_pending_order(base, tokens[0], str(cand["id"]))
            if attempt:
                product = cand
                order = attempt
                break
    elif args.no_order:
        print("[i] Bo qua tao don PENDING (--no-order).")
    else:
        print("[i] Bo qua tao don PENDING: khong chon duoc san pham.")

    if product:
        env["SECTEST_PRODUCT_ID"] = str(product["id"])
        env["SECTEST_SLUG"] = str(product.get("slug", ""))
        tag = "limited-edition" if product.get("limitedEdition") else "active"
        print(f"[+] San pham ({tag}): productId={product['id']} slug={product.get('slug')}")
        if product.get("editionSize"):
            print(f"    editionSize={product['editionSize']} "
                  "(TONG so ban phat hanh, KHONG phai ton kho con lai).")
        print("[i] Catalog summary KHONG lo ton kho con lai. Hay dat --stock bang tay "
              "cho race_oversell.py (kiem tra qua admin inventory / GraphQL admin "
              "hoac /api/v1/admin/products voi tai khoan ADMIN/MERCHANT).")

    if order:
        if order.get("orderId"):
            env["SECTEST_ORDER_ID"] = str(order["orderId"])
        if order.get("subtotal") is not None:
            env["SECTEST_AMOUNT"] = str(int(round(float(order["subtotal"]))))

    # 4) Ghi file + in ra.
    write_env_file(ENV_FILE, env)
    print(f"\n[+] Da ghi {ENV_FILE}:")
    for key, value in env.items():
        shown = value if key not in {k for k in env if k.startswith("SECTEST_TOKEN")} \
            else value[:24] + "...(" + str(len(value)) + " ky tu)"
        print(f"    set {key}={shown}")

    print("\n[i] File .env.local.bat chua token song (~15 phut) — da gitignore, "
          "KHONG commit. Chay lai bootstrap neu token het han.")
    missing = []
    if "SECTEST_ORDER_ID" not in env:
        missing.append("SECTEST_ORDER_ID (payment_forge.py)")
    if missing:
        print("[i] Chua co: " + ", ".join(missing)
              + " — dat bang tay neu can test tuong ung.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
