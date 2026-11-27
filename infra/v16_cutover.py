#!/usr/bin/env python3
"""Chuyển projection V15 sang DB riêng. Chạy một lần, không xóa volume hay dữ liệu Core."""
import argparse
import os
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parent
COMPOSE = ["docker", "compose", "-f", "docker-compose.yml", "-f", "docker-compose.microservices.yml",
           "--profile", "app", "--profile", "mail", "--profile", "distributed"]
TARGETS = {"notification-db": ["notification_intents"],
           "analytics-db": ["analytics_events", "analytics_rejected_records"]}


def run(args, *, data=None, capture=False, env=None):
    return subprocess.run(COMPOSE + args, cwd=ROOT, input=data,
                          stdout=subprocess.PIPE if capture else None,
                          check=True, env=env).stdout


def sql(service, statement):
    # Dùng credential nằm trong chính container, không in secret lên console.
    return run(["exec", "-T", service, "sh", "-ec",
                'psql -X -v ON_ERROR_STOP=1 -At -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "$1"',
                "sh", statement], capture=True).decode().strip()


def count(service, table):
    return int(sql(service, f"select count(*) from {table}"))


def dump(service, tables):
    options = " ".join("-t " + table for table in tables)
    return run(["exec", "-T", service, "sh", "-ec",
                'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --data-only --column-inserts --no-owner --no-privileges ' + options],
               capture=True)


def load(service, payload):
    run(["exec", "-T", service, "sh", "-ec",
         'psql -X -v ON_ERROR_STOP=1 --single-transaction -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f -'], data=payload)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Xác nhận downtime, DB worker mới hoặc đã cutover một phần")
    args = parser.parse_args()
    if not args.apply:
        parser.error("Backup V15, dừng backend chạy trực tiếp trên host nếu có, sau đó dùng --apply")
    # Kiểm tra config trước khi dừng Core; .env phải có token/password riêng cho worker.
    run(["config", "--quiet"])
    run(["stop", "frontend", "backend", "notification-service", "analytics-service"])
    run(["up", "-d", "--wait", "postgres", "notification-db", "analytics-db", "rabbitmq", "kafka"])
    # V16 migration thêm marker mode; phải chạy bản V16 ở chế độ monolith trước một lần.
    if sql("postgres", "select count(*) from flyway_schema_history where version='15' and success") != "1":
        raise RuntimeError("Core chưa migrate V15. Dựng V16 bằng Compose gốc trước.")
    if sql("postgres", "select mode from relic_deployment_mode where id=1") != "monolith":
        raise RuntimeError("DB đã ở chế độ microservices; không chạy lại cutover")
    env = dict(os.environ, RELIC_CONSUMERS_ENABLED="false", RELIC_MAIL_ENABLED="false")
    run(["up", "-d", "--build", "--wait", "notification-service", "analytics-service"], env=env)
    run(["stop", "notification-service", "analytics-service"], env=env)
    # Không ghi vào DB đã chuyển thành công: nếu cần retry sau lỗi nửa chừng, chỉ tiếp tục target chưa có marker.
    # Nếu target có dữ liệu nhưng chưa có marker, dừng để đối soát; không tự truncate.
    for target, tables in TARGETS.items():
        if count(target, "v16_cutover") == 1:
            for table in tables:
                if count(target, table) != count("postgres", table):
                    raise RuntimeError(f"{target}/{table} đã thay đổi sau cutover; không được chạy lại script")
        elif any(count(target, table) != 0 for table in tables):
            raise RuntimeError(f"{target} không rỗng nhưng thiếu marker; cần đối soát thủ công")
    for target, tables in TARGETS.items():
        if count(target, "v16_cutover") == 0:
            payload = dump("postgres", tables)
            # Một transaction cho cả projection và marker. Nếu lỗi thì rollback toàn bộ target.
            load(target, payload + b"\nINSERT INTO public.v16_cutover(id) VALUES (1);\n")
        for table in tables:
            source_rows, target_rows = count("postgres", table), count(target, table)
            if source_rows != target_rows:
                raise RuntimeError(f"Sai số dòng {table}: {source_rows} != {target_rows}")
            print(f"{table}: {target_rows} rows OK")
    sql("postgres", "update relic_deployment_mode set mode='microservices' where id=1")
    # Không tự start worker ở chế độ disabled. Người dùng chạy lệnh distributed up trong hướng dẫn.
    print("Cutover OK. Core/worker đang dừng. Khởi động stack distributed theo hướng dẫn V16.")


if __name__ == "__main__":
    main()
