package com.example.mockbit.user;

import com.example.mockbit.user.domain.Password;
import com.example.mockbit.user.domain.User;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordTest {

    /** 형식만 맞춘 테스트용 값 */
    private static final String RAW = "Sample!234";
    private static final String OTHER = "Sample!235";

    /** 예전 저장 방식: 솔트 없는 SHA-256을 Base64로 */
    private static String legacyHash(String raw) throws Exception {
        return Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
    }

    private static User userWithLegacyPassword() throws Exception {
        User user = new User("tester01", RAW, "테스터");
        Password password = (Password) ReflectionTestUtils.getField(user, "password");
        ReflectionTestUtils.setField(password, "value", legacyHash(RAW));
        return user;
    }

    private static String storedHash(User user) {
        return ((Password) ReflectionTestUtils.getField(user, "password")).getValue();
    }

    @Test
    void 새_비밀번호는_BCrypt로_저장한다() {
        Password password = new Password(RAW);

        assertThat(password.getValue()).startsWith("$2");
        assertThat(password.getValue()).doesNotContain(RAW);
        assertThat(password.isLegacyHash()).isFalse();
        assertThat(password.matches(RAW)).isTrue();
        assertThat(password.matches(OTHER)).isFalse();
    }

    @Test
    void 같은_비밀번호라도_저장_값은_매번_다르다() {
        assertThat(new Password(RAW).getValue()).isNotEqualTo(new Password(RAW).getValue());
    }

    @Test
    void 예전_방식으로_저장된_비밀번호로도_로그인할_수_있다() throws Exception {
        User user = userWithLegacyPassword();

        assertThat(user.isPasswordMismatch(RAW)).isFalse();
        assertThat(user.isPasswordMismatch(OTHER)).isTrue();
    }

    @Test
    void 예전_방식의_비밀번호는_로그인에_성공하면_BCrypt로_바꿔_저장한다() throws Exception {
        User user = userWithLegacyPassword();

        user.upgradePasswordHashIfLegacy(RAW);

        assertThat(storedHash(user)).startsWith("$2");
        assertThat(user.isPasswordMismatch(RAW)).isFalse();
        assertThat(user.isPasswordMismatch(OTHER)).isTrue();
    }

    @Test
    void 틀린_비밀번호로는_저장_값을_바꾸지_않는다() throws Exception {
        User user = userWithLegacyPassword();

        user.upgradePasswordHashIfLegacy(OTHER);

        assertThat(storedHash(user)).isEqualTo(legacyHash(RAW));
    }

    @Test
    void 이미_BCrypt인_비밀번호는_다시_해시하지_않는다() {
        User user = new User("tester01", RAW, "테스터");
        String before = storedHash(user);

        user.upgradePasswordHashIfLegacy(RAW);

        assertThat(storedHash(user)).isEqualTo(before);
    }
}
