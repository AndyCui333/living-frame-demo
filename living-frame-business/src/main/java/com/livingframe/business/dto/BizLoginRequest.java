package com.livingframe.business.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record BizLoginRequest(
        @NotBlank(message = "用户名不能为空")
        String username,

        @NotBlank(message = "密码不能为空")
        String password,

        @NotBlank(message = "验证码标识不能为空")
        String captchaId,

        @NotNull(message = "滑块位置不能为空")
        Integer captchaX
) {
}
