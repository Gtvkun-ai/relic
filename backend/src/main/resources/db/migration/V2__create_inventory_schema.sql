-- RELIC V2: Inventory sở hữu stock/reservation counters.
-- product_id cố ý là opaque UUID, không tạo FK xuyên module.
-- Sự tồn tại/active của product được xác nhận qua public CatalogProducts contract.
-- Điều này giữ boundary code rõ và tránh Inventory đọc trực tiếp bảng/entity Catalog.

create table inventory_items (
    id uuid primary key,
    product_id uuid not null unique,
    on_hand integer not null,
    reserved integer not null default 0,
    version bigint not null default 0,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null,

    constraint ck_inventory_on_hand_non_negative check (on_hand >= 0),
    constraint ck_inventory_reserved_non_negative check (reserved >= 0),
    constraint ck_inventory_reserved_not_over_on_hand check (reserved <= on_hand),
    constraint ck_inventory_version_non_negative check (version >= 0)
);

create index idx_inventory_product_available
    on inventory_items(product_id, on_hand, reserved);
