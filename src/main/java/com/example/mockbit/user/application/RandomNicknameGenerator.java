package com.example.mockbit.user.application;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Random;
import java.util.random.RandomGenerator;

/**
 * '순조로운곰123'처럼 꾸미는 말 + 동물 + 숫자로 된 닉네임을 만든다.
 * 이미 쓰이는 닉네임인지는 따지지 않는다. 그 확인은 부르는 쪽이 한다.
 */
@Component
public class RandomNicknameGenerator {

    static final List<String> ADJECTIVES = List.of(
            "순조로운", "용감한", "느긋한", "씩씩한", "든든한", "명랑한", "차분한", "반짝이는", "재빠른", "슬기로운",
            "대담한", "꾸준한", "엉뚱한", "다정한", "신중한", "날렵한", "유쾌한", "침착한", "당당한", "영리한",
            "부지런한", "행복한", "호기로운", "굳센", "싱그러운", "포근한", "늠름한", "산뜻한", "기운찬", "똑똑한"
    );
    static final List<String> ANIMALS = List.of(
            "곰", "황소", "호랑이", "여우", "수달", "고래", "펭귄", "토끼", "사자", "판다",
            "다람쥐", "부엉이", "돌고래", "고양이", "강아지", "너구리", "코알라", "기린", "거북이", "독수리",
            "늑대", "치타", "물개", "참새", "사슴", "하마", "코끼리", "올빼미", "햄스터", "표범"
    );
    /** 기본은 세 자리 숫자다. 겹치는 닉네임이 많아 다시 만들 때는 자릿수를 늘린다. */
    static final int DEFAULT_DIGITS = 3;
    static final int MAX_DIGITS = 6;

    private final RandomGenerator random;

    public RandomNicknameGenerator() {
        this(new Random());
    }

    public RandomNicknameGenerator(RandomGenerator random) {
        this.random = random;
    }

    public String generate() {
        return generate(DEFAULT_DIGITS);
    }

    /**
     * @param digits 끝에 붙는 숫자의 자릿수. 범위를 벗어나면 가까운 값으로 맞춘다.
     */
    public String generate(int digits) {
        int length = Math.min(Math.max(digits, DEFAULT_DIGITS), MAX_DIGITS);
        int lowest = (int) Math.pow(10, length - 1);
        int number = lowest + random.nextInt(lowest * 9);
        return pick(ADJECTIVES) + pick(ANIMALS) + number;
    }

    private String pick(List<String> words) {
        return words.get(random.nextInt(words.size()));
    }
}
