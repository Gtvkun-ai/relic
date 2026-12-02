-- V17: Cho phép trạng thái SUSPENDED cho tài khoản bị quản trị viên tạm khóa (ACTIVE <-> SUSPENDED).
ALTER TABLE user_accounts DROP CONSTRAINT ck_user_accounts_status;
ALTER TABLE user_accounts ADD CONSTRAINT ck_user_accounts_status CHECK (status IN ('ACTIVE', 'DISABLED', 'SUSPENDED'));
