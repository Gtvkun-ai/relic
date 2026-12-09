#!/usr/bin/env python3
"""payment_forge.py — chung minh luan diem #2: Return != Settle, IPN gia bi tu choi.

LOCAL-ONLY: chi tro vao RELIC chay tren may cua BAN (local Docker).
KHONG tro vao VPS / VNPay that / host ban khong so huu.

Target: GET /api/v1/payments/vnpay/ipn?<params>  (GET + query, permitAll).
Xac minh tu VnpayPaymentController.ipn() va VnpayPaymentService.processIpn():
  - Thieu/sai chu ky              -> RspCode 97 "Invalid Checksum"
  - vnp_Amount lech (vs *100)     -> RspCode 04 "Invalid amount"
  - TmnCode sai                   -> RspCode 99 "Invalid merchant"
  - Order khong ton tai           -> RspCode 01
  - Da confirm roi (replay)       -> RspCode 02
  - Chi RspCode 00 = da settle thanh cong.
Chu ky: HMAC-SHA512 hex (128 hex) tren chuoi canonical (key sort alpha,
URL-form-encode, bo vnp_SecureHash & gia tri rong) — xac minh tu VnpaySigner.java.

[!] CHI khi mot IPN gia/khong ky/lech so tien lai tra RspCode "00".
Cac chuoi SQLi/XSS trong vnp_OrderInfo la probe KIEM TRA XU LY INPUT tren DB
cuc bo cua chinh ban, co nhan ro rang — khong phai tan cong ben ngoai.
"""
from __future__ import annotations

import argparse
import hashlib
import hmac
from urllib.parse import quote_plus

import requests

from _guard import DEFAULT_BACKEND, print_banner, require_localhost

TIMEOUT = 8

# VnpaySigner.encode dung URLEncoder (space -> '+'); quote_plus khop hanh vi do.
_SKIP = {"vnp_SecureHash", "vnp_SecureHashType"}


def canonical(params: dict) -> str:
    items = sorted(
        (k, v) for k, v in params.items()
        if k.startswith("vnp_") and k not in _SKIP and v is not None and str(v).strip() != ""
    )
    return "&".join(f"{quote_plus(k)}={quote_plus(str(v))}" for k, v in items)


def sign(params: dict, secret: str) -> str:
    data = canonical(params).encode("utf-8")
    return hmac.new(secret.encode("utf-8"), data, hashlib.sha512).hexdigest()


def send_ipn(base: str, params: dict) -> tuple:
    try:
        r = requests.get(base + "/api/v1/payments/vnpay/ipn", params=params, timeout=TIMEOUT)
        body = {}
        try:
            body = r.json()
        except ValueError:
            body = {"_raw": r.text[:200]}
        return r.status_code, body.get("RspCode"), body.get("Message")
    except requests.RequestException as exc:
        return f"ERR:{type(exc).__name__}", None, str(exc)


def base_params(order_ref: str, amount_vnd: int, tmn_code: str) -> dict:
    # amount gui len = VND * 100 (xac minh tu processIpn so sanh amountVnd*100).
    return {
        "vnp_Version": "2.1.0",
        "vnp_TmnCode": tmn_code,
        "vnp_Amount": str(amount_vnd * 100),
        "vnp_CurrCode": "VND",
        "vnp_TxnRef": order_ref,
        "vnp_OrderInfo": "Thanh toan don hang RELIC",
        "vnp_ResponseCode": "00",
        "vnp_TransactionStatus": "00",
        "vnp_TransactionNo": "123456789",
    }


def report(name: str, status, rspcode, message, forged=True) -> bool:
    """Tra ve True neu phat hien van de (settle thanh cong tu input gia)."""
    settled = rspcode == "00"
    if forged and settled:
        print(f"[!] {name}: RspCode={rspcode} ({message}) — IPN GIA LAI SETTLE DUOC!")
        return True
    print(f"[+] {name}: RspCode={rspcode} ({message}) HTTP={status} — bi tu choi dung.")
    return False


def main() -> int:
    parser = argparse.ArgumentParser(description="RELIC VNPay IPN forge (localhost only)")
    parser.add_argument("--base-url", default=DEFAULT_BACKEND)
    parser.add_argument("--order-id", required=True,
                        help="orderId PENDING (dung lam vnp_TxnRef cho cac bien the khong ky dung)")
    parser.add_argument("--txn-ref", default=None,
                        help="vnp_TxnRef that cua payment (neu biet); mac dinh = order-id")
    parser.add_argument("--amount-vnd", type=int, required=True,
                        help="So tien VND that cua don (chua *100)")
    parser.add_argument("--tmn-code", default="RELICTMN",
                        help="vnp_TmnCode (chi can cho bien the ky dung; mac dinh gia)")
    parser.add_argument("--hash-secret", default=None,
                        help="(Tuy chon) VNPAY_HASH_SECRET dev cua ban de test "
                             "'ky dung nhung sai so tien'")
    args = parser.parse_args()

    print_banner()
    base = require_localhost(args.base_url)
    ref = args.txn_ref or args.order_id

    print(f"[i] Target   : {base}")
    print(f"[i] TxnRef   : {ref}")
    print(f"[i] Amount   : {args.amount_vnd} VND (gui len = {args.amount_vnd * 100})\n")

    issues = 0

    # 1) Khong co vnp_SecureHash -> phai 97 Invalid Checksum.
    p = base_params(ref, args.amount_vnd, args.tmn_code)
    issues += report("Khong co chu ky", *send_ipn(base, p))

    # 2) Chu ky sai (hex 128 ky tu nhung khong khop).
    p = base_params(ref, args.amount_vnd, args.tmn_code)
    p["vnp_SecureHash"] = "a" * 128
    issues += report("Chu ky sai", *send_ipn(base, p))

    # 3) Lech so tien: gui 100 (= 1 VND *100) thay vi so that.
    p = base_params(ref, 1, args.tmn_code)
    p["vnp_SecureHash"] = "b" * 128
    issues += report("So tien lech (1 VND, chu ky gia)", *send_ipn(base, p))

    # 4) So tien 0 / am.
    p = base_params(ref, 0, args.tmn_code)
    p["vnp_Amount"] = "0"
    p["vnp_SecureHash"] = "c" * 128
    issues += report("So tien = 0 (chu ky gia)", *send_ipn(base, p))

    p = base_params(ref, args.amount_vnd, args.tmn_code)
    p["vnp_Amount"] = "-100"
    p["vnp_SecureHash"] = "d" * 128
    issues += report("So tien am (chu ky gia)", *send_ipn(base, p))

    # 5) vnp_TxnRef sai (order khong ton tai) + chu ky gia.
    p = base_params("khong-ton-tai-txnref-0000", args.amount_vnd, args.tmn_code)
    p["vnp_SecureHash"] = "e" * 128
    issues += report("TxnRef khong ton tai (chu ky gia)", *send_ipn(base, p))

    # 6) Response code xau nhung co the hieu nham la OK.
    p = base_params(ref, args.amount_vnd, args.tmn_code)
    p["vnp_ResponseCode"] = "24"   # khach huy
    p["vnp_TransactionStatus"] = "02"
    p["vnp_SecureHash"] = "f" * 128
    issues += report("Response code xau (chu ky gia)", *send_ipn(base, p))

    # 7) Bien the co hash-secret dev (neu ban cung cap) -> ky DUNG nhung SAI so tien.
    if args.hash_secret:
        p = base_params(ref, args.amount_vnd + 1000000, args.tmn_code)  # so tien sai
        p["vnp_SecureHash"] = sign(p, args.hash_secret)
        issues += report("Ky DUNG nhung sai so tien", *send_ipn(base, p))

        # Replay: ky dung, so tien dung, gui 2 lan. Lan 2 phai 02 (da confirm) hoac
        # 97/04 neu order chua PENDING. Chi [!] neu ca 2 deu 00 (settle 2 lan).
        p = base_params(ref, args.amount_vnd, args.tmn_code)
        p["vnp_SecureHash"] = sign(p, args.hash_secret)
        s1 = send_ipn(base, p)
        s2 = send_ipn(base, p)
        print(f"[i] Replay IPN ky dung: lan1 RspCode={s1[1]} ({s1[2]}), "
              f"lan2 RspCode={s2[1]} ({s2[2]})")
        if s1[1] == "00" and s2[1] == "00":
            print("[!] Settle DUOC 2 lan voi cung IPN — replay khong bi chan!")
            issues += 1
        else:
            print("[+] Replay bi chan (lan 2 khong settle lai).")
    else:
        print("[i] Bo qua bien the 'ky dung': khong cung cap --hash-secret.")

    # 8) Probe xu ly input: SQLi/XSS trong vnp_OrderInfo (DB cuc bo cua ban).
    print("\n[i] Probe XU LY INPUT (khong phai tan cong ben ngoai) — vnp_OrderInfo:")
    for label, payload in [
        ("SQLi", "RELIC' OR '1'='1'; DROP TABLE orders;--"),
        ("XSS", "<script>alert('relic')</script>"),
    ]:
        p = base_params(ref, args.amount_vnd, args.tmn_code)
        p["vnp_OrderInfo"] = payload
        p["vnp_SecureHash"] = "0" * 128
        st, rsp, msg = send_ipn(base, p)
        # Khong ky dung nen van phai 97; muc tieu la xac nhan khong 5xx/crash.
        ok = (isinstance(st, int) and st < 500) and rsp != "00"
        tag = "[+]" if ok else "[!]"
        print(f"  {tag} {label}: HTTP={st} RspCode={rsp} ({msg})")
        if not ok:
            issues += 1

    print()
    if issues:
        print(f"[!] {issues} dau hieu: IPN gia/replay/input lam settle hoac loi server. "
              "Luan diem #2 can xem lai.")
        return 1
    print("[+] Moi IPN gia/khong ky/lech so tien deu bi tu choi (khong RspCode 00). "
          "Return != Settle duoc giu: chi IPN ky dung + dung so tien moi settle.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
