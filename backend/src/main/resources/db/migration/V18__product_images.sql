-- RELIC V18: Bảng ảnh sản phẩm (nhiều ảnh/sản phẩm) thuộc module Catalog.
-- FK nội bộ cùng schema Catalog với on delete cascade để xóa sản phẩm dọn sạch ảnh liên kết.

create table product_images (
    id uuid primary key,
    product_id uuid not null references products(id) on delete cascade,
    image_url varchar(500) not null,
    sort_order integer not null default 0,
    is_primary boolean not null default false,
    created_at timestamp with time zone not null,

    constraint ck_product_images_sort_order_non_negative check (sort_order >= 0)
);

create index idx_product_images_product_sort
    on product_images(product_id, is_primary desc, sort_order asc, created_at asc);

create unique index uq_product_images_one_primary
    on product_images(product_id) where is_primary = true;
