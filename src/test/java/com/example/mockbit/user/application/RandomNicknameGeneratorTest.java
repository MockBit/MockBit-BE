package com.example.mockbit.user.application;

import com.example.mockbit.user.domain.Nickname;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class RandomNicknameGeneratorTest {

    private final RandomNicknameGenerator generator = new RandomNicknameGenerator(new Random(42));

    @Test
    void 꾸미는_말과_동물과_세_자리_숫자로_만든다() {
        for (int i = 0; i < 200; i++) {
            String nickname = generator.generate();

            assertThat(nickname).matches("[가-힣]+[1-9][0-9]{2}");
            String words = nickname.substring(0, nickname.length() - 3);
            assertThat(RandomNicknameGenerator.ADJECTIVES).anyMatch(words::startsWith);
            assertThat(RandomNicknameGenerator.ANIMALS).anyMatch(words::endsWith);
        }
    }

    @Test
    void 가장_긴_조합도_닉네임_규칙에_맞는다() {
        int longestAdjective = RandomNicknameGenerator.ADJECTIVES.stream().mapToInt(String::length).max().orElseThrow();
        int longestAnimal = RandomNicknameGenerator.ANIMALS.stream().mapToInt(String::length).max().orElseThrow();

        assertThat(longestAdjective + longestAnimal + RandomNicknameGenerator.MAX_DIGITS)
                .isLessThanOrEqualTo(Nickname.NICKNAME_MAX_NAME_LENGTH);
        for (int digits = 1; digits <= 9; digits++) {
            for (int i = 0; i < 50; i++) {
                String nickname = generator.generate(digits);
                assertThatCode(() -> new Nickname(nickname)).doesNotThrowAnyException();
            }
        }
    }

    @Test
    void 자릿수를_늘리면_숫자가_그만큼_길어진다() {
        assertThat(generator.generate(3)).matches("[가-힣]+[1-9][0-9]{2}");
        assertThat(generator.generate(5)).matches("[가-힣]+[1-9][0-9]{4}");
        assertThat(generator.generate(99)).matches("[가-힣]+[1-9][0-9]{5}");
        assertThat(generator.generate(0)).matches("[가-힣]+[1-9][0-9]{2}");
    }

    @Test
    void 말과_동물_목록에_겹치는_낱말이_없고_여러_닉네임이_고르게_나온다() {
        assertThat(new HashSet<>(RandomNicknameGenerator.ADJECTIVES)).hasSameSizeAs(RandomNicknameGenerator.ADJECTIVES);
        assertThat(new HashSet<>(RandomNicknameGenerator.ANIMALS)).hasSameSizeAs(RandomNicknameGenerator.ANIMALS);

        Set<String> generated = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            generated.add(generator.generate());
        }
        assertThat(generated.size()).isGreaterThan(290);
    }
}
