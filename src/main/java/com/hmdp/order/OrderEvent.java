package com.hmdp.order;

public record OrderEvent(long id, long userId, long voucherId) {
    public String encode() {
        return id + ":" + userId + ":" + voucherId;
    }

    public static OrderEvent decode(String value) {
        String[] fields = value.split(":");
        if (fields.length != 3) throw new IllegalArgumentException("无效的订单消息");
        return new OrderEvent(Long.parseLong(fields[0]), Long.parseLong(fields[1]), Long.parseLong(fields[2]));
    }
}
