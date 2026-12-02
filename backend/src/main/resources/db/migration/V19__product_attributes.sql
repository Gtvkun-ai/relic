-- RELIC V19: Bảng thuộc tính động (specifications) của sản phẩm thuộc module Catalog.

create table product_attributes (
    id uuid primary key,
    product_id uuid not null references products(id) on delete cascade,
    attr_key varchar(120) not null,
    attr_value varchar(500) not null,
    sort_order integer not null default 0,

    constraint ck_product_attributes_sort_order_non_negative check (sort_order >= 0)
);

create index idx_product_attributes_product_sort
    on product_attributes(product_id, sort_order asc, attr_key asc);
