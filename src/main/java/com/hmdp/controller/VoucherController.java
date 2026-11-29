package com.hmdp.controller;


import com.hmdp.dto.Result;
import com.hmdp.entity.Voucher;
import com.hmdp.operations.BusinessQueries;
import com.hmdp.service.IVoucherService;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @author 虎哥
 */
@RestController
@RequestMapping("/voucher")
public class VoucherController {

    @Resource
    private IVoucherService voucherService;
    @Resource
    private BusinessQueries queries;

    /**
     * 新增秒杀券
     * @param voucher 优惠券信息，包含秒杀信息
     * @return 优惠券id
     */
    @PostMapping("seckill")
    public Result addSeckillVoucher(@RequestBody Voucher voucher) {
        if (voucher.getShopId() == null || !queries.canOperate(voucher.getShopId())) return Result.fail("无权管理该店铺的优惠券");
        if (voucher.getStock() == null || voucher.getStock() < 1 || voucher.getBeginTime() == null
                || voucher.getEndTime() == null || !voucher.getEndTime().isAfter(voucher.getBeginTime())) {
            return Result.fail("库存或秒杀时间无效");
        }
        voucher.setId(null);
        voucher.setType(1);
        voucherService.addSeckillVoucher(voucher);
        return Result.ok(voucher.getId());
    }

    /**
     * 新增普通券
     * @param voucher 优惠券信息
     * @return 优惠券id
     */
    @PostMapping
    public Result addVoucher(@RequestBody Voucher voucher) {
        if (voucher.getShopId() == null || !queries.canOperate(voucher.getShopId())) return Result.fail("无权管理该店铺的优惠券");
        voucher.setId(null);
        voucher.setType(0);
        voucherService.save(voucher);
        return Result.ok(voucher.getId());
    }


    /**
     * 查询店铺的优惠券列表
     * @param shopId 店铺id
     * @return 优惠券列表
     */
    @GetMapping("/list/{shopId}")
    public Result queryVoucherOfShop(@PathVariable("shopId") Long shopId) {
       return voucherService.queryVoucherOfShop(shopId);
    }
}
