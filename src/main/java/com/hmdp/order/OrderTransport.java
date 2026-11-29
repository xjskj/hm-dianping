package com.hmdp.order;

import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.RedisZSetCommands.Limit;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;

@Slf4j
@Component
@EnableScheduling
public class OrderTransport {
    public static final String OUTBOX = "hmdp:seckill:outbox";
    private static final String LEGACY_CURSOR = "hmdp:seckill:legacy-cursor";
    private final DefaultMQProducer producer = new DefaultMQProducer("hmdp-order-publisher");
    private final DefaultMQPushConsumer consumer = new DefaultMQPushConsumer("hmdp-order-writer");
    private final StringRedisTemplate redis;
    private final RedissonClient locks;
    private final OrderPersistence persistence;
    private final String topic;

    public OrderTransport(StringRedisTemplate redis, RedissonClient locks, OrderPersistence persistence,
                          @Value("${hmdp.rocketmq.nameserver}") String nameserver,
                          @Value("${hmdp.rocketmq.topic}") String topic) {
        this.redis = redis;
        this.locks = locks;
        this.persistence = persistence;
        this.topic = topic;
        producer.setNamesrvAddr(nameserver);
        producer.setVipChannelEnabled(false);
        consumer.setNamesrvAddr(nameserver);
        consumer.setConsumeFromWhere(ConsumeFromWhere.CONSUME_FROM_FIRST_OFFSET);
        consumer.setConsumeMessageBatchMaxSize(1);
    }

    @PostConstruct
    void start() throws Exception {
        producer.start();
        consumer.subscribe(topic, "*");
        consumer.registerMessageListener((MessageListenerConcurrently) (messages, context) -> {
            try {
                for (var message : messages) {
                    var event = OrderEvent.decode(new String(message.getBody(), StandardCharsets.UTF_8));
                    var lock = locks.getLock("lock:order:" + event.userId() + ":" + event.voucherId());
                    if (!lock.tryLock()) return ConsumeConcurrentlyStatus.RECONSUME_LATER;
                    try {
                        persistence.persist(event);
                    } finally {
                        lock.unlock();
                    }
                }
                return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
            } catch (RuntimeException e) {
                log.error("优惠券订单消费失败，将由 RocketMQ 重试", e);
                return ConsumeConcurrentlyStatus.RECONSUME_LATER;
            }
        });
        try {
            consumer.start();
        } catch (Exception e) {
            producer.shutdown();
            throw e;
        }
    }

    @PreDestroy
    void stop() {
        consumer.shutdown();
        producer.shutdown();
    }

    @Scheduled(fixedDelay = 1000)
    void publish() {
        var lock = locks.getLock("lock:seckill:outbox");
        if (!lock.tryLock()) return;
        try {
            var outbox = redis.<String, String>opsForHash();
            // 逐批扫描待投递记录。只有 Broker 确认后才删除，超时保留并重试。
            try (var cursor = outbox.scan(OUTBOX,
                    org.springframework.data.redis.core.ScanOptions.scanOptions().count(100).build())) {
                var batch = new java.util.ArrayList<java.util.Map.Entry<String, String>>();
                while (cursor.hasNext() && batch.size() < 100) batch.add(cursor.next());
                for (var entry : batch) {
                    send(entry.getKey(), entry.getValue());
                    outbox.delete(OUTBOX, entry.getKey());
                }
            }
            migrateLegacy();
        } catch (Exception e) {
            log.warn("RocketMQ 投递尚未完成，将保留待发记录", e);
        } finally {
            lock.unlock();
        }
    }

    private void migrateLegacy() throws Exception {
        // 切换时重放原 Redis Stream。已落库订单由数据库校验去重。
        String offset = redis.opsForValue().get(LEGACY_CURSOR);
        if ("done".equals(offset)) return;
        var range = Range.of(offset == null ? Range.Bound.unbounded() : Range.Bound.exclusive(offset),
                Range.Bound.unbounded());
        var records = redis.opsForStream().range("stream.orders", range, Limit.limit().count(50));
        if (records == null || records.isEmpty()) {
            redis.opsForValue().set(LEGACY_CURSOR, "done");
            return;
        }
        for (var record : records) {
            var fields = record.getValue();
            String id = fields.get("id").toString();
            send(id, id + ":" + fields.get("userId") + ":" + fields.get("voucherId"));
            redis.opsForValue().set(LEGACY_CURSOR, record.getId().getValue());
        }
    }

    private void send(String id, String value) throws Exception {
        var message = new Message(topic, "seckill", id, value.getBytes(StandardCharsets.UTF_8));
        if (producer.send(message, 2000).getSendStatus() != SendStatus.SEND_OK) {
            throw new IllegalStateException("Broker 未确认订单 " + id);
        }
    }
}
