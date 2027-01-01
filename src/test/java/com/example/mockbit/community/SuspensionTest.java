package com.example.mockbit.community;

import com.example.mockbit.community.domain.Suspension;
import com.example.mockbit.community.domain.SuspensionType;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class SuspensionTest {

    private static final Instant NOW = Instant.parse("2027-01-01T03:00:00Z");
    private static final Long USER_ID = 2L;
    private static final Long ADMIN_ID = 99L;

    @Test
    void 일시_정지는_정한_날_수가_지나는_순간_끝난다() {
        Suspension suspension = Suspension.temporary(USER_ID, 7, "도배", 55L, ADMIN_ID, NOW);
        Instant endsAt = NOW.plus(Duration.ofDays(7));

        assertThat(suspension.getType()).isEqualTo(SuspensionType.TEMPORARY);
        assertThat(suspension.isPermanent()).isFalse();
        assertThat(suspension.getUserId()).isEqualTo(USER_ID);
        assertThat(suspension.getReason()).isEqualTo("도배");
        assertThat(suspension.getReportId()).isEqualTo(55L);
        assertThat(suspension.getCreatedBy()).isEqualTo(ADMIN_ID);
        assertThat(suspension.getStartsAt()).isEqualTo(NOW);
        assertThat(suspension.getEndsAt()).isEqualTo(endsAt);

        assertThat(suspension.isActiveAt(NOW)).isTrue();
        assertThat(suspension.isActiveAt(endsAt.minusMillis(1))).isTrue();
        assertThat(suspension.isActiveAt(endsAt)).isFalse();
        assertThat(suspension.isActiveAt(endsAt.plusSeconds(1))).isFalse();
    }

    @Test
    void 하루짜리_정지는_스물네_시간_동안_이어진다() {
        Suspension suspension = Suspension.temporary(USER_ID, 1, null, null, ADMIN_ID, NOW);

        assertThat(suspension.getEndsAt()).isEqualTo(Instant.parse("2027-01-02T03:00:00Z"));
        assertThat(suspension.isActiveAt(Instant.parse("2027-01-02T02:59:59Z"))).isTrue();
        assertThat(suspension.isActiveAt(Instant.parse("2027-01-02T03:00:00Z"))).isFalse();
    }

    @Test
    void 영구_정지는_끝나는_시각이_없고_아무리_지나도_효력이_있다() {
        Suspension suspension = Suspension.permanent(USER_ID, "사기", 55L, ADMIN_ID, NOW);

        assertThat(suspension.getType()).isEqualTo(SuspensionType.PERMANENT);
        assertThat(suspension.isPermanent()).isTrue();
        assertThat(suspension.getEndsAt()).isNull();
        assertThat(suspension.isActiveAt(NOW)).isTrue();
        assertThat(suspension.isActiveAt(NOW.plus(Duration.ofDays(365 * 30)))).isTrue();
    }

    @Test
    void 해제하면_남은_기간이_있어도_곧바로_효력이_없고_누가_언제_해제했는지_남는다() {
        Suspension temporary = Suspension.temporary(USER_ID, 7, "도배", null, ADMIN_ID, NOW);
        Suspension permanent = Suspension.permanent(USER_ID, "사기", null, ADMIN_ID, NOW);
        Instant liftedAt = NOW.plusSeconds(3600);

        temporary.lift(100L, liftedAt);
        permanent.lift(100L, liftedAt);

        assertThat(temporary.isActiveAt(liftedAt)).isFalse();
        assertThat(permanent.isActiveAt(liftedAt)).isFalse();
        assertThat(temporary.getLiftedAt()).isEqualTo(liftedAt);
        assertThat(temporary.getLiftedBy()).isEqualTo(100L);
        assertThat(permanent.getLiftedAt()).isEqualTo(liftedAt);
    }

    @Test
    void 이미_해제한_정지를_또_해제해도_처음_해제한_기록이_그대로다() {
        Suspension suspension = Suspension.permanent(USER_ID, "사기", null, ADMIN_ID, NOW);
        Instant first = NOW.plusSeconds(3600);

        suspension.lift(100L, first);
        suspension.lift(200L, first.plusSeconds(3600));

        assertThat(suspension.getLiftedAt()).isEqualTo(first);
        assertThat(suspension.getLiftedBy()).isEqualTo(100L);
    }

    @Test
    void 일시_정지는_365일까지_둘_수_있다() {
        assertThat(Suspension.MAX_DAYS).isEqualTo(365);
        assertThat(Suspension.temporary(USER_ID, Suspension.MAX_DAYS, null, null, ADMIN_ID, NOW).getEndsAt())
                .isEqualTo(NOW.plus(Duration.ofDays(365)));
    }
}
