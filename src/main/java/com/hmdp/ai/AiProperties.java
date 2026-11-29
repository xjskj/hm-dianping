package com.hmdp.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Data
@Component
@ConfigurationProperties("hmdp.ai")
public class AiProperties {
    private String apiKey;
    private String baseUrl;
    private String model;
    private Map<String, Skill> skills = new LinkedHashMap<>();

    @Data
    public static class Skill {
        private String title;
        private String prompt;
        private boolean merchantOnly;
    }
}
