package com.hmdp.order;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.hmdp.entity.SeckillVoucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.ISeckillVoucherService;
import org.redisson.api.RedissonClient;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;

@Component
public class SeckillStock {
    private final ISeckillVoucherService vouchers;
    private final VoucherOrderMapper orders;
    private final StringRedisTemplate redis;
    private final RedissonClient locks;
    private final Cache<Long, SeckillVoucher> campaigns = Caffeine.newBuilder()
            .maximumSize(1000).expireAfterWrite(Duration.ofSeconds(30)).build();

    public SeckillStock(ISeckillVoucherService vouchers, VoucherOrderMapper orders,
                        StringRedisTemplate redis, RedissonClient locks) {
        this.vouchers = vouchers;
        this.orders = orders;
        this.redis = redis;
        this.locks = locks;
    }

    public SeckillVoucher campaign(long voucherId) {
        return campaigns.get(voucherId, vouchers::getById);
    }

    public static String stockKey(long voucherId) {
        return "seckill:stock:" + voucherId;
    }

    public static String buyerKey(long voucherId) {
        return "seckill:order:" + voucherId;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void preloadExisting() {
        vouchers.list().forEach(this::preload);
    }

    public void preload(SeckillVoucher voucher) {
        long id = voucher.getVoucherId();
        if (Boolean.TRUE.equals(redis.hasKey(stockKey(id)))) return;

        var lock = locks.getLock("seckill:preload:" + id);
        lock.lock();
        try {
            if (Boolean.TRUE.equals(redis.hasKey(stockKey(id)))) return;
            var persisted = orders.selectList(lambdaQuery(VoucherOrder.class)
                    .select(VoucherOrder::getUserId).eq(VoucherOrder::getVoucherId, id));
            if (!persisted.isEmpty()) {
                redis.opsForSet().add(buyerKey(id), persisted.stream()
                        .map(order -> order.getUserId().toString()).toArray(String[]::new));
            }
            // 库存键最后写入，后续实例不会用数据库值覆盖已预扣的库存。
            redis.opsForValue().setIfAbsent(stockKey(id), vouchers.getById(id).getStock().toString());
        } finally {
            lock.unlock();
        }
    }
}
