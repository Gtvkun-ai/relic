"""Localhost-only guard shared by every script in this kit.

LOCAL-ONLY: các công cụ này chỉ để kiểm thử RELIC chạy trên máy của BẠN
(local Docker). Không trỏ vào VPS, cổng VNPay thật, hay host bạn không sở hữu.
"""
from __future__ import annotations

import os
import sys
from urllib.parse import urlparse

DEFAULT_BACKEND = "http://localhost:8080"
DEFAULT_FRONTEND = "http://localhost:5173"

_ALLOWED_HOSTS = {"localhost", "127.0.0.1", "::1", "[::1]"}

BANNER = (
    "=" * 70
    + "\n  RELIC LOCAL-ONLY SECURITY TEST KIT\n"
    + "  Chi kiem thu RELIC tren MAY CUA BAN (local Docker).\n"
    + "  KHONG tro vao VPS / VNPay that / host khong so huu.\n"
    + "=" * 70
)


def _host_of(base_url: str) -> str:
    return (urlparse(base_url).hostname or "").lower()


def is_localhost(base_url: str) -> bool:
    return _host_of(base_url) in _ALLOWED_HOSTS


def require_localhost(base_url: str) -> str:
    """Exit with an error unless base_url points at localhost/127.0.0.1.

    Returns the base_url (without trailing slash) when it is allowed.
    """
    if not is_localhost(base_url):
        host = _host_of(base_url) or "<khong xac dinh>"
        print(
            f"[x] TU CHOI: target '{host}' khong phai localhost/127.0.0.1.\n"
            "    Bo script nay chi duoc tro vao RELIC cuc bo cua ban.\n"
            "    Vi du hop le: http://localhost:8080"
        )
        sys.exit(2)
    return base_url.rstrip("/")


def print_banner() -> None:
    if os.environ.get("SECTEST_QUIET_BANNER") == "1":
        return
    print(BANNER)
