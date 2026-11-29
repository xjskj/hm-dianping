package com.hmdp.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;

@Component
class ShopDetailsCache {
    private static final String PREFIX = "hmdp:shop:detail:";
    private static final String TOPIC = "hmdp:shop:invalidate";
    private final com.github.benmanes.caffeine.cache.Cache<Long, Optional<Shop>> local = Caffeine.newBuilder()
            .maximumSize(5000).expireAfterWrite(Duration.ofSeconds(20)).build();
    private final StringRedisTemplate redis;
    private final RedissonClient redisson;
    private final ShopMapper shops;
    private final ObjectMapper json;
    private final RBloomFilter<Long> knownShops;
    private volatile boolean bloomReady;

    ShopDetailsCache(StringRedisTemplate redis, RedissonClient redisson, ShopMapper shops, ObjectMapper json) {
        this.redis = redis;
        this.redisson = redisson;
        this.shops = shops;
        this.json = json;
        knownShops = redisson.getBloomFilter("hmdp:shop:bloom:v1");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void warm() {
        redisson.getTopic(TOPIC).addListener(Long.class, (channel, id) -> local.invalidate(id));
        knownShops.tryInit(100_000, 0.01);
        shops.selectList(lambdaQuery(Shop.class).select(Shop::getId))
                .forEach(shop -> knownShops.add(shop.getId()));
        bloomReady = true;
    }

    Shop get(long id) {
        return local.get(id, key -> Optional.ofNullable(load(key))).orElse(null);
    }

    private Shop load(long id) {
        String key = PREFIX + id;
        String cached = redis.opsForValue().get(key);
        if (cached != null) return deserialize(cached);
        // 初始化完成后 Bloom 可过滤明显不存在的 ID，假阳性继续按正常流程查询。
        if (bloomReady && knownShops.isExists() && !knownShops.contains(id)) return null;

        var lock = redisson.getLock("lock:" + key);
        lock.lock();
        try {
            cached = redis.opsForValue().get(key);
            if (cached != null) return deserialize(cached);
            Shop shop = shops.selectById(id);
            Duration ttl = shop == null ? Duration.ofSeconds(45)
                    : Duration.ofSeconds(1500 + ThreadLocalRandom.current().nextInt(601));
            redis.opsForValue().set(key, serialize(shop), ttl);
            return shop;
        } finally {
            lock.unlock();
        }
    }

    void refresh(long id, boolean inserted) {
        var lock = redisson.getLock("lock:" + PREFIX + id);
        lock.lock();
        try {
            if (inserted) {
                knownShops.tryInit(100_000, 0.01);
                knownShops.add(id);
            }
            redis.delete(PREFIX + id);
        } finally {
            lock.unlock();
        }
        local.invalidate(id);
        redisson.getTopic(TOPIC).publish(id);
    }

    private String serialize(Shop shop) {
        if (shop == null) return "";
        try {
            return json.writeValueAsString(shop);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("店铺缓存序列化失败", e);
        }
    }

    private Shop deserialize(String cached) {
        if (cached.isEmpty()) return null;
        try {
            return json.readValue(cached, Shop.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("店铺缓存反序列化失败", e);
        }
    }
}
