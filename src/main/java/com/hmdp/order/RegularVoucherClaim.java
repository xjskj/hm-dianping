package com.hmdp.order;

import com.hmdp.dto.Result;
import com.hmdp.entity.Voucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.IVoucherService;
import com.hmdp.utils.RedisIdWorker;
import com.hmdp.utils.UserHolder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
public class RegularVoucherClaim {
    private final IVoucherService vouchers;
    private final VoucherOrderMapper orders;
    private final RedisIdWorker ids;

    public RegularVoucherClaim(IVoucherService vouchers, VoucherOrderMapper orders, RedisIdWorker ids) {
        this.vouchers = vouchers;
        this.orders = orders;
        this.ids = ids;
    }

    public Result claim(long voucherId) {
        Voucher voucher = vouchers.getById(voucherId);
        if (voucher == null || voucher.getType() != 0 || voucher.getStatus() != 1) {
            return Result.fail("该普通优惠券不可领取");
        }
        long id = ids.nextId("order");
        try {
            orders.insert(new VoucherOrder().setId(id).setVoucherId(voucherId).setUserId(UserHolder.getUser().getId()));
        } catch (DuplicateKeyException e) {
            return Result.fail("你已领取该优惠券");
        }
        return Result.ok(Long.toString(id));
    }
}
