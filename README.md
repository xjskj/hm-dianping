# 黑马点评 AI 智能经营中台

在原黑马点评项目上加入预约、店铺评价、普通优惠券领取、RocketMQ 秒杀订单、店铺两级缓存、AI 技能和 MCP 客服工具。原有 Vue 页面继续负责店铺、探店笔记、点赞、关注及关注流。

## 本机运行

Windows 使用 Java 17、Maven 和 Nginx。WSL 使用 MySQL、Redis 及 RocketMQ 5.5.1。项目源码包含 Vue 静态资源，Nginx 直接发布。

1. 在已有的 `hmdp` 数据库上启动项目，Flyway 会执行 `db/migration` 中的增量迁移。新建空库时，先导入 `src/main/resources/db/hmdp.sql`。已有数据应使用增量迁移，因为教学 SQL 包含 `DROP TABLE`。
2. 从 `.env.example` 复制出 `.env`，设置服务密码、Java 17 和 Nginx 目录。WSL 的 RocketMQ 解压目录默认是 `/opt/hmdp-rocketmq`。密码和个人令牌放在 Git 忽略的 `.env`。
3. 用 Java 17 执行 `mvn -DskipTests package`。已有 JAR 时可直接双击 `start-local.cmd`。
4. 打开 [黑马点评](http://127.0.0.1:8080/) 或 [预约与 AI 助手](http://127.0.0.1:8080/operations.html?shopId=1)。本机演示手机号填 `HMDP_DEMO_PHONE` 的值，点击发送验证码后会自动填入。演示号码仅用于本机测试，默认关闭。接入外部环境时需接入真实短信服务。

启动脚本会检测 WSL 服务、启用 Redis AOF、启动 RocketMQ 单节点并初始化订单主题，再启动后端和 Nginx。运行日志位于 `.runtime/logs`，或 `HMDP_RUNTIME_ROOT` 下的 `logs`。本地 Nginx 与 Spring Boot 均监听 Windows 回环地址。

## AI 与商家权限

- 接入 OpenAI 兼容服务时，设置 `HMDP_AI_BASE_URL`、`HMDP_AI_MODEL` 和 `HMDP_AI_API_KEY`。配置 `HMDP_LOCAL_MODEL_EXE` 与 `HMDP_LOCAL_MODEL_FILE` 后，启动脚本可启动 llama.cpp 本地接口。
- 技能名称、提示词、运营权限要求位于 `application.yaml` 的 `hmdp.ai.skills`。探店笔记可由普通登录用户起草。评价总结、商家回复、券文案及短视频脚本按店铺授权。授权关系由 `tb_shop_operator` 的 `user_id` 和 `shop_id` 管理。
- 客服最近 12 轮对话按用户和会话隔离，24 小时后过期。模型未配置时仍可查店铺、券、自己的订单和预约。生成内容可在页面编辑。

## MCP 客户端

使用 Streamable HTTP 连接 `http://127.0.0.1:8080/mcp`，发送 `Authorization: Bearer <hmdp login token>`。服务支持 `2025-11-25`、`2025-06-18` 和 `2025-03-26`。应用登录响应的 `data` 是会话令牌。客户端先请求 `initialize`，再调用 `tools/list` 或 `tools/call`。

| 工具 | 权限 |
| --- | --- |
| `shop_lookup`、`voucher_lookup` | 已登录 |
| `my_orders`、`my_reservations` | 当前用户本人 |
| `shop_reservations` | 对应店铺运营人员 |
| `skills_list`、`skill_run` | 已登录，运行商家技能额外核验店铺权限 |

## 秒杀与缓存实现

- Redis Lua 原子校验库存和限购、预扣库存、写入待发送记录。发布器收到 RocketMQ 确认后删除待发记录。切换前应先停用原进程，新进程会重放原 `stream.orders`，以便接续旧项目已接受的订单。
- 消费者以用户和优惠券为维度加 Redisson 锁，在同一个 MySQL 事务里查重、扣库存和写订单，提交后才确认。联合唯一索引阻止重复写入。接口受理后返回字符串订单号，页面在订单列表看到最终落单结果。
- 店铺详情优先从 Caffeine 读取，再访问 Redis。Redis 未命中时使用 Bloom 过滤、互斥锁、空值缓存和随机过期。店铺写入后失效缓存并通知其他实例。附近商户索引从 MySQL 建立，以 Redis GEO 距离升序查询。

本机 RocketMQ 使用单 Broker。生产部署需配置服务鉴权、独立运行账号和故障监控，并为 RocketMQ 死信准备处理方案。

参考资料：[RocketMQ 本地部署](https://rocketmq.apache.org/docs/quickStart/01quickstart/)、[MCP Streamable HTTP](https://modelcontextprotocol.io/specification/2025-11-25/basic/transports)、[Qwen2.5-1.5B-Instruct-GGUF](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF)。
