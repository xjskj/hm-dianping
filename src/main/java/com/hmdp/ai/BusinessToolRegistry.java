package com.hmdp.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.hmdp.operations.BusinessQueries;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class BusinessToolRegistry {
    private static final Map<String, Object> SHOP_ID = Map.of("type", "integer", "minimum", 1);
    private final BusinessQueries business;
    private final SkillService skills;

    public BusinessToolRegistry(BusinessQueries business, SkillService skills) {
        this.business = business;
        this.skills = skills;
    }

    public List<Map<String, Object>> catalog(boolean allowGeneration) {
        var definitions = new java.util.ArrayList<>(List.of(
                tool("shop_lookup", "根据店铺 ID 查询名称、地址和营业时间", Map.of("shopId", SHOP_ID), "shopId"),
                tool("voucher_lookup", "根据店铺 ID 查询该店优惠券", Map.of("shopId", SHOP_ID), "shopId"),
                tool("my_orders", "查询登录用户的优惠券订单", Map.of()),
                tool("my_reservations", "查询登录用户自己的预约", Map.of()),
                tool("shop_reservations", "运营人员按店铺 ID 查询本店预约", Map.of("shopId", SHOP_ID), "shopId")));
        if (allowGeneration) {
            definitions.add(tool("skills_list", "列出可使用的 AI 技能", Map.of()));
            definitions.add(tool("skill_run", "用指定技能为店铺生成草稿", Map.of("shopId", SHOP_ID,
                    "skill", Map.of("type", "string"), "input", Map.of("type", "string", "maxLength", 4000)),
                    "shopId", "skill"));
        }
        return definitions;
    }

    public Object call(String name, JsonNode arguments, boolean allowGeneration) {
        return switch (name) {
            case "shop_lookup" -> {
                var shop = business.shop(shopId(arguments));
                if (shop == null) throw new AiRequestException("店铺不存在");
                yield shop;
            }
            case "voucher_lookup" -> business.vouchers(shopId(arguments));
            case "my_orders" -> business.orders();
            case "my_reservations" -> business.reservations();
            case "shop_reservations" -> {
                long shopId = shopId(arguments);
                if (!business.canOperate(shopId)) throw new AiRequestException("无权查看该店铺的预约");
                yield business.shopReservations(shopId);
            }
            case "skills_list" -> {
                if (!allowGeneration) throw new AiRequestException("此入口仅允许查询");
                yield skills.catalog();
            }
            case "skill_run" -> {
                if (!allowGeneration) throw new AiRequestException("此入口仅允许查询");
                yield Map.of("draft", skills.run(arguments.path("skill").asText(), shopId(arguments),
                        arguments.path("input").asText("")));
            }
            default -> throw new AiRequestException("未知工具");
        };
    }

    private static long shopId(JsonNode args) {
        JsonNode value = args.path("shopId");
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.asLong() < 1) {
            throw new AiRequestException("请提供有效的店铺 ID");
        }
        return value.asLong();
    }

    private static Map<String, Object> tool(String name, String description, Map<String, Object> properties,
                                             String... required) {
        return Map.of("name", name, "description", description, "inputSchema", Map.of("type", "object",
                "properties", properties, "required", List.of(required), "additionalProperties", false));
    }
}
