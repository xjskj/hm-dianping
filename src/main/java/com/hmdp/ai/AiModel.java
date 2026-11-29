package com.hmdp.ai;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.openai.OpenAiChatModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;

@Slf4j
@Component
public class AiModel {
    private final OpenAiChatModel model;

    public AiModel(AiProperties properties) {
        model = StringUtils.hasText(properties.getApiKey()) ? OpenAiChatModel.builder()
                .apiKey(properties.getApiKey()).baseUrl(properties.getBaseUrl()).modelName(properties.getModel())
                .timeout(Duration.ofSeconds(35)).maxRetries(0).build() : null;
    }

    public boolean available() {
        return model != null;
    }

    public String complete(List<ChatMessage> messages) {
        if (!available()) throw new AiRequestException("请配置模型服务后使用 AI 生成");
        try {
            String answer = model.chat(messages).aiMessage().text();
            if (!StringUtils.hasText(answer)) throw new IllegalStateException("empty model response");
            return answer;
        } catch (RuntimeException e) {
            log.warn("模型调用失败，异常类型 {}", e.getClass().getSimpleName());
            throw new AiRequestException("模型暂时无法响应，请稍后重试");
        }
    }
}
