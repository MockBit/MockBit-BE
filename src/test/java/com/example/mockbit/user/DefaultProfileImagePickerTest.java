package com.example.mockbit.user;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.user.application.DefaultProfileImagePicker;
import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DefaultProfileImagePickerTest {

    /** 늘 정해 둔 순번을 내놓고, 몇 개 가운데 고르라고 했는지 적어 둔다. */
    private static final class FixedRandom implements RandomGenerator {

        private final int index;
        private final List<Integer> bounds = new ArrayList<>();

        private FixedRandom(int index) {
            this.index = index;
        }

        @Override
        public long nextLong() {
            return index;
        }

        @Override
        public int nextInt(int bound) {
            bounds.add(bound);
            return index;
        }
    }

    @Test
    void 고른_이름의_그림을_준다() {
        DefaultProfileImagePicker picker = new DefaultProfileImagePicker(new FixedRandom(0));

        assertThat(picker.pick("tiger")).isEqualTo(DefaultProfileImage.TIGER);
        assertThat(picker.pick(" pig ")).isEqualTo(DefaultProfileImage.PIG);
        assertThat(picker.pickOrRandom("dragon")).isEqualTo(DefaultProfileImage.DRAGON);
    }

    @Test
    void 없는_이름을_고르면_없는_그림이라고_답한다() {
        DefaultProfileImagePicker picker = new DefaultProfileImagePicker(new FixedRandom(0));

        for (String key : new String[]{"unicorn", "default-rat.svg"}) {
            assertThatThrownBy(() -> picker.pick(key))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.DEFAULT_PROFILE_IMAGE_NOT_FOUND);
            assertThatThrownBy(() -> picker.pickOrRandom(key))
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.DEFAULT_PROFILE_IMAGE_NOT_FOUND);
        }
        for (String blank : new String[]{null, "", "  "}) {
            assertThatThrownBy(() -> picker.pick(blank))
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.DEFAULT_PROFILE_IMAGE_NOT_FOUND);
        }
    }

    @Test
    void 고른_이름의_배경_색상을_주고_비워_보냈으면_고르지_않은_것으로_본다() {
        FixedRandom random = new FixedRandom(0);
        DefaultProfileImagePicker picker = new DefaultProfileImagePicker(random);

        assertThat(picker.pickColor("sky")).isEqualTo(DefaultProfileColor.SKY);
        assertThat(picker.pickColor(" charcoal ")).isEqualTo(DefaultProfileColor.CHARCOAL);
        for (String blank : new String[]{null, "", "  "}) {
            assertThat(picker.pickColor(blank)).isNull();
        }
        // 색상은 무작위로 주지 않는다.
        assertThat(random.bounds).isEmpty();
    }

    @Test
    void 없는_배경_색상을_고르면_고를_수_없는_색상이라고_답한다() {
        DefaultProfileImagePicker picker = new DefaultProfileImagePicker(new FixedRandom(0));

        for (String key : new String[]{"rainbow", "SKY", "#CFE6FF", "하늘", "sky,mint"}) {
            assertThatThrownBy(() -> picker.pickColor(key))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.DEFAULT_PROFILE_COLOR_NOT_FOUND);
        }
    }

    @Test
    void 고르지_않았으면_열두_그림_가운데_무작위로_하나를_준다() {
        DefaultProfileImage[] images = DefaultProfileImage.values();
        for (int index = 0; index < images.length; index++) {
            FixedRandom random = new FixedRandom(index);
            DefaultProfileImagePicker picker = new DefaultProfileImagePicker(random);

            assertThat(picker.pickOrRandom(null)).isEqualTo(images[index]);
            assertThat(picker.pickOrRandom("")).isEqualTo(images[index]);
            assertThat(picker.pickOrRandom("   ")).isEqualTo(images[index]);
            assertThat(random.bounds).containsExactly(12, 12, 12);
        }
    }

    @Test
    void 이름을_골랐으면_무작위로_뽑지_않는다() {
        FixedRandom random = new FixedRandom(5);

        new DefaultProfileImagePicker(random).pickOrRandom("rat");

        assertThat(random.bounds).isEmpty();
    }

    @Test
    void 기본_난수로도_목록_안의_그림만_나오고_한_그림에_쏠리지_않는다() {
        DefaultProfileImagePicker picker = new DefaultProfileImagePicker();
        Set<DefaultProfileImage> picked = EnumSet.noneOf(DefaultProfileImage.class);

        for (int attempt = 0; attempt < 500; attempt++) {
            picked.add(picker.pickOrRandom(null));
        }

        assertThat(picked).hasSizeGreaterThan(1);
    }
}
