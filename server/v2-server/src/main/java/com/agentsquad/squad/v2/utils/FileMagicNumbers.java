package com.agentsquad.squad.v2.utils;

/**
 * 图片字节魔数识别
 * <p>
 * 按文件头字节识别 JPEG、PNG 与 WebP 的真实 MIME 类型，防止伪造扩展名绕过策略。
 */
public final class FileMagicNumbers {
    /**
     * JPEG 魔数
     */
    private static final int[] JPEG_HEAD = {0xFF, 0xD8, 0xFF};

    /**
     * PNG 魔数
     */
    private static final int[] PNG_HEAD = {0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

    /**
     * WebP RIFF 头与 WEBP 标识
     */
    private static final byte[] WEBP_RIFF = {'R', 'I', 'F', 'F'};

    private static final byte[] WEBP_MARK = {'W', 'E', 'B', 'P'};

    /**
     * 图片 MIME 常量
     */
    public static final String MIME_JPEG = "image/jpeg";

    public static final String MIME_PNG = "image/png";

    public static final String MIME_WEBP = "image/webp";

    private FileMagicNumbers() {
    }

    /**
     * 按文件头识别图片 MIME，非受支持图片返回空
     */
    public static String sniffImageMime(byte[] content) {
        if (content == null || content.length < 8) {
            return null;
        }
        if (matches(content, JPEG_HEAD)) {
            return MIME_JPEG;
        }
        if (matches(content, PNG_HEAD)) {
            return MIME_PNG;
        }
        if (content.length >= 12 && matchesBytes(content, 0, WEBP_RIFF) && matchesBytes(content, 8, WEBP_MARK)) {
            return MIME_WEBP;
        }
        return null;
    }

    /**
     * 判断 MIME 是否为受支持的图片类型
     */
    public static boolean isSupportedImageMime(String mimeType) {
        return MIME_JPEG.equals(mimeType) || MIME_PNG.equals(mimeType) || MIME_WEBP.equals(mimeType);
    }

    /**
     * 图片 MIME 对应的合法扩展名，用于校验内容与扩展名一致
     */
    public static boolean extensionMatchesMime(String extension, String mimeType) {
        if (MIME_JPEG.equals(mimeType)) {
            return "jpg".equals(extension) || "jpeg".equals(extension);
        }
        if (MIME_PNG.equals(mimeType)) {
            return "png".equals(extension);
        }
        if (MIME_WEBP.equals(mimeType)) {
            return "webp".equals(extension);
        }
        return false;
    }

    private static boolean matches(byte[] content, int[] head) {
        if (content.length < head.length) {
            return false;
        }
        for (int index = 0; index < head.length; index++) {
            if ((content[index] & 0xFF) != head[index]) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesBytes(byte[] content, int offset, byte[] expected) {
        for (int index = 0; index < expected.length; index++) {
            if (content[offset + index] != expected[index]) {
                return false;
            }
        }
        return true;
    }
}
