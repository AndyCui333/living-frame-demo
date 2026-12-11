package com.livingframe.system.vo;

public record CaptchaResponse(
        String captchaId,
        int width,
        int height,
        String background,
        String piece,
        int pieceY,
        int pieceWidth,
        int pieceHeight,
        long expiresIn) {
}
