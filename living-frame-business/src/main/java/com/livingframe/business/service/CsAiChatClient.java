package com.livingframe.business.service;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.livingframe.business.config.CsAiProperties;
import com.livingframe.business.entity.CsTicketMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 门户客服的本地模型客户端，按 OpenAI 兼容的 /v1/chat/completions 协议调用。
 */
@Slf4j
@Component
public class CsAiChatClient {

    private final CsAiProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public CsAiChatClient(CsAiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(Math.max(1, properties.getTimeoutSeconds())));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    /**
     * @param history 按时间正序排列的门户与 AI 消息
     */
    public String reply(List<CsTicketMessage> history) {
        Map<String, Object> body = new LinkedHashMap<>();
        List<Map<String, String>> messages = new ArrayList<>();
        if (StrUtil.isNotBlank(properties.getSystemPrompt())) {
            messages.add(Map.of("role", "system", "content", properties.getSystemPrompt()));
        }
        for (CsTicketMessage message : history) {
            String role = "PORTAL".equals(message.getSenderType()) ? "user" : "assistant";
            messages.add(Map.of("role", role, "content", message.getContent()));
        }
        body.put("messages", messages);
        if (StrUtil.isNotBlank(properties.getModel())) {
            body.put("model", properties.getModel());
        }
        body.put("max_tokens", properties.getMaxTokens());

        String response = restClient.post()
                .uri(endpoint())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
        return extractContent(response);
    }

    private String endpoint() {
        String baseUrl = StrUtil.removeSuffix(properties.getBaseUrl().trim(), "/");
        return baseUrl + "/v1/chat/completions";
    }

    private String extractContent(String response) {
        if (StrUtil.isBlank(response)) {
            throw new IllegalStateException("本地模型返回空响应");
        }
        try {
            JsonNode root = objectMapper.readTree(response);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || StrUtil.isBlank(content.asText())) {
                throw new IllegalStateException("本地模型响应缺少 choices[0].message.content");
            }
            return content.asText().trim();
        } catch (Exception ex) {
            log.warn("解析本地模型响应失败: {}", StrUtil.maxLength(response, 500));
            throw new IllegalStateException("解析本地模型响应失败", ex);
        }
    }
}
