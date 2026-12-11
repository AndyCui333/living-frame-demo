package com.livingframe.business.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Data
@Component
@ConfigurationProperties(prefix = "app.cs.ai")
public class CsAiProperties {

    /**
     * OpenAI 兼容网关地址，不含 /v1 路径。
     */
    private String baseUrl = "http://192.168.28.172:8080";

    private String apiKey = "";

    /**
     * 留空时请求体不带 model 字段，与本地网关默认模型保持一致。
     */
    private String model = "";

    private int maxTokens = 500;

    private int timeoutSeconds = 180;

    /**
     * 送入模型的最近消息条数。
     */
    private int historyLimit = 10;

    /**
     * 连续多少条消息命中人工关键词后转接人工客服。
     */
    private int escalateThreshold = 2;

    private List<String> humanKeywords = new ArrayList<>(List.of("人工", "真人"));

    private String systemPrompt = """
            你是 Living Frame 门户的在线客服助手，使用简体中文回答。
            回答要简洁、友好，不确定的事情不要编造。
            如果用户明确需要人工客服，可以告诉对方回复「人工」两个字来转接。
            """;
}
