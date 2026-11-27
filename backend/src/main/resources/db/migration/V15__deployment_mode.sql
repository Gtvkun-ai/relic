-- V16: khóa chế độ chạy để tránh bật nhầm consumer monolith sau khi đã chuyển dữ liệu.
CREATE TABLE relic_deployment_mode (
    id INTEGER PRIMARY KEY CHECK(id=1),
    mode VARCHAR(16) NOT NULL CHECK(mode IN ('monolith','microservices'))
);
INSERT INTO relic_deployment_mode(id,mode) VALUES (1,'monolith');
