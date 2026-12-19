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
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration
public class AiConfig {
    @Bean
    @ConditionalOnProperty(name="hospital.ai.mode", havingValue="mock", matchIfMissing=true)
    AiClient offlineClient() {
        return new OfflineAiClient();
    }

    @Bean
    @ConditionalOnProperty(name="hospital.ai.mode", havingValue="openai")
    AiClient aiClient(OpenAiChatModel model) {
        return model::call;
    }

    @Bean
    @ConditionalOnProperty(name="hospital.ai.mode", havingValue="openai")
    OpenAiChatModel chatModel(@Value("${hospital.ai.base-url}") String url,
                              @Value("${hospital.ai.api-key}") String key,
                              @Value("${hospital.ai.model}") String model) {
        Assert.hasText(url, "AI_BASE_URL is required");
        Assert.hasText(key, "AI_API_KEY is required");
        Assert.hasText(model, "AI_MODEL is required");
        var api = OpenAiApi.builder().baseUrl(url).apiKey(key).build();
        return OpenAiChatModel.builder().openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder().model(model).build()).build();
    }
}
