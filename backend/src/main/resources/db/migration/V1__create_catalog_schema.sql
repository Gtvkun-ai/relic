-- RELIC V1: schema đầu tiên cho Catalog.
-- Inventory cố ý chưa xuất hiện ở đây: stock/reservation sẽ là migration/module riêng.

create table product_collections (
    id uuid primary key,
    slug varchar(120) not null unique,
    name varchar(180) not null,
    description varchar(800),
    active boolean not null default true,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null
);

create table products (
    id uuid primary key,
    slug varchar(140) not null unique,
    name varchar(220) not null,
    description varchar(1600) not null,
    price numeric(19, 2) not null,
    currency varchar(3) not null,
    status varchar(24) not null,
    collection_id uuid references product_collections(id) on delete set null,
    limited_edition boolean not null default false,
    edition_size integer,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null,

    constraint ck_products_price_non_negative check (price >= 0),
    constraint ck_products_status check (status in ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    constraint ck_products_edition_size check (
        (limited_edition = false and edition_size is null)
        or (limited_edition = true and edition_size is not null and edition_size > 0)
    )
);

create index idx_products_status_created_at on products(status, created_at desc);
create index idx_products_collection_status on products(collection_id, status);
create index idx_products_price on products(price);
