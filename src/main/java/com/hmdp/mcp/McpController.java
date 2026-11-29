package com.hmdp.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.hmdp.ai.AiRequestException;
import com.hmdp.ai.BusinessToolRegistry;
import com.hmdp.utils.UserHolder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/mcp")
public class McpController {
    private static final String PROTOCOL = "2025-11-25";
    private static final Set<String> SUPPORTED = Set.of(PROTOCOL, "2025-06-18", "2025-03-26");
    private final BusinessToolRegistry tools;
    private final com.fasterxml.jackson.databind.ObjectMapper json;
    private final Set<String> trustedOrigins;

    public McpController(BusinessToolRegistry tools, com.fasterxml.jackson.databind.ObjectMapper json,
                         @Value("${hmdp.mcp.origins:http://127.0.0.1:8080,http://localhost:8080}") String origins) {
        this.tools = tools;
        this.json = json;
        trustedOrigins = Set.copyOf(List.of(origins.split(",")));
    }

    @PostMapping(consumes = "application/json", produces = "application/json")
    public ResponseEntity<?> post(@RequestBody JsonNode request,
                                  @RequestHeader(value = "Origin", required = false) String origin,
                                  @RequestHeader(value = "Authorization", required = false) String bearer,
                                  @RequestHeader(value = "MCP-Protocol-Version", required = false) String version) {
        if (origin != null && !trustedOrigins.contains(origin)) return ResponseEntity.status(403).build();
        if (bearer == null || !bearer.startsWith("Bearer ") || UserHolder.getUser() == null) {
            return unauthorized();
        }
        if (version != null && !SUPPORTED.contains(version)) return ResponseEntity.badRequest().build();

        JsonNode id = request.path("id");
        String method = request.path("method").asText();
        if (!request.isObject() || !request.path("jsonrpc").asText().equals("2.0") || method.isBlank()
                || (!id.isMissingNode() && !id.isTextual() && !id.isIntegralNumber())) {
            return ResponseEntity.badRequest().body(error(JsonNodeFactory.instance.nullNode(), -32600, "Invalid Request"));
        }
        if (id.isMissingNode()) return ResponseEntity.accepted().build();

        // 无状态 MCP 使用普通 JSON 响应。对话 ID 由客服接口单独管理。
        JsonNode params = request.path("params");
        Object result;
        switch (method) {
            case "initialize" -> {
                String requested = params.path("protocolVersion").asText();
                result = Map.of("protocolVersion", SUPPORTED.contains(requested) ? requested : PROTOCOL,
                        "capabilities", Map.of("tools", Map.of("listChanged", false)),
                        "serverInfo", Map.of("name", "hm-dianping", "version", "1.0.0"));
            }
            case "ping" -> result = Map.of();
            case "tools/list" -> result = Map.of("tools", tools.catalog(true));
            case "tools/call" -> result = call(params);
            default -> {
                return ResponseEntity.ok(error(id, -32601, "Method not found"));
            }
        }
        return ResponseEntity.ok(Map.of("jsonrpc", "2.0", "id", id, "result", result));
    }

    @RequestMapping(method = {RequestMethod.GET, RequestMethod.DELETE})
    public ResponseEntity<?> unsupported() {
        return ResponseEntity.status(405).header("Allow", "POST").build();
    }

    private Object call(JsonNode params) {
        String name = params.path("name").asText();
        JsonNode args = params.path("arguments");
        try {
            if (!args.isMissingNode() && !args.isObject()) throw new AiRequestException("工具参数须为对象");
            Object result = tools.call(name, args, true);
            String text = json.writeValueAsString(result);
            return Map.of("content", List.of(Map.of("type", "text", "text", text)), "isError", false);
        } catch (AiRequestException e) {
            return toolError(e.getMessage());
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return toolError("工具结果序列化失败");
        }
    }

    private static Map<String, Object> toolError(String message) {
        return Map.of("content", List.of(Map.of("type", "text", "text", message)), "isError", true);
    }

    private static Map<String, Object> error(JsonNode id, int code, String message) {
        return Map.of("jsonrpc", "2.0", "id", id, "error", Map.of("code", code, "message", message));
    }

    private static ResponseEntity<Void> unauthorized() {
        return ResponseEntity.status(401).header("WWW-Authenticate", "Bearer").build();
    }
}
