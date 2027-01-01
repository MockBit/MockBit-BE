package com.example.mockbit.community;

import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommunityGuard;
import com.example.mockbit.community.domain.Suspension;
import com.example.mockbit.community.domain.repository.SuspensionRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static com.example.mockbit.community.CommunityFixtures.permanentSuspension;
import static com.example.mockbit.community.CommunityFixtures.temporarySuspension;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommunityGuardTest {

    /** 한국 시간으로 2027-01-01 12:00 */
    private static final Instant NOW = Instant.parse("2027-01-01T03:00:00Z");
    private static final Long USER_ID = 2L;

    private final SuspensionRepository suspensionRepository = mock(SuspensionRepository.class);
    private final CommunityGuard guard = new CommunityGuard(suspensionRepository, Clock.fixed(NOW, ZoneId.of("Asia/Seoul")));

    private void active(Suspension... suspensions) {
        when(suspensionRepository.findActiveByUserId(USER_ID, NOW)).thenReturn(List.of(suspensions));
    }

    @Test
    void 효력이_있는_정지가_없으면_통과시킨다() {
        active();

        assertThatCode(() -> guard.requireNotSuspended(USER_ID)).doesNotThrowAnyException();
        assertThat(guard.currentSuspension(USER_ID)).isEmpty();
        verify(suspensionRepository, org.mockito.Mockito.times(2)).findActiveByUserId(USER_ID, NOW);
    }

    @Test
    void 일시_정지_중이면_언제까지인지를_서비스_시간으로_알려_주며_막는다() {
        active(temporarySuspension(1, USER_ID, 7, NOW));

        assertThatThrownBy(() -> guard.requireNotSuspended(USER_ID))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("커뮤니티 이용이 정지되었습니다. (2027-01-08 12:00까지)")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMUNITY_SUSPENDED);
    }

    @Test
    void 끝나는_시각은_시계의_시간대에_맞춰_적는다() {
        CommunityGuard utcGuard = new CommunityGuard(suspensionRepository, Clock.fixed(NOW, ZoneOffset.UTC));
        active(temporarySuspension(1, USER_ID, 7, NOW));

        assertThatThrownBy(() -> utcGuard.requireNotSuspended(USER_ID))
                .hasMessage("커뮤니티 이용이 정지되었습니다. (2027-01-08 03:00까지)");
    }

    @Test
    void 영구_정지면_기간_없이_영구_정지라고_알려_주며_막는다() {
        active(permanentSuspension(1, USER_ID, NOW));

        assertThatThrownBy(() -> guard.requireNotSuspended(USER_ID))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("커뮤니티 이용이 영구 정지되었습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMUNITY_SUSPENDED);
    }

    @Test
    void 정지가_여러_개면_어떤_순서로_읽히든_영구_정지를_고른다() {
        Suspension shortOne = temporarySuspension(1, USER_ID, 3, NOW);
        Suspension permanent = permanentSuspension(2, USER_ID, NOW);
        Suspension longOne = temporarySuspension(3, USER_ID, 30, NOW);

        for (List<Suspension> order : List.of(
                List.of(shortOne, permanent, longOne), List.of(permanent, shortOne, longOne), List.of(longOne, shortOne, permanent))) {
            when(suspensionRepository.findActiveByUserId(USER_ID, NOW)).thenReturn(order);

            assertThat(guard.currentSuspension(USER_ID)).containsSame(permanent);
        }
        assertThatThrownBy(() -> guard.requireNotSuspended(USER_ID)).hasMessage("커뮤니티 이용이 영구 정지되었습니다.");
    }

    @Test
    void 일시_정지만_여러_개면_어떤_순서로_읽히든_가장_늦게_끝나는_것을_고른다() {
        Suspension threeDays = temporarySuspension(1, USER_ID, 3, NOW);
        Suspension thirtyDays = temporarySuspension(2, USER_ID, 30, NOW);
        Suspension sevenDays = temporarySuspension(3, USER_ID, 7, NOW);

        for (List<Suspension> order : List.of(
                List.of(threeDays, thirtyDays, sevenDays), List.of(thirtyDays, sevenDays, threeDays), List.of(sevenDays, threeDays, thirtyDays))) {
            when(suspensionRepository.findActiveByUserId(USER_ID, NOW)).thenReturn(order);

            assertThat(guard.currentSuspension(USER_ID)).containsSame(thirtyDays);
        }
        assertThatThrownBy(() -> guard.requireNotSuspended(USER_ID))
                .hasMessage("커뮤니티 이용이 정지되었습니다. (2027-01-31 12:00까지)");
    }

    @Test
    void 정지가_하나면_그것이_지금의_정지다() {
        Suspension only = temporarySuspension(1, USER_ID, 3, NOW);
        active(only);

        assertThat(guard.currentSuspension(USER_ID)).containsSame(only);
    }
}
