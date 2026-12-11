package com.livingframe.business.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.cs")
public class CsProperties {

    /**
     * 对方已回复、用户超过该分钟数未回复时自动结束对话。
     */
    private int idleCloseMinutes = 5;
}
