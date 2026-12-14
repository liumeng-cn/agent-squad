package com.agentsquad.squad.v2.utils;

import lombok.Getter;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * 图片宽高读取
 * <p>
 * 优先用 ImageIO 解码；ImageIO 不支持 WebP 时按 RIFF 容器解析 VP8/VP8L/VP8X 头，避免引入额外依赖。
 */
@Getter
public final class ImageDimensions {
    /**
     * 图片宽度像素
     */
    private final int width;

    /**
     * 图片高度像素
     */
    private final int height;

    private ImageDimensions(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /**
     * 读取图片宽高，无法识别时返回空
     */
    public static ImageDimensions read(byte[] content) {
        if (content == null || content.length < 16) {
            return null;
        }
        try (ByteArrayInputStream input = new ByteArrayInputStream(content)) {
            java.awt.image.BufferedImage image = ImageIO.read(input);
            if (image != null && image.getWidth() > 0 && image.getHeight() > 0) {
                return new ImageDimensions(image.getWidth(), image.getHeight());
            }
        } catch (IOException ignored) {
            // 解码失败回退 WebP 头解析
        }
        return readWebpHeader(content);
    }

    /**
     * 解析 WebP RIFF 容器的 VP8/VP8L/VP8X 尺寸头
     */
    private static ImageDimensions readWebpHeader(byte[] content) {
        if (content.length < 30 || content[0] != 'R' || content[1] != 'I' || content[2] != 'F' || content[3] != 'F') {
            return null;
        }
        if (isTag(content, 12, 'V', 'P', '8', 'X')) {
            // VP8X：宽高为 24 位小端加一
            int width = 1 + u24(content, 24);
            int height = 1 + u24(content, 27);
            return positive(width, height);
        }
        if (isTag(content, 12, 'V', 'P', '8', 'L')) {
            // VP8L：位流前 4 字节按 14 位宽高加一
            int width = 1 + ((content[20] & 0xFF) | ((content[21] & 0x3F) << 8));
            int height = 1 + (((content[21] & 0xC0) >> 6) | (content[22] << 2) | ((content[23] & 0x0F) << 10));
            return positive(width, height);
        }
        if (isTag(content, 12, 'V', 'P', '8', ' ')) {
            // 有损 VP8：帧头 9D 01 2A 后跟 14 位宽高
            int width = u16(content, 26) & 0x3FFF;
            int height = u16(content, 28) & 0x3FFF;
            return positive(width, height);
        }
        return null;
    }

    private static ImageDimensions positive(int width, int height) {
        if (width <= 0 || height <= 0) {
            return null;
        }
        return new ImageDimensions(width, height);
    }

    private static boolean isTag(byte[] content, int offset, char a, char b, char c, char d) {
        return content[offset] == a && content[offset + 1] == b && content[offset + 2] == c && content[offset + 3] == d;
    }

    private static int u16(byte[] content, int offset) {
        return (content[offset] & 0xFF) | ((content[offset + 1] & 0xFF) << 8);
    }

    private static int u24(byte[] content, int offset) {
        return (content[offset] & 0xFF) | ((content[offset + 1] & 0xFF) << 8) | ((content[offset + 2] & 0xFF) << 16);
    }
}
