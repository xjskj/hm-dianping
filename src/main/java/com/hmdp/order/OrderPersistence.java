package com.hmdp.order;

import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.ISeckillVoucherService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;

@Service
public class OrderPersistence {
    private final VoucherOrderMapper orders;
    private final ISeckillVoucherService vouchers;

    public OrderPersistence(VoucherOrderMapper orders, ISeckillVoucherService vouchers) {
        this.orders = orders;
        this.vouchers = vouchers;
    }

    @Transactional
    public void persist(OrderEvent event) {
        // 查询与唯一索引共同兜底。事务提交后调用方才确认消息。
        if (orders.selectCount(lambdaQuery(VoucherOrder.class)
                .eq(VoucherOrder::getUserId, event.userId())
                .eq(VoucherOrder::getVoucherId, event.voucherId())) > 0) return;

        boolean decremented = vouchers.update().setSql("stock = stock - 1")
                .eq("voucher_id", event.voucherId()).gt("stock", 0).update();
        if (!decremented) throw new IllegalStateException("数据库库存不足，订单 " + event.id());

        VoucherOrder order = new VoucherOrder();
        order.setId(event.id());
        order.setUserId(event.userId());
        order.setVoucherId(event.voucherId());
        if (orders.insert(order) != 1) throw new IllegalStateException("无法写入订单 " + event.id());
    }
}
