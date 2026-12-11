package com.livingframe.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CaptchaVerifyRequest(
        @NotBlank(message = "验证码标识不能为空") String captchaId,
        @NotNull(message = "滑块位置不能为空") Integer x) {
}
