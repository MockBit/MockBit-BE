package com.example.mockbit.user;

import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.ProfileImageProperties;
import com.example.mockbit.user.application.DefaultProfileImagePicker;
import com.example.mockbit.user.application.ProcessedProfileImage;
import com.example.mockbit.user.application.ProfileImageProcessor;
import com.example.mockbit.user.application.ProfileImageService;
import com.example.mockbit.user.application.ProfileImageService.ProfileImageFile;
import com.example.mockbit.user.application.ProfileImageStorage;
import com.example.mockbit.user.application.UserService;
import com.example.mockbit.user.application.response.MyInfoAppResponse;
import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.util.unit.DataSize;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ProfileImageServiceTest {

    private static final Long USER_ID = 1L;
    private static final byte[] ORIGINAL = {9, 9, 9};
    private static final byte[] PROCESSED = {1, 2, 3, 4};

    private UserService userService;
    private ProfileImageProcessor processor;
    private ProfileImageStorage storage;
    private ProfileImageService service;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        processor = mock(ProfileImageProcessor.class);
        storage = mock(ProfileImageStorage.class);
        service = new ProfileImageService(userService, processor, storage,
                new ProfileImageProperties("uploads/profile-images", DataSize.ofMegabytes(5), 512),
                new DefaultProfileImagePicker());

        when(processor.process(ORIGINAL)).thenReturn(new ProcessedProfileImage(PROCESSED, "jpg"));
        when(userService.getMyInfo(USER_ID)).thenReturn(new MyInfoAppResponse(USER_ID, "tester01", "테스터", "/api/profile-images/x.jpg", "USER"));
    }

    @Test
    void 다시_만든_사진을_새_이름으로_저장하고_사용자에_적는다() {
        MyInfoAppResponse response = service.upload(USER_ID, ORIGINAL.length, ORIGINAL);

        ArgumentCaptor<String> fileName = ArgumentCaptor.forClass(String.class);
        verify(storage).save(fileName.capture(), eq(PROCESSED));
        assertThat(fileName.getValue()).matches("[0-9a-f]{32}\\.jpg");
        verify(userService).changeProfileImage(USER_ID, fileName.getValue());
        verify(storage, never()).delete(anyString());
        assertThat(response.profileImageUrl()).isEqualTo("/api/profile-images/x.jpg");
    }

    @Test
    void 사진을_바꾸면_새_사진을_적은_뒤에_예전_파일을_지운다() {
        when(userService.changeProfileImage(eq(USER_ID), anyString())).thenReturn("old.png");

        service.upload(USER_ID, ORIGINAL.length, ORIGINAL);

        InOrder order = inOrder(storage, userService);
        order.verify(storage).save(anyString(), eq(PROCESSED));
        order.verify(userService).changeProfileImage(eq(USER_ID), anyString());
        order.verify(storage).delete("old.png");
    }

    @Test
    void 사용자에_적지_못하면_방금_저장한_파일을_지운다() {
        when(userService.changeProfileImage(eq(USER_ID), anyString())).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service.upload(USER_ID, ORIGINAL.length, ORIGINAL)).isInstanceOf(IllegalStateException.class);

        ArgumentCaptor<String> saved = ArgumentCaptor.forClass(String.class);
        verify(storage).save(saved.capture(), any());
        verify(storage).delete(saved.getValue());
    }

    @Test
    void 빈_파일과_한도를_넘는_파일은_풀어_보지_않고_거부한다() {
        assertThatThrownBy(() -> service.upload(USER_ID, 0, new byte[0]))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PROFILE_IMAGE_EMPTY);
        assertThatThrownBy(() -> service.upload(USER_ID, 0, null))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PROFILE_IMAGE_EMPTY);
        assertThatThrownBy(() -> service.upload(USER_ID, DataSize.ofMegabytes(5).toBytes() + 1, ORIGINAL))
                .isInstanceOf(MockBitException.class)
                .hasMessage("프로필 사진은 5MB 이하만 올릴 수 있습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PROFILE_IMAGE_TOO_LARGE);

        verifyNoInteractions(processor, storage);
    }

    @Test
    void 한도와_같은_크기까지는_받는다() {
        service.upload(USER_ID, DataSize.ofMegabytes(5).toBytes(), ORIGINAL);

        verify(storage).save(anyString(), eq(PROCESSED));
    }

    @Test
    void 탈퇴한_사용자의_토큰이면_사진을_만들기_전에_거부한다() {
        when(userService.getMyInfo(USER_ID)).thenThrow(new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));

        assertThatThrownBy(() -> service.upload(USER_ID, ORIGINAL.length, ORIGINAL)).isInstanceOf(AuthenticationException.class);

        verifyNoInteractions(processor, storage);
    }

    @Test
    void 사진이_아니라고_판단되면_아무것도_저장하지_않는다() {
        when(processor.process(ORIGINAL)).thenThrow(new MockBitException(MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED));

        assertThatThrownBy(() -> service.upload(USER_ID, ORIGINAL.length, ORIGINAL))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED);

        verifyNoInteractions(storage);
        verify(userService, never()).changeProfileImage(any(), any());
    }

    @Test
    void 사진을_지우면_파일도_지운다() {
        when(userService.removeProfileImage(USER_ID)).thenReturn("old.jpg");

        service.remove(USER_ID);

        verify(storage).delete("old.jpg");
    }

    @Test
    void 사진이_없었으면_지울_파일도_없다() {
        when(userService.removeProfileImage(USER_ID)).thenReturn(null);

        service.remove(USER_ID);

        verifyNoInteractions(storage);
    }

    @Test
    void 이_서비스가_만든_이름의_파일만_읽어_준다() {
        String jpg = "0123456789abcdef0123456789abcdef.jpg";
        String png = "0123456789abcdef0123456789abcdef.png";
        when(storage.load(jpg)).thenReturn(Optional.of(PROCESSED));
        when(storage.load(png)).thenReturn(Optional.of(PROCESSED));

        assertThat(service.load(jpg)).get().extracting("contentType").isEqualTo("image/jpeg");
        assertThat(service.load(png)).get().extracting("contentType").isEqualTo("image/png");
        // 올린 사진은 바꾸면 주소도 바뀌므로 같은 주소의 내용은 끝까지 그대로다.
        assertThat(service.load(jpg)).get().extracting(ProfileImageFile::immutable).isEqualTo(true);

        for (String name : new String[]{"../application.yaml", "a.jpg", "0123456789abcdef0123456789abcdef.svg",
                "0123456789ABCDEF0123456789ABCDEF.jpg", "0123456789abcdef0123456789abcdef.jpg/..", "", null}) {
            assertThat(service.load(name)).isEmpty();
        }
        verify(storage, never()).load(argThatIsNotOneOf(jpg, png));
    }

    private static String argThatIsNotOneOf(String first, String second) {
        return org.mockito.ArgumentMatchers.argThat(name -> !first.equals(name) && !second.equals(name));
    }

    @Test
    void 저장소에_없는_파일은_빈_값으로_답한다() {
        when(storage.load(anyString())).thenReturn(Optional.empty());

        assertThat(service.load("0123456789abcdef0123456789abcdef.jpg")).isEmpty();
    }

    @Test
    void 기본_프로필_그림으로_바꾸면_그_그림의_이름을_사용자에_적는다() {
        MyInfoAppResponse response = service.chooseDefault(USER_ID, "tiger", null);

        verify(userService).changeDefaultProfileImage(USER_ID, DefaultProfileImage.TIGER, null);
        verifyNoInteractions(storage, processor);
        assertThat(response.profileImageUrl()).isEqualTo("/api/profile-images/x.jpg");
    }

    @Test
    void 기본_프로필_그림과_함께_배경_색상을_고르면_그_색상도_사용자에_적는다() {
        service.chooseDefault(USER_ID, "tiger", " navy ");

        verify(userService).changeDefaultProfileImage(USER_ID, DefaultProfileImage.TIGER, DefaultProfileColor.NAVY);
        verifyNoInteractions(storage, processor);
    }

    @Test
    void 배경_색상을_비워_보내면_고르지_않은_것으로_본다() {
        service.chooseDefault(USER_ID, "tiger", "");
        service.chooseDefault(USER_ID, "tiger", "   ");

        verify(userService, times(2)).changeDefaultProfileImage(USER_ID, DefaultProfileImage.TIGER, null);
    }

    @Test
    void 없는_배경_색상을_고르면_아무것도_바꾸지_않는다() {
        for (String color : new String[]{"rainbow", "#CFE6FF", "SKY", "sky,mint"}) {
            assertThatThrownBy(() -> service.chooseDefault(USER_ID, "tiger", color))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.DEFAULT_PROFILE_COLOR_NOT_FOUND);
        }

        verifyNoInteractions(userService, storage);
    }

    @Test
    void 올려_둔_사진에서_기본_프로필_그림으로_바꾸면_올린_파일은_지운다() {
        when(userService.changeDefaultProfileImage(USER_ID, DefaultProfileImage.TIGER, DefaultProfileColor.SKY))
                .thenReturn("0123456789abcdef0123456789abcdef.jpg");

        service.chooseDefault(USER_ID, "tiger", "sky");

        verify(storage).delete("0123456789abcdef0123456789abcdef.jpg");
    }

    @Test
    void 기본_프로필_그림에서_다른_기본_그림으로_바꿀_때는_모두가_함께_쓰는_그림을_지우지_않는다() {
        when(userService.changeDefaultProfileImage(USER_ID, DefaultProfileImage.TIGER, null)).thenReturn("default-rat.svg");

        service.chooseDefault(USER_ID, "tiger", null);

        verify(storage, never()).delete(anyString());
    }

    @Test
    void 없는_기본_프로필_그림을_고르면_아무것도_바꾸지_않는다() {
        for (String key : new String[]{"unicorn", "", " ", null, "default-rat.svg"}) {
            assertThatThrownBy(() -> service.chooseDefault(USER_ID, key, "sky"))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.DEFAULT_PROFILE_IMAGE_NOT_FOUND);
        }

        verifyNoInteractions(userService, storage);
    }

    @Test
    void 기본_프로필_그림을_쓰다가_사진을_올리면_기본_그림_파일은_지우지_않는다() {
        when(userService.changeProfileImage(eq(USER_ID), anyString())).thenReturn("default-rat.svg");

        service.upload(USER_ID, ORIGINAL.length, ORIGINAL);

        verify(storage).save(anyString(), eq(PROCESSED));
        verify(storage, never()).delete(anyString());
    }

    @Test
    void 기본_프로필_그림을_쓰다가_사진을_지우면_기본_그림_파일은_지우지_않는다() {
        when(userService.removeProfileImage(USER_ID)).thenReturn("default-pig.svg");

        service.remove(USER_ID);

        verifyNoInteractions(storage);
    }

    @Test
    void 기본_프로필_그림은_저장소가_아니라_서버에_들어_있는_SVG를_읽어_준다() {
        for (DefaultProfileImage image : DefaultProfileImage.values()) {
            ProfileImageFile file = service.load(image.fileName()).orElseThrow();

            assertThat(file.contentType()).isEqualTo("image/svg+xml");
            // 같은 주소로 그림을 고칠 수 있어 브라우저가 끝까지 보관하게 두지 않는다.
            assertThat(file.immutable()).isFalse();
            assertThat(new String(file.content(), StandardCharsets.UTF_8))
                    .startsWith("<svg").contains("aria-label=\"" + image.key() + "\"");
        }

        verifyNoInteractions(storage);
    }

    @Test
    void 기본_프로필_그림과_비슷하지만_없는_이름은_읽어_주지_않는다() {
        for (String name : new String[]{"default-unicorn.svg", "default-rat.png", "rat.svg", "default-.svg", "default-rat.svg/.."}) {
            assertThat(service.load(name)).isEmpty();
            assertThat(service.load(name, "sky")).isEmpty();
        }

        verifyNoInteractions(storage);
    }

    @Test
    void 배경_색상을_고르면_모든_그림에서_배경만_그_색으로_바꿔_준다() {
        for (DefaultProfileImage image : DefaultProfileImage.values()) {
            String original = new String(service.load(image.fileName()).orElseThrow().content(), StandardCharsets.UTF_8);
            // 그림의 맨 앞이 배경 사각형이어야 색을 바꿀 수 있다.
            assertThat(original).as(image.resourcePath())
                    .containsPattern("^<svg[^>]*><rect width=\"120\" height=\"120\" fill=\"#[0-9A-F]{6}\"/>");

            for (DefaultProfileColor color : DefaultProfileColor.values()) {
                ProfileImageFile file = service.load(image.fileName(), color.key()).orElseThrow();
                String painted = new String(file.content(), StandardCharsets.UTF_8);

                assertThat(file.contentType()).isEqualTo("image/svg+xml");
                assertThat(file.immutable()).isFalse();
                assertThat(painted).as("%s + %s", image.key(), color.key())
                        .isEqualTo(original.replaceFirst("fill=\"#[0-9A-F]{6}\"", "fill=\"" + color.hex() + "\""))
                        .contains("<rect width=\"120\" height=\"120\" fill=\"" + color.hex() + "\"/>");
            }
        }

        verifyNoInteractions(storage);
    }

    @Test
    void 배경_색상_이름의_앞뒤_공백은_무시하고_한_번_칠한_그림은_다시_만들지_않는다() {
        byte[] first = service.load("default-rat.svg", "sky").orElseThrow().content();

        assertThat(service.load("default-rat.svg", " sky ").orElseThrow().content()).isSameAs(first);
        assertThat(service.load("default-rat.svg", "mint").orElseThrow().content()).isNotEqualTo(first);
        assertThat(service.load("default-ox.svg", "sky").orElseThrow().content()).isNotEqualTo(first);
    }

    @Test
    void 색상이_없거나_모르는_이름이면_그림의_원래_배경으로_준다() {
        byte[] original = service.load("default-rat.svg").orElseThrow().content();

        for (String color : new String[]{null, "", "  ", "rainbow", "SKY", "#FF0000", "sky,mint", "sky\"/><script>alert(1)</script>"}) {
            assertThat(service.load("default-rat.svg", color).orElseThrow().content()).as("color=%s", color).isEqualTo(original);
        }
        assertThat(new String(original, StandardCharsets.UTF_8)).contains("fill=\"#E4ECFF\"");
    }

    @Test
    void 사용자가_올린_사진에는_배경_색상을_입히지_않는다() {
        String jpg = "0123456789abcdef0123456789abcdef.jpg";
        when(storage.load(jpg)).thenReturn(Optional.of(PROCESSED));

        ProfileImageFile file = service.load(jpg, "sky").orElseThrow();

        assertThat(file.content()).isEqualTo(PROCESSED);
        assertThat(file.contentType()).isEqualTo("image/jpeg");
        assertThat(file.immutable()).isTrue();
    }
}
