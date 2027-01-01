package com.example.mockbit.user;

import com.example.mockbit.user.application.ProfileImageUrl;
import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;
import com.example.mockbit.user.domain.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultProfileColorTest {

    private static User user() {
        return User.createUser("tester01", "abcd1234a1!", "테스터");
    }

    @Test
    void 고를_수_있는_배경_색상은_정해_둔_순서의_열_가지다() {
        assertThat(DefaultProfileColor.values()).extracting(DefaultProfileColor::key).containsExactly(
                "sky", "mint", "lime", "lemon", "apricot", "pink", "lavender", "gray", "navy", "charcoal");
        assertThat(DefaultProfileColor.values()).extracting(DefaultProfileColor::displayName).containsExactly(
                "하늘", "민트", "연두", "레몬", "살구", "분홍", "라벤더", "회색", "남색", "먹색");
    }

    @ParameterizedTest
    @EnumSource(DefaultProfileColor.class)
    void 이름은_주소에_그대로_쓸_수_있는_소문자이고_색상_값은_여섯_자리_16진수다(DefaultProfileColor color) {
        // 이름은 주소의 ?color= 뒤와 사용자 표의 20자 칸에 들어가고, 색상 값은 SVG 안에 그대로 쓰인다.
        assertThat(color.key()).matches("[a-z]{1,20}");
        assertThat(color.hex()).matches("#[0-9A-F]{6}");
        assertThat(color.displayName()).isNotBlank();
    }

    @Test
    void 이름과_보일_이름과_색상_값은_서로_겹치지_않는다() {
        assertThat(DefaultProfileColor.values()).extracting(DefaultProfileColor::key).doesNotHaveDuplicates();
        assertThat(DefaultProfileColor.values()).extracting(DefaultProfileColor::displayName).doesNotHaveDuplicates();
        assertThat(DefaultProfileColor.values()).extracting(DefaultProfileColor::hex).doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @EnumSource(DefaultProfileColor.class)
    void 이름으로_같은_색상을_다시_찾는다(DefaultProfileColor color) {
        assertThat(DefaultProfileColor.ofKey(color.key())).contains(color);
        assertThat(DefaultProfileColor.ofKey("  " + color.key() + " ")).contains(color);
    }

    @Test
    void 목록에_없는_이름으로는_색상을_찾지_못한다() {
        for (String key : new String[]{null, "", "  ", "rainbow", "SKY", "Sky", "#CFE6FF", "하늘", "sky,mint"}) {
            assertThat(DefaultProfileColor.ofKey(key)).as("key=%s", key).isEmpty();
        }
    }

    @Test
    void 기본_프로필_그림에_배경_색상을_골랐으면_주소_뒤에_색상_이름이_붙는다() {
        User user = user();
        user.changeDefaultProfileImage(DefaultProfileImage.RAT, DefaultProfileColor.SKY);

        assertThat(user.getProfileImage()).isEqualTo("default-rat.svg");
        assertThat(user.getProfileColor()).isEqualTo("sky");
        assertThat(ProfileImageUrl.of(user)).isEqualTo("/api/profile-images/default-rat.svg?color=sky");
        assertThat(ProfileImageUrl.of(DefaultProfileImage.PIG, DefaultProfileColor.CHARCOAL))
                .isEqualTo("/api/profile-images/default-pig.svg?color=charcoal");
    }

    @Test
    void 배경_색상을_고르지_않았으면_주소에_아무것도_붙지_않는다() {
        User user = user();
        user.changeDefaultProfileImage(DefaultProfileImage.RAT, null);

        assertThat(user.getProfileColor()).isNull();
        assertThat(ProfileImageUrl.of(user)).isEqualTo("/api/profile-images/default-rat.svg");
        assertThat(ProfileImageUrl.of(DefaultProfileImage.RAT, null)).isEqualTo("/api/profile-images/default-rat.svg");
    }

    @Test
    void 사진이_없거나_사용자가_없으면_주소도_없다() {
        assertThat(ProfileImageUrl.of((User) null)).isNull();
        assertThat(ProfileImageUrl.of(user())).isNull();
    }

    @Test
    void 사진을_올리거나_지우면_골라_둔_배경_색상도_지운다() {
        User user = user();

        user.changeDefaultProfileImage(DefaultProfileImage.RAT, DefaultProfileColor.SKY);
        user.changeProfileImage("0123456789abcdef0123456789abcdef.jpg");
        assertThat(user.getProfileColor()).isNull();
        assertThat(ProfileImageUrl.of(user)).isEqualTo("/api/profile-images/0123456789abcdef0123456789abcdef.jpg");

        user.changeDefaultProfileImage(DefaultProfileImage.RAT, DefaultProfileColor.SKY);
        user.removeProfileImage();
        assertThat(user.getProfileImage()).isNull();
        assertThat(user.getProfileColor()).isNull();
    }

    @Test
    void 더는_고를_수_없게_된_색상이_적혀_있으면_주소에_붙이지_않는다() {
        User user = user();
        user.changeDefaultProfileImage(DefaultProfileImage.RAT, DefaultProfileColor.SKY);
        ReflectionTestUtils.setField(user, "profileColor", "retired");

        assertThat(ProfileImageUrl.of(user)).isEqualTo("/api/profile-images/default-rat.svg");
    }

    @Test
    void 올린_사진에는_색상이_적혀_있어도_주소에_붙이지_않는다() {
        User user = user();
        user.changeProfileImage("0123456789abcdef0123456789abcdef.png");
        ReflectionTestUtils.setField(user, "profileColor", "sky");

        assertThat(ProfileImageUrl.of(user)).isEqualTo("/api/profile-images/0123456789abcdef0123456789abcdef.png");
    }
}
