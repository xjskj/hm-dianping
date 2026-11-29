package com.hmdp.operations;

import com.hmdp.dto.Result;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/operations")
public class OperationsController {
    private final BusinessQueries queries;
    private final JdbcTemplate jdbc;

    public OperationsController(BusinessQueries queries, JdbcTemplate jdbc) {
        this.queries = queries;
        this.jdbc = jdbc;
    }

    @GetMapping("/orders")
    public Result orders() {
        return Result.ok(queries.orders());
    }

    @GetMapping("/reservations")
    public Result reservations() {
        return Result.ok(queries.reservations());
    }

    @GetMapping("/shops/{shopId}/reservations")
    public Result shopReservations(@PathVariable long shopId) {
        if (!queries.canOperate(shopId)) return Result.fail("无权查看该店铺的预约");
        return Result.ok(queries.shopReservations(shopId));
    }

    @PostMapping("/reservations")
    public Result reserve(@RequestBody ReservationRequest request) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime visitAt = request.visitAt() == null ? null : request.visitAt().withSecond(0).withNano(0);
        if (visitAt == null || !visitAt.isAfter(now)
                || visitAt.isAfter(now.plusDays(30)) || request.partySize() < 1 || request.partySize() > 20) {
            return Result.fail("请选择未来 30 天内的时间，人数为 1 至 20 人");
        }
        if (queries.shop(request.shopId()) == null) return Result.fail("店铺不存在");
        try {
            // 使用数据库唯一键拦住并发的相同预约，取消后允许重新预约。
            jdbc.update("INSERT INTO tb_reservation (user_id,shop_id,visit_at,party_size) VALUES (?,?,?,?)",
                    queries.userId(), request.shopId(), visitAt, request.partySize());
        } catch (DuplicateKeyException e) {
            return Result.fail("该时间已有预约");
        }
        return Result.ok();
    }

    @DeleteMapping("/reservations/{id}")
    public Result cancel(@PathVariable long id) {
        int updated = jdbc.update("""
                UPDATE tb_reservation SET status='CANCELLED'
                WHERE id=? AND user_id=? AND status='BOOKED' AND visit_at>NOW()
                """, id, queries.userId());
        return updated == 1 ? Result.ok() : Result.fail("预约不存在或已无法取消");
    }

    @GetMapping("/shops/{shopId}/reviews")
    public Result reviews(@PathVariable long shopId) {
        return Result.ok(queries.reviews(shopId));
    }

    @PostMapping("/shops/{shopId}/reviews")
    public Result review(@PathVariable long shopId, @RequestBody ReviewRequest request) {
        if (request.rating() < 1 || request.rating() > 5 || request.content() == null
                || request.content().isBlank() || request.content().length() > 1000) {
            return Result.fail("评分为 1 至 5 星，评价内容为 1 至 1000 字");
        }
        if (queries.shop(shopId) == null) return Result.fail("店铺不存在");
        // 同一用户可修订自己对同一店铺的评价。
        jdbc.update("""
                INSERT INTO tb_shop_review (shop_id,user_id,rating,content) VALUES (?,?,?,?)
                ON DUPLICATE KEY UPDATE rating=?, content=?
                """, shopId, queries.userId(), request.rating(), request.content().strip(),
                request.rating(), request.content().strip());
        return Result.ok();
    }

    record ReservationRequest(long shopId, LocalDateTime visitAt, int partySize) {}
    record ReviewRequest(int rating, String content) {}
}
