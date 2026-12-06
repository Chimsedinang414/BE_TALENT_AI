package com.searchjob.profile.domain.service;

import com.searchjob.profile.domain.exception.CvAssetInvalidException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.service.CvImageValidator.ValidatedImage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CvImageValidatorTest {

    @Test
    @DisplayName("Should accept valid PNG and JPEG images and extract dimensions")
    void should_accept_valid_png_and_jpeg() throws IOException {
        byte[] png = encodeImage(120, 80, "png");
        ValidatedImage pngResult = CvImageValidator.validate(
                new FilePayload("avatar.png", "image/png", png.length, png));
        assertThat(pngResult.mimeType()).isEqualTo("image/png");
        assertThat(pngResult.width()).isEqualTo(120);
        assertThat(pngResult.height()).isEqualTo(80);

        byte[] jpg = encodeImage(200, 150, "jpg");
        ValidatedImage jpgResult = CvImageValidator.validate(
                new FilePayload("avatar.jpg", "image/jpeg", jpg.length, jpg));
        assertThat(jpgResult.mimeType()).isEqualTo("image/jpeg");
        assertThat(jpgResult.width()).isEqualTo(200);
        assertThat(jpgResult.height()).isEqualTo(150);
    }

    @Test
    @DisplayName("Should accept valid WebP VP8X image within pixel limits")
    void should_accept_valid_webp() {
        byte[] webp = buildVp8xWebp(640, 480);
        ValidatedImage result = CvImageValidator.validate(
                new FilePayload("avatar.webp", "image/webp", webp.length, webp));
        assertThat(result.mimeType()).isEqualTo("image/webp");
        assertThat(result.width()).isEqualTo(640);
        assertThat(result.height()).isEqualTo(480);
    }

    @Test
    @DisplayName("Should reject empty or oversized (>2 MiB) files")
    void should_reject_empty_or_oversized() {
        assertThatThrownBy(() -> CvImageValidator.validate(
                new FilePayload("empty.png", "image/png", 0, new byte[0])))
                .isInstanceOf(CvAssetInvalidException.class);

        byte[] tooBig = new byte[(int) CvImageValidator.MAX_IMAGE_SIZE_BYTES + 1];
        assertThatThrownBy(() -> CvImageValidator.validate(
                new FilePayload("big.png", "image/png", tooBig.length, tooBig)))
                .isInstanceOf(CvAssetInvalidException.class)
                .hasMessageContaining("2 MiB");
    }

    @Test
    @DisplayName("Should reject unsupported format or corrupt image payload")
    void should_reject_unsupported_or_corrupt_image() {
        byte[] textBytes = "not an image".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> CvImageValidator.validate(
                new FilePayload("fake.png", "image/png", textBytes.length, textBytes)))
                .isInstanceOf(CvAssetInvalidException.class);

        byte[] corruptPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x01, 0x02};
        assertThatThrownBy(() -> CvImageValidator.validate(
                new FilePayload("corrupt.png", "image/png", corruptPng.length, corruptPng)))
                .isInstanceOf(CvAssetInvalidException.class);
    }

    @Test
    @DisplayName("Should reject image exceeding 16 million total pixels")
    void should_reject_image_exceeding_pixel_limit() {
        byte[] hugeWebp = buildVp8xWebp(5000, 4000);
        assertThatThrownBy(() -> CvImageValidator.validate(
                new FilePayload("huge.webp", "image/webp", hugeWebp.length, hugeWebp)))
                .isInstanceOf(CvAssetInvalidException.class)
                .hasMessageContaining("16,000,000");
    }

    private static byte[] encodeImage(int width, int height, String format) throws IOException {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, format, baos);
        return baos.toByteArray();
    }

    private static byte[] buildVp8xWebp(int width, int height) {
        byte[] bytes = new byte[30];
        bytes[0] = 'R'; bytes[1] = 'I'; bytes[2] = 'F'; bytes[3] = 'F';
        int riffSize = bytes.length - 8;
        bytes[4] = (byte) (riffSize & 0xFF);
        bytes[5] = (byte) ((riffSize >> 8) & 0xFF);
        bytes[6] = (byte) ((riffSize >> 16) & 0xFF);
        bytes[7] = (byte) ((riffSize >> 24) & 0xFF);
        bytes[8] = 'W'; bytes[9] = 'E'; bytes[10] = 'B'; bytes[11] = 'P';
        bytes[12] = 'V'; bytes[13] = 'P'; bytes[14] = '8'; bytes[15] = 'X';
        bytes[16] = 10; // chunkSize = 10
        int wMinus1 = width - 1;
        int hMinus1 = height - 1;
        bytes[24] = (byte) (wMinus1 & 0xFF);
        bytes[25] = (byte) ((wMinus1 >> 8) & 0xFF);
        bytes[26] = (byte) ((wMinus1 >> 16) & 0xFF);
        bytes[27] = (byte) (hMinus1 & 0xFF);
        bytes[28] = (byte) ((hMinus1 >> 8) & 0xFF);
        bytes[29] = (byte) ((hMinus1 >> 16) & 0xFF);
        return bytes;
    }
}
