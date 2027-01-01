package com.example.mockbit.user;

import com.example.mockbit.user.application.ProfileImageUrl;
import com.example.mockbit.user.application.response.DefaultProfileImagesAppResponse;
import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.core.io.ClassPathResource;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultProfileImageTest {

    /** ProfileImageService가 올린 사진에 붙이는 파일 이름의 모양 */
    private static final Pattern UPLOADED_FILE_NAME = Pattern.compile("[0-9a-f]{32}\\.(jpg|png)");

    private static byte[] read(DefaultProfileImage image) throws IOException {
        try (InputStream in = new ClassPathResource(image.resourcePath()).getInputStream()) {
            return in.readAllBytes();
        }
    }

    @Test
    void 기본_프로필_그림은_자축인묘진사오미신유술해_순서의_열두_띠_동물이다() {
        assertThat(DefaultProfileImage.values()).extracting(DefaultProfileImage::key).containsExactly(
                "rat", "ox", "tiger", "rabbit", "dragon", "snake", "horse", "sheep", "monkey", "rooster", "dog", "pig");
        assertThat(DefaultProfileImage.values()).extracting(DefaultProfileImage::displayName).containsExactly(
                "쥐", "소", "호랑이", "토끼", "용", "뱀", "말", "양", "원숭이", "닭", "개", "돼지");
    }

    @ParameterizedTest
    @EnumSource(DefaultProfileImage.class)
    void 그림마다_읽을_수_있는_SVG_파일이_들어_있다(DefaultProfileImage image) throws Exception {
        assertThat(new ClassPathResource(image.resourcePath()).exists())
                .as("%s 파일이 있어야 한다", image.resourcePath()).isTrue();

        byte[] content = read(image);

        assertThat(content).isNotEmpty();
        assertThat(new String(content, StandardCharsets.UTF_8)).startsWith("<svg");
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(content));
        assertThat(document.getDocumentElement().getTagName()).isEqualTo("svg");
        assertThat(document.getDocumentElement().getAttribute("viewBox")).isNotBlank();
    }

    @ParameterizedTest
    @EnumSource(DefaultProfileImage.class)
    void 그림에는_스크립트나_바깥_자원을_부르는_내용이_없다(DefaultProfileImage image) throws Exception {
        String svg = new String(read(image), StandardCharsets.UTF_8).toLowerCase();

        assertThat(svg).doesNotContain("<script", "javascript:", "<foreignobject", "onload=", "onclick=", "onerror=");
        assertThat(svg.replace("http://www.w3.org/", "")).doesNotContain("http://", "https://");
    }

    @Test
    void 그림_파일은_목록에_있는_것만_들어_있다() throws Exception {
        String[] files = new ClassPathResource(DefaultProfileImage.RESOURCE_DIRECTORY).getFile().list();

        assertThat(files).containsExactlyInAnyOrder(Arrays.stream(DefaultProfileImage.values())
                .map(image -> image.key() + ".svg").toArray(String[]::new));
    }

    @ParameterizedTest
    @EnumSource(DefaultProfileImage.class)
    void 이름과_파일_이름으로_같은_그림을_다시_찾는다(DefaultProfileImage image) {
        assertThat(image.fileName()).isEqualTo("default-" + image.key() + ".svg");
        assertThat(image.resourcePath()).isEqualTo("profile-images/default/" + image.key() + ".svg");
        assertThat(DefaultProfileImage.ofKey(image.key())).contains(image);
        assertThat(DefaultProfileImage.ofKey("  " + image.key() + " ")).contains(image);
        assertThat(DefaultProfileImage.ofFileName(image.fileName())).contains(image);
        assertThat(DefaultProfileImage.isDefault(image.fileName())).isTrue();
    }

    @ParameterizedTest
    @EnumSource(DefaultProfileImage.class)
    void 파일_이름은_올린_사진의_파일_이름과_겹치지_않는다(DefaultProfileImage image) {
        assertThat(UPLOADED_FILE_NAME.matcher(image.fileName()).matches()).isFalse();
    }

    @Test
    void 이름과_파일_이름은_서로_겹치지_않는다() {
        assertThat(DefaultProfileImage.values()).extracting(DefaultProfileImage::key).doesNotHaveDuplicates();
        assertThat(DefaultProfileImage.values()).extracting(DefaultProfileImage::fileName).doesNotHaveDuplicates();
        assertThat(DefaultProfileImage.values()).extracting(DefaultProfileImage::displayName).doesNotHaveDuplicates();
    }

    @Test
    void 모르는_이름과_올린_사진의_파일_이름은_기본_그림이_아니다() {
        for (String key : new String[]{null, "", " ", "unicorn", "default-rat.svg", "rat.svg"}) {
            assertThat(DefaultProfileImage.ofKey(key)).isEmpty();
        }
        for (String fileName : new String[]{null, "", "rat", "rat.svg", "default-unicorn.svg", "default-rat.png",
                " default-rat.svg", "0123456789abcdef0123456789abcdef.jpg"}) {
            assertThat(DefaultProfileImage.ofFileName(fileName)).isEmpty();
            assertThat(DefaultProfileImage.isDefault(fileName)).isFalse();
        }
    }

    @Test
    void 화면에_주는_목록은_이름과_보일_이름과_그림_주소를_같은_순서로_담는다() {
        DefaultProfileImagesAppResponse response = DefaultProfileImagesAppResponse.all();

        assertThat(response.images()).hasSize(12);
        assertThat(response.images().get(0))
                .isEqualTo(new DefaultProfileImagesAppResponse.Item("rat", "쥐", "/api/profile-images/default-rat.svg"));
        assertThat(response.images()).extracting(DefaultProfileImagesAppResponse.Item::key).containsExactly(
                Arrays.stream(DefaultProfileImage.values()).map(DefaultProfileImage::key).toArray(String[]::new));
        assertThat(response.images()).allSatisfy(item -> assertThat(item.imageUrl())
                .isEqualTo(ProfileImageUrl.PATH + DefaultProfileImage.ofKey(item.key()).orElseThrow().fileName()));
    }

    @Test
    void 화면에_주는_목록은_배경_색상도_이름과_보일_이름과_색상_값으로_담는다() {
        DefaultProfileImagesAppResponse response = DefaultProfileImagesAppResponse.all();

        assertThat(response.colors()).hasSize(DefaultProfileColor.values().length);
        assertThat(response.colors().get(0)).isEqualTo(new DefaultProfileImagesAppResponse.Color("sky", "하늘", "#CFE6FF"));
        assertThat(response.colors()).extracting(DefaultProfileImagesAppResponse.Color::key).containsExactly(
                Arrays.stream(DefaultProfileColor.values()).map(DefaultProfileColor::key).toArray(String[]::new));
        // 그림 주소에는 색상을 붙이지 않는다. 화면이 고른 색상 이름을 ?color= 뒤에 붙여 미리 본다.
        assertThat(response.images()).allSatisfy(item -> assertThat(item.imageUrl()).doesNotContain("?"));
    }
}
