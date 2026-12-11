package com.livingframe.system.service;

import cn.hutool.core.util.IdUtil;
import com.livingframe.common.constant.Constants;
import com.livingframe.common.exception.BusinessException;
import com.livingframe.system.vo.CaptchaResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * 拼图滑块验证码：一张图上挖两个洞，一个洞的形状与拼图块一致（真洞），另一个形状不同（假洞），答案存放在 Redis，默认 1 分钟有效且一次性使用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaService {

    private static final int WIDTH = 300;
    private static final int HEIGHT = 150;
    private static final int PUZZLE_SIZE = 60;
    private static final int TOLERANCE = 5;
    private static final int MAX_VERIFY_ATTEMPTS = 5;
    private static final int MIN_GAP_X = PUZZLE_SIZE + 10;
    private static final int MAX_GAP_X = WIDTH - PUZZLE_SIZE - 10;
    private static final int MIN_GAP_DISTANCE = 60;

    private final StringRedisTemplate stringRedisTemplate;

    @Value("${app.security.captcha-enabled:true}")
    private boolean captchaEnabled;

    public CaptchaResponse generate() {
        if (!captchaEnabled) {
            return new CaptchaResponse("disabled", WIDTH, HEIGHT, "", "", 0, PUZZLE_SIZE, PUZZLE_SIZE, 0);
        }
        try {
            Random random = new Random(System.nanoTime());
            BufferedImage background = renderBackground(random);

            int realX = randomGapX(random, -1);
            int fakeX = randomGapX(random, realX);
            int realY = 10 + random.nextInt(HEIGHT - PUZZLE_SIZE - 20);
            int fakeY = 10 + random.nextInt(HEIGHT - PUZZLE_SIZE - 20);

            Shape realGap = place(puzzleShape(0), realX, realY);
            Shape fakeGap = place(puzzleShape(1), fakeX, fakeY);

            BufferedImage canvas = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = canvas.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.drawImage(background, 0, 0, null);
            drawGap(graphics, fakeGap);
            drawGap(graphics, realGap);
            graphics.dispose();

            BufferedImage piece = new BufferedImage(PUZZLE_SIZE, PUZZLE_SIZE, BufferedImage.TYPE_INT_ARGB);
            Graphics2D pieceGraphics = piece.createGraphics();
            pieceGraphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            pieceGraphics.setClip(puzzleShape(0));
            pieceGraphics.drawImage(background, -realX, -realY, null);
            pieceGraphics.setClip(null);
            pieceGraphics.setColor(new Color(255, 255, 255, 220));
            pieceGraphics.setStroke(new BasicStroke(2f));
            pieceGraphics.draw(puzzleShape(0));
            pieceGraphics.dispose();

            String captchaId = IdUtil.fastSimpleUUID();
            stringRedisTemplate.opsForValue().set(
                    Constants.CAPTCHA_KEY_PREFIX + captchaId,
                    realX + ":0",
                    Duration.ofSeconds(Constants.CAPTCHA_TTL_SECONDS));
            return new CaptchaResponse(captchaId, WIDTH, HEIGHT, toDataUri(canvas), toDataUri(piece),
                    realY, PUZZLE_SIZE, PUZZLE_SIZE, Constants.CAPTCHA_TTL_SECONDS);
        } catch (IOException ex) {
            log.error("生成滑块验证码失败", ex);
            throw new BusinessException("生成验证码失败");
        }
    }

    /**
     * 拖动结束后的即时校验，不消费验证码，但会累计失败次数，超过上限后本次验证码作废。
     */
    public boolean verify(String captchaId, Integer x) {
        if (!captchaEnabled) {
            return true;
        }
        if (captchaId == null || x == null) {
            return false;
        }
        String key = Constants.CAPTCHA_KEY_PREFIX + captchaId;
        String value = stringRedisTemplate.opsForValue().get(key);
        if (value == null) {
            throw new BusinessException("验证码已过期，请重新验证");
        }
        String[] parts = value.split(":");
        int attempts = Integer.parseInt(parts[1]) + 1;
        if (attempts > MAX_VERIFY_ATTEMPTS) {
            stringRedisTemplate.delete(key);
            throw new BusinessException("验证次数过多，请重新获取");
        }
        Long ttl = stringRedisTemplate.getExpire(key, TimeUnit.SECONDS);
        stringRedisTemplate.opsForValue().set(key,
                parts[0] + ":" + attempts,
                Duration.ofSeconds(ttl == null || ttl <= 0 ? Constants.CAPTCHA_TTL_SECONDS : ttl));
        return matches(parts[0], x);
    }

    public void validate(String captchaId, Integer x) {
        if (!captchaEnabled) {
            return;
        }
        if (captchaId == null || x == null) {
            throw new BusinessException("请先完成滑块验证");
        }
        String key = Constants.CAPTCHA_KEY_PREFIX + captchaId;
        String value = stringRedisTemplate.opsForValue().get(key);
        // 一次性使用：无论校验成功与否都删除
        stringRedisTemplate.delete(key);
        if (value == null) {
            throw new BusinessException("验证码已过期，请重新验证");
        }
        if (!matches(value.split(":")[0], x)) {
            throw new BusinessException("滑块验证未通过");
        }
    }

    public boolean isCaptchaEnabled() {
        return captchaEnabled;
    }

    private boolean matches(String targetX, int x) {
        return Math.abs(x - Integer.parseInt(targetX)) <= TOLERANCE;
    }

    private int randomGapX(Random random, int excludeX) {
        int x;
        do {
            x = MIN_GAP_X + random.nextInt(MAX_GAP_X - MIN_GAP_X + 1);
        } while (excludeX >= 0 && Math.abs(x - excludeX) < MIN_GAP_DISTANCE);
        return x;
    }

    private void drawGap(Graphics2D graphics, Shape gap) {
        graphics.setColor(new Color(0, 0, 0, 120));
        graphics.fill(gap);
        graphics.setColor(new Color(255, 255, 255, 200));
        graphics.setStroke(new BasicStroke(2f));
        graphics.draw(gap);
    }

    private Shape place(Shape shape, int x, int y) {
        return AffineTransform.getTranslateInstance(x, y).createTransformedShape(shape);
    }

    private BufferedImage renderBackground(Random random) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setPaint(new GradientPaint(0, 0, randomColor(random, 255), WIDTH, HEIGHT, randomColor(random, 255)));
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        for (int i = 0; i < 28; i++) {
            graphics.setColor(randomColor(random, 90 + random.nextInt(100)));
            int size = 12 + random.nextInt(46);
            int x = random.nextInt(WIDTH - size);
            int y = random.nextInt(HEIGHT - size);
            if (random.nextBoolean()) {
                graphics.fill(new Ellipse2D.Double(x, y, size, size));
            } else {
                graphics.fill(new RoundRectangle2D.Double(x, y, size, size * 0.7, 6, 6));
            }
        }
        for (int i = 0; i < 10; i++) {
            graphics.setColor(new Color(255, 255, 255, 60 + random.nextInt(80)));
            graphics.setStroke(new BasicStroke(1 + random.nextInt(2)));
            graphics.drawLine(random.nextInt(WIDTH), random.nextInt(HEIGHT), random.nextInt(WIDTH), random.nextInt(HEIGHT));
        }
        graphics.dispose();
        return image;
    }

    /**
     * 拼图块形状：0 为上、右凸起，1 为左、下凸起。假洞用另一种形状，拼图块永远无法嵌入。
     */
    private Shape puzzleShape(int variant) {
        int base = 40;
        int offset = (PUZZLE_SIZE - base) / 2;
        int radius = 9;
        Area area = new Area(new RoundRectangle2D.Double(offset, offset, base, base, 8, 8));
        double center = offset + base / 2.0 - radius;
        if (variant == 0) {
            area.add(new Area(new Ellipse2D.Double(center, offset - radius + 1, radius * 2.0, radius * 2.0)));
            area.add(new Area(new Ellipse2D.Double(offset + base - radius - 1, center, radius * 2.0, radius * 2.0)));
        } else {
            area.add(new Area(new Ellipse2D.Double(offset - radius + 1, center, radius * 2.0, radius * 2.0)));
            area.add(new Area(new Ellipse2D.Double(center, offset + base - radius - 1, radius * 2.0, radius * 2.0)));
        }
        return area;
    }

    private Color randomColor(Random random, int alpha) {
        return new Color(random.nextInt(256), random.nextInt(256), random.nextInt(256), alpha);
    }

    private String toDataUri(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }
}
