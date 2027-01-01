package com.example.mockbit.user.application;

import com.example.mockbit.common.exception.MockbitErrorCode;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProfileImageProcessorTest {

    private static final int SIZE = 64;

    private final ProfileImageProcessor processor = new ProfileImageProcessor(SIZE);

    private static void assertColor(BufferedImage image, int x, int y, Color expected) {
        Color actual = new Color(image.getRGB(x, y), true);
        assertThat(Math.abs(actual.getRed() - expected.getRed())).as("red at %d,%d", x, y).isLessThan(40);
        assertThat(Math.abs(actual.getGreen() - expected.getGreen())).as("green at %d,%d", x, y).isLessThan(40);
        assertThat(Math.abs(actual.getBlue() - expected.getBlue())).as("blue at %d,%d", x, y).isLessThan(40);
    }

    /** 왼쪽 위, 오른쪽 위, 왼쪽 아래, 오른쪽 아래 순서로 사분면 가운데의 색을 확인한다. */
    private static void assertQuadrants(BufferedImage image, Color topLeft, Color topRight, Color bottomLeft, Color bottomRight) {
        int near = image.getWidth() / 4;
        int far = image.getWidth() * 3 / 4;
        assertColor(image, near, near, topLeft);
        assertColor(image, far, near, topRight);
        assertColor(image, near, far, bottomLeft);
        assertColor(image, far, far, bottomRight);
    }

    @Test
    void JPEG는_정사각형_JPEG로_다시_만든다() {
        ProcessedProfileImage result = processor.process(ProfileImageTestFiles.jpeg(400, 400));

        assertThat(result.extension()).isEqualTo("jpg");
        assertThat(result.content()).startsWith(0xFF, 0xD8, 0xFF);
        BufferedImage image = ProfileImageTestFiles.read(result.content());
        assertThat(image.getWidth()).isEqualTo(SIZE);
        assertThat(image.getHeight()).isEqualTo(SIZE);
        assertQuadrants(image, Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    @Test
    void 가로로_긴_사진과_세로로_긴_사진은_가운데를_잘라_정사각형으로_만든다() {
        for (byte[] original : new byte[][]{ProfileImageTestFiles.png(600, 200), ProfileImageTestFiles.png(200, 600)}) {
            BufferedImage image = ProfileImageTestFiles.read(processor.process(original).content());

            assertThat(image.getWidth()).isEqualTo(SIZE);
            assertThat(image.getHeight()).isEqualTo(SIZE);
            assertQuadrants(image, Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
        }
    }

    @Test
    void 아주_큰_사진도_정해진_크기로_줄인다() {
        BufferedImage image = ProfileImageTestFiles.read(processor.process(ProfileImageTestFiles.jpeg(3000, 2000)).content());

        assertThat(image.getWidth()).isEqualTo(SIZE);
        assertThat(image.getHeight()).isEqualTo(SIZE);
        assertQuadrants(image, Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    @Test
    void 작은_사진은_키우지_않는다() {
        BufferedImage image = ProfileImageTestFiles.read(processor.process(ProfileImageTestFiles.png(30, 20)).content());

        assertThat(image.getWidth()).isEqualTo(20);
        assertThat(image.getHeight()).isEqualTo(20);
    }

    @Test
    void 투명한_부분이_있는_사진은_PNG로_저장해_투명함을_지킨다() {
        ProcessedProfileImage result = processor.process(ProfileImageTestFiles.transparentPng(200, 200));

        assertThat(result.extension()).isEqualTo("png");
        assertThat(result.content()).startsWith(0x89, 0x50, 0x4E, 0x47);
        BufferedImage image = ProfileImageTestFiles.read(result.content());
        assertThat(new Color(image.getRGB(SIZE / 4, SIZE / 4), true).getAlpha()).isZero();
        assertThat(new Color(image.getRGB(SIZE * 3 / 4, SIZE * 3 / 4), true).getAlpha()).isEqualTo(255);
    }

    @Test
    void GIF도_받는다() {
        ProcessedProfileImage result = processor.process(ProfileImageTestFiles.gif(200, 200));

        BufferedImage image = ProfileImageTestFiles.read(result.content());
        assertThat(image.getWidth()).isEqualTo(SIZE);
        assertQuadrants(image, Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    @Test
    void 촬영_방향_값대로_사진을_바로_세운다() {
        // 6: 시계 방향으로 90도 돌려야 바로 선다. 왼쪽 위(빨강)가 오른쪽 위로 간다.
        assertQuadrants(orient(6), Color.BLUE, Color.RED, Color.WHITE, Color.GREEN);
        // 8: 반시계 방향으로 90도. 왼쪽 위(빨강)가 왼쪽 아래로 간다.
        assertQuadrants(orient(8), Color.GREEN, Color.WHITE, Color.RED, Color.BLUE);
        // 3: 180도
        assertQuadrants(orient(3), Color.WHITE, Color.BLUE, Color.GREEN, Color.RED);
        // 2: 좌우 뒤집기
        assertQuadrants(orient(2), Color.GREEN, Color.RED, Color.WHITE, Color.BLUE);
        // 4: 상하 뒤집기
        assertQuadrants(orient(4), Color.BLUE, Color.WHITE, Color.RED, Color.GREEN);
        // 5: 대각선 뒤집기
        assertQuadrants(orient(5), Color.RED, Color.BLUE, Color.GREEN, Color.WHITE);
        // 7: 반대 대각선 뒤집기
        assertQuadrants(orient(7), Color.WHITE, Color.GREEN, Color.BLUE, Color.RED);
        // 1: 그대로
        assertQuadrants(orient(1), Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    private BufferedImage orient(int orientation) {
        byte[] original = ProfileImageTestFiles.jpegWithOrientation(200, 200, orientation, orientation % 2 == 0);
        return ProfileImageTestFiles.read(processor.process(original).content());
    }

    @Test
    void 다시_만든_파일에는_원본의_부가_정보가_남지_않는다() {
        byte[] original = ProfileImageTestFiles.jpegWithOrientation(200, 200, 6, false);
        assertThat(new String(original, StandardCharsets.ISO_8859_1)).contains("Exif");

        byte[] result = processor.process(original).content();

        assertThat(new String(result, StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
    }

    @Test
    void 사진이_아닌_파일은_거부한다() {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8);
        byte[] webp = {'R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};
        byte[] html = "<html><body>hi</body></html>".getBytes(StandardCharsets.UTF_8);

        for (byte[] content : new byte[][]{svg, webp, html, new byte[0], {1}}) {
            assertThatThrownBy(() -> processor.process(content))
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED);
        }
    }

    @Test
    void 머리_부분만_사진이고_내용이_깨진_파일은_거부한다() {
        byte[] jpeg = ProfileImageTestFiles.jpeg(200, 200);
        byte[] cutJpeg = Arrays.copyOf(jpeg, 20);
        byte[] fakeJpeg = new byte[200];
        fakeJpeg[0] = (byte) 0xFF;
        fakeJpeg[1] = (byte) 0xD8;
        fakeJpeg[2] = (byte) 0xFF;
        byte[] cutPng = Arrays.copyOf(ProfileImageTestFiles.png(200, 200), 12);
        byte[] fakeGif = "GIF89a and then some text".getBytes(StandardCharsets.UTF_8);

        for (byte[] content : new byte[][]{cutJpeg, fakeJpeg, cutPng, fakeGif}) {
            assertThatThrownBy(() -> processor.process(content))
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED);
        }
    }

    @Test
    void 화소가_너무_많은_사진은_풀어_보지_않고_거부한다() throws Exception {
        BufferedImage huge = new BufferedImage(4001, 4000, BufferedImage.TYPE_BYTE_BINARY);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(huge, "png", bytes);

        assertThatThrownBy(() -> processor.process(bytes.toByteArray()))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PROFILE_IMAGE_DIMENSION_TOO_LARGE);
    }
}
