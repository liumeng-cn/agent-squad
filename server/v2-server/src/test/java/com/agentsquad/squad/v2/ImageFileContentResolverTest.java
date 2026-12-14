package com.agentsquad.squad.v2;

import com.agentsquad.squad.v2.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.v2.file.ImageFileContentResolver;
import com.agentsquad.squad.v2.utils.FileMagicNumbers;
import com.agentsquad.squad.v2.utils.ImageDimensions;
import io.agentscope.core.message.Base64Source;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.DataBlock;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 图片内容解析单元测试
 * <p>
 * 覆盖 MIME 支持判断、尺寸合规透传、超限等比缩放、首选格式回落与平台默认参数。
 */
class ImageFileContentResolverTest {
    @Test
    void supportsOnlyPlatformImageMimes() {
        ImageFileContentResolver resolver = ImageFileContentResolver.INSTANCE;

        assertThat(resolver.supports(FileMagicNumbers.MIME_JPEG)).isTrue();
        assertThat(resolver.supports(FileMagicNumbers.MIME_PNG)).isTrue();
        assertThat(resolver.supports(FileMagicNumbers.MIME_WEBP)).isTrue();
        assertThat(resolver.supports("application/pdf")).isFalse();
        assertThat(resolver.supports("text/plain")).isFalse();
    }

    @Test
    void withinLimitsPassesThroughOriginalBytes() throws Exception {
        byte[] png = png(64, 64);
        ModelMultimodalParamsBO params = limits(1024, 1024, "jpeg", 0.85);

        ContentBlock block = ImageFileContentResolver.INSTANCE.resolve(
                "f1", "a.png", FileMagicNumbers.MIME_PNG, png, params);

        assertThat(block).isInstanceOf(DataBlock.class);
        assertThat(extractBytes(block)).isEqualTo(png);
    }

    @Test
    void oversizeImageScalesAndConvertsToPreferredFormat() throws Exception {
        byte[] png = png(2000, 2000);
        ModelMultimodalParamsBO params = limits(1024, 1024, "jpeg", 0.85);

        ContentBlock block = ImageFileContentResolver.INSTANCE.resolve(
                "f1", "big.png", FileMagicNumbers.MIME_PNG, png, params);

        byte[] encoded = extractBytes(block);
        assertThat(FileMagicNumbers.sniffImageMime(encoded)).isEqualTo(FileMagicNumbers.MIME_JPEG);
        ImageDimensions dimensions = ImageDimensions.read(encoded);
        assertThat(dimensions).isNotNull();
        assertThat(dimensions.getWidth()).isEqualTo(1024);
        assertThat(dimensions.getHeight()).isEqualTo(1024);
    }

    @Test
    void unsupportedPreferredFormatFallsBackToJpeg() throws Exception {
        byte[] png = png(2000, 1000);
        ModelMultimodalParamsBO params = limits(1024, 1024, "webp", 0.9);

        ContentBlock block = ImageFileContentResolver.INSTANCE.resolve(
                "f1", "big.png", FileMagicNumbers.MIME_PNG, png, params);

        byte[] encoded = extractBytes(block);
        assertThat(FileMagicNumbers.sniffImageMime(encoded)).isEqualTo(FileMagicNumbers.MIME_JPEG);
        ImageDimensions dimensions = ImageDimensions.read(encoded);
        assertThat(dimensions).isNotNull();
        // 2000x1000 按 1024 上限等比缩放为 1024x512
        assertThat(dimensions.getWidth()).isEqualTo(1024);
        assertThat(dimensions.getHeight()).isEqualTo(512);
    }

    @Test
    void nullParamsUsePlatformDefaults() throws Exception {
        byte[] png = png(2000, 2000);

        ContentBlock block = ImageFileContentResolver.INSTANCE.resolve(
                "f1", "big.png", FileMagicNumbers.MIME_PNG, png, null);

        byte[] encoded = extractBytes(block);
        // 平台默认 1536 上限，默认 jpeg 编码
        assertThat(FileMagicNumbers.sniffImageMime(encoded)).isEqualTo(FileMagicNumbers.MIME_JPEG);
        ImageDimensions dimensions = ImageDimensions.read(encoded);
        assertThat(dimensions).isNotNull();
        assertThat(dimensions.getWidth()).isEqualTo(1536);
        assertThat(dimensions.getHeight()).isEqualTo(1536);
    }

    @Test
    void prefersPngEncodingWhenRequested() throws Exception {
        byte[] png = png(2000, 2000);
        ModelMultimodalParamsBO params = limits(1024, 1024, "png", 0.85);

        ContentBlock block = ImageFileContentResolver.INSTANCE.resolve(
                "f1", "big.png", FileMagicNumbers.MIME_PNG, png, params);

        byte[] encoded = extractBytes(block);
        assertThat(FileMagicNumbers.sniffImageMime(encoded)).isEqualTo(FileMagicNumbers.MIME_PNG);
        ImageDimensions dimensions = ImageDimensions.read(encoded);
        assertThat(dimensions).isNotNull();
        assertThat(dimensions.getWidth()).isEqualTo(1024);
        assertThat(dimensions.getHeight()).isEqualTo(1024);
    }

    @Test
    void alphaPngScalesToJpegWithoutColorspaceError() throws Exception {
        BufferedImage argb = new BufferedImage(2000, 1200, BufferedImage.TYPE_INT_ARGB);
        var graphics = argb.createGraphics();
        graphics.setColor(new Color(0, 128, 255, 180));
        graphics.fillRect(0, 0, 2000, 1200);
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(argb, "png", output);

        ModelMultimodalParamsBO params = limits(1536, 1536, "jpeg", 0.85);
        ContentBlock block = ImageFileContentResolver.INSTANCE.resolve(
                "f-alpha", "screenshot.png", FileMagicNumbers.MIME_PNG, output.toByteArray(), params);

        byte[] encoded = extractBytes(block);
        assertThat(FileMagicNumbers.sniffImageMime(encoded)).isEqualTo(FileMagicNumbers.MIME_JPEG);
        ImageDimensions dimensions = ImageDimensions.read(encoded);
        assertThat(dimensions).isNotNull();
        assertThat(dimensions.getWidth()).isEqualTo(1536);
    }

    private static ModelMultimodalParamsBO limits(int maxWidth, int maxHeight, String format, double quality) {
        ModelMultimodalParamsBO params = ModelMultimodalParamsBO.defaults();
        params.setMaxImageWidth(maxWidth);
        params.setMaxImageHeight(maxHeight);
        params.setPreferredImageFormat(format);
        params.setImageCompressionQuality(quality);
        return params;
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.BLUE);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private static byte[] extractBytes(ContentBlock block) {
        Object source = ((DataBlock) block).getSource();
        assertThat(source).isInstanceOf(Base64Source.class);
        return Base64.getDecoder().decode(((Base64Source) source).getData());
    }
}
