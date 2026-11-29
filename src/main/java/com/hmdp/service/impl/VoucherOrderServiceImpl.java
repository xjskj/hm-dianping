package com.hmdp.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.Result;
import com.hmdp.entity.SeckillVoucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.order.OrderEvent;
import com.hmdp.order.OrderTransport;
import com.hmdp.order.SeckillStock;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.utils.RedisIdWorker;
import com.hmdp.utils.UserHolder;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder>
        implements IVoucherOrderService {
    private static final DefaultRedisScript<Long> RESERVE =
            new DefaultRedisScript<>();

    static {
        RESERVE.setLocation(new ClassPathResource("seckill.lua"));
        RESERVE.setResultType(Long.class);
    }

    private final StringRedisTemplate redis;
    private final RedisIdWorker ids;
    private final SeckillStock stock;

    public VoucherOrderServiceImpl(StringRedisTemplate redis,
                                   RedisIdWorker ids, SeckillStock stock) {
        this.redis = redis;
        this.ids = ids;
        this.stock = stock;
    }

    @Override
    public Result seckillVoucher(Long voucherId) {
        SeckillVoucher voucher = stock.campaign(voucherId);
        LocalDateTime now = LocalDateTime.now();
        if (voucher == null) return Result.fail("秒杀活动不存在");
        if (now.isBefore(voucher.getBeginTime())) return Result.fail("秒杀尚未开始");
        if (!now.isBefore(voucher.getEndTime())) return Result.fail("秒杀已经结束");

        stock.preload(voucher);
        long userId = UserHolder.getUser().getId();
        long orderId = ids.nextId("order");
        var event = new OrderEvent(orderId, userId, voucherId);
        Long result = redis.execute(RESERVE,
                List.of(SeckillStock.stockKey(voucherId), SeckillStock.buyerKey(voucherId), OrderTransport.OUTBOX),
                Long.toString(userId), Long.toString(orderId), event.encode());
        if (result == null) throw new IllegalStateException("秒杀脚本未返回结果");
        if (result != 0) return Result.fail(result == 1 ? "库存不足" : "不能重复下单");
        // 长整型订单号以字符串返回，避免浏览器丢失低位精度。
        return Result.ok(Long.toString(orderId));
    }
}
