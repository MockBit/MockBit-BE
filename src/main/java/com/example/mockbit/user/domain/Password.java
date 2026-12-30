package com.example.mockbit.user.domain;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
@EqualsAndHashCode
public class Password {

    public static final int PASSWORD_MAX_NAME_LENGTH = 14;
    private static final int PASSWORD_MIN_NAME_LENGTH = 8;
    private static final Pattern PASSWORD_PATTERN = Pattern.compile(
            "^(?=.*[a-zA-Z])(?=.*\\d)(?=.*[!@#$%^&*()_+\\-=]).{" + PASSWORD_MIN_NAME_LENGTH + "," + PASSWORD_MAX_NAME_LENGTH + "}$"
    );
    /** 예전 저장 방식(솔트 없는 SHA-256). 예전에 가입한 사용자의 로그인 확인에만 쓴다. */
    private static final String LEGACY_HASH_ALGORITHM = "SHA-256";
    private static final String BCRYPT_PREFIX = "$2";
    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();

    private String value;

    public Password(String password) {
        validatePassword(password);
        this.value = encode(password);
    }

    private void validatePassword(String password) {
        int passwordLength = password.length();
        if (passwordLength < PASSWORD_MIN_NAME_LENGTH || passwordLength > PASSWORD_MAX_NAME_LENGTH) {
            throw new MockBitException(
                    MockbitErrorCode.USER_PASSWORD_LENGTH_INVALID,
                    PASSWORD_MIN_NAME_LENGTH, PASSWORD_MAX_NAME_LENGTH
            );
        }

        Matcher matcher = PASSWORD_PATTERN.matcher(password);
        if (!matcher.matches()) {
            throw new MockBitException(MockbitErrorCode.USER_PASSWORD_FORMAT_INVALID);
        }
    }

    private Password(String encodedValue, boolean encoded) {
        this.value = encodedValue;
    }

    /**
     * 이미 확인된 비밀번호를 지금의 방식(BCrypt)으로 다시 해시한다. 가입 당시 규칙으로 만든 비밀번호라 형식은 다시 검사하지 않는다.
     */
    public static Password rehash(String rawPassword) {
        return new Password(ENCODER.encode(rawPassword), true);
    }

    private String encode(String rawPassword) {
        return ENCODER.encode(rawPassword);
    }

    public boolean isLegacyHash() {
        return value == null || !value.startsWith(BCRYPT_PREFIX);
    }

    private String legacyEncode(String rawPassword) {
        try {
            MessageDigest digest = MessageDigest.getInstance(LEGACY_HASH_ALGORITHM);
            byte[] hashedPassword = digest.digest(rawPassword.getBytes());
            return Base64.getEncoder().encodeToString(hashedPassword);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalArgumentException("해당 해쉬 알고리즘이 존재하지 않습니다.");
        }
    }

    public boolean matches(String rawPassword) {
        if (isLegacyHash()) {
            return value != null && value.equals(legacyEncode(rawPassword));
        }
        return ENCODER.matches(rawPassword, value);
    }
}
