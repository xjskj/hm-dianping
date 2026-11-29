-- 储备库存、限购标记、待发送记录同时提交，避免成功响应后丢掉订单。
local stock = tonumber(redis.call('GET', KEYS[1]) or '0')
if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
    return 2
end
if stock <= 0 then
    return 1
end
redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[1])
redis.call('HSET', KEYS[3], ARGV[2], ARGV[3])
return 0
