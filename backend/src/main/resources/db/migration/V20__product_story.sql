-- RELIC V20: Thêm cột story (câu chuyện/nguồn gốc vật phẩm do người bán tự viết) cho sản phẩm Catalog.
-- Cột nullable để mọi sản phẩm hiện có vẫn hợp lệ và luồng tạo mới không bắt buộc nhập story.

alter table products add column story varchar(4000);
