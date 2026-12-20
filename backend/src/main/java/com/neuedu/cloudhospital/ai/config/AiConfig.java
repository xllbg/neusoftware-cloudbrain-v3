package com.neuedu.cloudhospital.ai.config;

import com.neuedu.cloudhospital.ai.client.AiClient;
import com.neuedu.cloudhospital.ai.mock.OfflineAiClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.Assert;

@Configuration
public class AiConfig {
    @Bean
    AiClient aiClient(@Value("${hospital.ai.mode}") String mode,
                      @Value("${hospital.ai.base-url}") String url,
                      @Value("${hospital.ai.api-key}") String key,
                      @Value("${hospital.ai.model}") String model) {
        if ("mock".equals(mode)) return new OfflineAiClient();
        Assert.isTrue("openai".equals(mode), "AI_MODE must be mock or openai");
        Assert.hasText(url, "AI_BASE_URL is required");
        Assert.hasText(key, "AI_API_KEY is required");
        Assert.hasText(model, "AI_MODEL is required");
        var api = OpenAiApi.builder().baseUrl(url).apiKey(key).build();
        var client = OpenAiChatModel.builder().openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder().model(model).build()).build();
        return client::call;
    }
}
