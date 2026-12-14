package com.agentsquad.squad.v2.file;

import com.agentsquad.squad.v2.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.v2.utils.ChatContentBlocks;
import com.agentsquad.squad.v2.utils.FileMagicNumbers;
import com.agentsquad.squad.v2.utils.ImageDimensions;
import io.agentscope.core.message.ContentBlock;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * 图片内容解析
 * <p>
 * 宽高超过模型多模态参数上限时按比例缩放，并按首选格式与压缩质量重新编码；
 * 尺寸合规时原样透传避免二次有损压缩，WebP 无法解码时保持原始字节进模型。
 */
public final class ImageFileContentResolver implements FileContentResolver {
    /**
     * 静态单例
     */
    public static final ImageFileContentResolver INSTANCE = new ImageFileContentResolver();

    private ImageFileContentResolver() {
    }

    @Override
    public boolean supports(String mimeType) {
        return FileMagicNumbers.isSupportedImageMime(mimeType);
    }

    @Override
    public ContentBlock resolve(String fileId, String originalName, String mimeType, byte[] content,
                                ModelMultimodalParamsBO params) throws IOException {
        ModelMultimodalParamsBO limits = normalize(params);
        ImageDimensions dimensions = ImageDimensions.read(content);
        if (dimensions == null || !exceeds(dimensions, limits)) {
            return ChatContentBlocks.base64ImageBlock(fileId, originalName, mimeType, content);
        }

        BufferedImage decoded = decode(content);
        if (decoded == null) {
            // 无法解码的类型（如 WebP）保持原图进模型，交由模型侧处理
            return ChatContentBlocks.base64ImageBlock(fileId, originalName, mimeType, content);
        }

        String format = resolveFormat(limits.getPreferredImageFormat());
        BufferedImage scaled = scale(decoded, limits.getMaxImageWidth(), limits.getMaxImageHeight(), format);
        byte[] encoded = encode(scaled, format, limits.getImageCompressionQuality());
        return ChatContentBlocks.base64ImageBlock(fileId, originalName, formatMime(format), encoded);
    }

    private static boolean exceeds(ImageDimensions dimensions, ModelMultimodalParamsBO limits) {
        return dimensions.getWidth() > limits.getMaxImageWidth() || dimensions.getHeight() > limits.getMaxImageHeight();
    }

    private static BufferedImage decode(byte[] content) {
        try (ByteArrayInputStream input = new ByteArrayInputStream(content)) {
            return ImageIO.read(input);
        } catch (IOException ignored) {
            return null;
        }
    }

    private static BufferedImage scale(BufferedImage source, int maxWidth, int maxHeight, String format) {
        double ratio = Math.min((double) maxWidth / source.getWidth(), (double) maxHeight / source.getHeight());
        int width = Math.max(1, (int) Math.round(source.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(source.getHeight() * ratio));
        // JPEG 不支持透明通道，含 Alpha 的截图（如 macOS PNG 截图）必须转为 RGB 并铺白底，否则 ImageIO 报 Bogus input colorspace
        boolean keepAlpha = "png".equals(format) && source.getColorModel().hasAlpha();
        int type = keepAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage scaled = new BufferedImage(width, height, type);
        Graphics2D graphics = scaled.createGraphics();
        if (!keepAlpha) {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
        }
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.drawImage(source, 0, 0, width, height, null);
        graphics.dispose();
        return scaled;
    }

    /**
     * JPEG 按质量参数编码，PNG 无损；WebP 无内置编码器时回落 JPEG
     */
    private static byte[] encode(BufferedImage image, String format, double quality) throws IOException {
        if ("png".equals(format)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            ImageIO.write(image, "jpeg", output);
            return output.toByteArray();
        }
        ImageWriter writer = writers.next();
        try {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality((float) quality);
            try (ImageOutputStream stream = ImageIO.createImageOutputStream(output)) {
                writer.setOutput(stream);
                writer.write(null, new IIOImage(image, null, null), param);
            }
            return output.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    private static String resolveFormat(String preferred) {
        if ("png".equalsIgnoreCase(preferred)) {
            return "png";
        }
        // 默认 JPEG；WebP 等无内置编码器的格式回落 JPEG
        return "jpeg";
    }

    private static String formatMime(String format) {
        return "png".equals(format) ? FileMagicNumbers.MIME_PNG : FileMagicNumbers.MIME_JPEG;
    }

    private static ModelMultimodalParamsBO normalize(ModelMultimodalParamsBO params) {
        if (params == null) {
            return ModelMultimodalParamsBO.defaults();
        }
        ModelMultimodalParamsBO defaults = ModelMultimodalParamsBO.defaults();
        ModelMultimodalParamsBO normalized = new ModelMultimodalParamsBO();
        normalized.setMaxImageWidth(value(params.getMaxImageWidth(), defaults.getMaxImageWidth()));
        normalized.setMaxImageHeight(value(params.getMaxImageHeight(), defaults.getMaxImageHeight()));
        normalized.setMaxImagesPerCall(value(params.getMaxImagesPerCall(), defaults.getMaxImagesPerCall()));
        double quality = params.getImageCompressionQuality() == null
                ? defaults.getImageCompressionQuality() : params.getImageCompressionQuality();
        normalized.setImageCompressionQuality(Math.max(0.1, Math.min(1.0, quality)));
        normalized.setPreferredImageFormat(params.getPreferredImageFormat() == null
                ? defaults.getPreferredImageFormat() : params.getPreferredImageFormat());
        return normalized;
    }

    private static Integer value(Integer candidate, Integer fallback) {
        return candidate != null ? candidate : fallback;
    }
}
