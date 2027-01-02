package com.example.mockbit.community;

import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.PostImageProcessor;
import com.example.mockbit.community.application.ProcessedPostImage;
import com.example.mockbit.user.application.ProfileImageTestFiles;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PostImageProcessorTest {

    private static final int MAX_SIDE = 100;

    private final PostImageProcessor processor = new PostImageProcessor(MAX_SIDE);

    private static void assertColor(BufferedImage image, int x, int y, Color expected) {
        Color actual = new Color(image.getRGB(x, y), true);
        assertThat(Math.abs(actual.getRed() - expected.getRed())).as("red at %d,%d", x, y).isLessThan(40);
        assertThat(Math.abs(actual.getGreen() - expected.getGreen())).as("green at %d,%d", x, y).isLessThan(40);
        assertThat(Math.abs(actual.getBlue() - expected.getBlue())).as("blue at %d,%d", x, y).isLessThan(40);
    }

    /** 왼쪽 위, 오른쪽 위, 왼쪽 아래, 오른쪽 아래 순서로 사분면 가운데의 색을 확인한다. */
    private static void assertQuadrants(BufferedImage image, Color topLeft, Color topRight, Color bottomLeft, Color bottomRight) {
        int left = image.getWidth() / 4;
        int right = image.getWidth() * 3 / 4;
        int top = image.getHeight() / 4;
        int bottom = image.getHeight() * 3 / 4;
        assertColor(image, left, top, topLeft);
        assertColor(image, right, top, topRight);
        assertColor(image, left, bottom, bottomLeft);
        assertColor(image, right, bottom, bottomRight);
    }

    private static void assertSize(ProcessedPostImage result, int width, int height) {
        BufferedImage image = ProfileImageTestFiles.read(result.content());
        assertThat(result.width()).isEqualTo(width);
        assertThat(result.height()).isEqualTo(height);
        // 알려 주는 크기는 저장된 파일의 실제 화소 크기다.
        assertThat(image.getWidth()).isEqualTo(width);
        assertThat(image.getHeight()).isEqualTo(height);
    }

    @Test
    void 가로로_긴_사진은_자르지_않고_긴_변에_맞춰_비율대로_줄인다() {
        ProcessedPostImage result = processor.process(ProfileImageTestFiles.jpeg(400, 200));

        assertThat(result.extension()).isEqualTo("jpg");
        assertThat(result.content()).startsWith(0xFF, 0xD8, 0xFF);
        assertSize(result, 100, 50);
        assertQuadrants(ProfileImageTestFiles.read(result.content()), Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    @Test
    void 세로로_긴_사진도_비율대로_줄인다() {
        ProcessedPostImage result = processor.process(ProfileImageTestFiles.png(300, 600));

        assertSize(result, 50, 100);
        assertQuadrants(ProfileImageTestFiles.read(result.content()), Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    @Test
    void 아주_큰_사진도_긴_변에_맞춰_줄인다() {
        ProcessedPostImage result = processor.process(ProfileImageTestFiles.jpeg(3000, 2000));

        assertSize(result, 100, 67);
        assertQuadrants(ProfileImageTestFiles.read(result.content()), Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    @Test
    void 작은_사진은_키우지_않는다() {
        assertSize(processor.process(ProfileImageTestFiles.png(30, 20)), 30, 20);
        assertSize(processor.process(ProfileImageTestFiles.jpeg(100, 100)), 100, 100);
    }

    @Test
    void 아주_길쭉한_사진도_짧은_변이_한_화소는_남는다() {
        assertSize(processor.process(ProfileImageTestFiles.png(2000, 4)), 100, 1);
    }

    @Test
    void 투명한_부분이_있는_사진은_PNG로_저장해_투명함을_지킨다() {
        ProcessedPostImage result = processor.process(ProfileImageTestFiles.transparentPng(200, 200));

        assertThat(result.extension()).isEqualTo("png");
        assertThat(result.content()).startsWith(0x89, 0x50, 0x4E, 0x47);
        BufferedImage image = ProfileImageTestFiles.read(result.content());
        assertThat(new Color(image.getRGB(25, 25), true).getAlpha()).isZero();
        assertThat(new Color(image.getRGB(75, 75), true).getAlpha()).isEqualTo(255);
    }

    @Test
    void 투명도_칸은_있지만_투명한_곳이_없는_사진은_JPEG로_저장한다() throws Exception {
        BufferedImage opaque = ProfileImageTestFiles.quadrants(200, 100, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(opaque, "png", bytes);

        ProcessedPostImage result = processor.process(bytes.toByteArray());

        assertThat(result.extension()).isEqualTo("jpg");
        assertSize(result, 100, 50);
        assertQuadrants(ProfileImageTestFiles.read(result.content()), Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    @Test
    void GIF도_받아_멈춘_사진으로_저장한다() {
        ProcessedPostImage result = processor.process(ProfileImageTestFiles.gif(200, 100));

        assertThat(result.extension()).isEqualTo("jpg");
        assertSize(result, 100, 50);
        assertQuadrants(ProfileImageTestFiles.read(result.content()), Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    @Test
    void 촬영_방향_값대로_사진을_바로_세우고_옆으로_누운_사진은_가로와_세로가_바뀐다() {
        // 6: 시계 방향으로 90도 돌려야 바로 선다. 왼쪽 위(빨강)가 오른쪽 위로 간다.
        assertSize(orient(6), 50, 100);
        assertQuadrants(read(orient(6)), Color.BLUE, Color.RED, Color.WHITE, Color.GREEN);
        // 8: 반시계 방향으로 90도. 왼쪽 위(빨강)가 왼쪽 아래로 간다.
        assertSize(orient(8), 50, 100);
        assertQuadrants(read(orient(8)), Color.GREEN, Color.WHITE, Color.RED, Color.BLUE);
        // 5: 대각선 뒤집기, 7: 반대 대각선 뒤집기
        assertSize(orient(5), 50, 100);
        assertQuadrants(read(orient(5)), Color.RED, Color.BLUE, Color.GREEN, Color.WHITE);
        assertSize(orient(7), 50, 100);
        assertQuadrants(read(orient(7)), Color.WHITE, Color.GREEN, Color.BLUE, Color.RED);
        // 3: 180도, 2: 좌우 뒤집기, 4: 상하 뒤집기는 크기가 그대로다.
        assertSize(orient(3), 100, 50);
        assertQuadrants(read(orient(3)), Color.WHITE, Color.BLUE, Color.GREEN, Color.RED);
        assertQuadrants(read(orient(2)), Color.GREEN, Color.RED, Color.WHITE, Color.BLUE);
        assertQuadrants(read(orient(4)), Color.BLUE, Color.WHITE, Color.RED, Color.GREEN);
        // 1: 그대로
        assertSize(orient(1), 100, 50);
        assertQuadrants(read(orient(1)), Color.RED, Color.GREEN, Color.BLUE, Color.WHITE);
    }

    private ProcessedPostImage orient(int orientation) {
        return processor.process(ProfileImageTestFiles.jpegWithOrientation(400, 200, orientation, orientation % 2 == 0));
    }

    private static BufferedImage read(ProcessedPostImage image) {
        return ProfileImageTestFiles.read(image.content());
    }

    @Test
    void 다시_만든_파일에는_원본의_부가_정보가_남지_않는다() {
        byte[] original = ProfileImageTestFiles.jpegWithOrientation(200, 200, 6, false);
        assertThat(new String(original, StandardCharsets.ISO_8859_1)).contains("Exif");

        byte[] result = processor.process(original).content();

        assertThat(new String(result, StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
    }

    @Test
    void 사진이_아니거나_깨진_파일은_거부한다() {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8);
        byte[] webp = {'R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};
        byte[] cutJpeg = Arrays.copyOf(ProfileImageTestFiles.jpeg(200, 200), 20);
        byte[] fakeGif = "GIF89a and then some text".getBytes(StandardCharsets.UTF_8);

        for (byte[] content : new byte[][]{svg, webp, cutJpeg, fakeGif, new byte[0], {1}}) {
            assertThatThrownBy(() -> processor.process(content))
                    .hasMessage("사진은 JPEG, PNG, GIF 형식만 올릴 수 있습니다.")
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_IMAGE_TYPE_NOT_SUPPORTED);
        }
    }

    @Test
    void 화소가_너무_많은_사진은_풀어_보지_않고_거부한다() throws Exception {
        BufferedImage huge = new BufferedImage(4001, 4000, BufferedImage.TYPE_BYTE_BINARY);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(huge, "png", bytes);

        assertThatThrownBy(() -> processor.process(bytes.toByteArray()))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_IMAGE_DIMENSION_TOO_LARGE);
    }
}
