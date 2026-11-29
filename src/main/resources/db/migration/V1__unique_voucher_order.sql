-- 一人一券的最后一道校验，消费者重复投递时数据库也会拒绝重复记录。
ALTER TABLE tb_voucher_order ADD UNIQUE KEY uk_voucher_order_user_voucher (user_id, voucher_id);
