package com.hmdp.operations;

import com.hmdp.entity.Shop;
import com.hmdp.service.IShopService;
import com.hmdp.service.IVoucherService;
import com.hmdp.utils.UserHolder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class BusinessQueries {
    private final JdbcTemplate jdbc;
    private final IShopService shops;
    private final IVoucherService vouchers;

    public BusinessQueries(JdbcTemplate jdbc, IShopService shops, IVoucherService vouchers) {
        this.jdbc = jdbc;
        this.shops = shops;
        this.vouchers = vouchers;
    }

    public long userId() {
        return UserHolder.getUser().getId();
    }

    public boolean canOperate(long shopId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM tb_shop_operator WHERE user_id=? AND shop_id=?",
                Integer.class, userId(), shopId) > 0;
    }

    public Shop shop(long id) {
        return (Shop) shops.queryById(id).getData();
    }

    public Object vouchers(long shopId) {
        return vouchers.queryVoucherOfShop(shopId).getData();
    }

    public List<Map<String, Object>> orders() {
        return jdbc.queryForList("""
                SELECT CAST(o.id AS CHAR) AS orderId, o.voucher_id AS voucherId,
                       v.title, o.status, o.create_time AS createdAt
                FROM tb_voucher_order o JOIN tb_voucher v ON v.id=o.voucher_id
                WHERE o.user_id=? ORDER BY o.create_time DESC, o.id DESC LIMIT 30
                """, userId());
    }

    public List<Map<String, Object>> reservations() {
        return jdbc.queryForList("""
                SELECT r.id, r.shop_id AS shopId, s.name AS shopName,
                       r.visit_at AS visitAt, r.party_size AS partySize, r.status
                FROM tb_reservation r JOIN tb_shop s ON s.id=r.shop_id
                WHERE r.user_id=? ORDER BY r.visit_at DESC LIMIT 30
                """, userId());
    }

    public List<Map<String, Object>> shopReservations(long shopId) {
        if (!canOperate(shopId)) throw new IllegalArgumentException("无权查看该店铺的预约");
        return jdbc.queryForList("""
                SELECT id, visit_at AS visitAt, party_size AS partySize, status
                FROM tb_reservation WHERE shop_id=? AND visit_at>=NOW()
                ORDER BY visit_at, id LIMIT 50
                """, shopId);
    }

    public List<Map<String, Object>> reviews(long shopId) {
        return jdbc.queryForList("""
                SELECT rating, content, created_at AS createdAt
                FROM tb_shop_review WHERE shop_id=? ORDER BY id DESC LIMIT 20
                """, shopId);
    }
}
