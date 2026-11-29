package com.hmdp.ai;

import com.hmdp.dto.Result;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/ai")
public class AiController {
    private final AiModel model;
    private final SkillService skills;
    private final CustomerChat chat;

    public AiController(AiModel model, SkillService skills, CustomerChat chat) {
        this.model = model;
        this.skills = skills;
        this.chat = chat;
    }

    @GetMapping("/skills")
    public Result skills() {
        return Result.ok(Map.of("configured", model.available(), "skills", skills.catalog()));
    }

    @PostMapping("/skills/{key}")
    public Result run(@PathVariable String key, @RequestBody SkillRequest request) {
        return Result.ok(skills.run(key, request.shopId(), request.input()));
    }

    @PostMapping("/chat")
    public Result chat(@RequestBody ChatRequest request) {
        return Result.ok(chat.reply(request.sessionId(), request.message(), request.shopId()));
    }

    @ExceptionHandler(AiRequestException.class)
    public Result error(AiRequestException error) {
        return Result.fail(error.getMessage());
    }

    record SkillRequest(long shopId, String input) {}
    record ChatRequest(String sessionId, String message, Long shopId) {}
}
