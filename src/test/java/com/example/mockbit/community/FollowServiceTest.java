package com.example.mockbit.community;

import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommunityGuard;
import com.example.mockbit.community.application.CommunityProfileService;
import com.example.mockbit.community.application.FollowService;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.response.CommunityProfileAppResponse;
import com.example.mockbit.community.application.response.CommunityUserAppResponse;
import com.example.mockbit.community.application.response.CommunityUserPageAppResponse;
import com.example.mockbit.community.application.response.FollowAppResponse;
import com.example.mockbit.community.domain.Follow;
import com.example.mockbit.community.domain.repository.FollowRepository;
import com.example.mockbit.community.domain.repository.PostRepository;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Map;

import static com.example.mockbit.community.CommunityFixtures.follow;
import static com.example.mockbit.community.CommunityFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FollowServiceTest {

    private FollowRepository followRepository;
    private PostRepository postRepository;
    private UserReader userReader;
    private CommunityGuard communityGuard;
    private FollowService followService;
    private CommunityProfileService profileService;

    private final User alice = user(1, "앨리스");
    private final User bob = user(2, "바비");
    private final User carol = user(3, "캐럴");

    @BeforeEach
    void setUp() {
        followRepository = mock(FollowRepository.class);
        postRepository = mock(PostRepository.class);
        userReader = mock(UserReader.class);
        communityGuard = mock(CommunityGuard.class);
        followService = new FollowService(followRepository, userReader, communityGuard);
        profileService = new CommunityProfileService(userReader, postRepository, followRepository);

        when(userReader.getUser(2L)).thenReturn(bob);
        when(userReader.findAllByIds(anyCollection())).thenReturn(Map.of(1L, alice, 2L, bob, 3L, carol));
    }

    @Test
    void 팔로우하면_관계를_남기고_상대의_팔로워_수를_돌려준다() {
        when(followRepository.countByFolloweeId(2L)).thenReturn(5L);

        FollowAppResponse response = followService.follow(1L, 2L);

        ArgumentCaptor<Follow> saved = ArgumentCaptor.forClass(Follow.class);
        verify(followRepository).save(saved.capture());
        assertThat(saved.getValue().getFollowerId()).isEqualTo(1L);
        assertThat(saved.getValue().getFolloweeId()).isEqualTo(2L);
        assertThat(response).isEqualTo(new FollowAppResponse(true, 5));
    }

    @Test
    void 번호가_작은_사람이_큰_사람을_팔로우하면_자기_행부터_잠근다() {
        followService.follow(1L, 2L);

        InOrder order = inOrder(userReader);
        order.verify(userReader).getMemberForUpdate(1L);
        order.verify(userReader).getUserForUpdate(2L);
    }

    @Test
    void 번호가_큰_사람이_작은_사람을_팔로우하면_상대_행부터_잠근다() {
        followService.follow(3L, 2L);

        InOrder order = inOrder(userReader);
        order.verify(userReader).getUserForUpdate(2L);
        order.verify(userReader).getMemberForUpdate(3L);
    }

    @Test
    void 이미_팔로우하고_있으면_또_남기지_않는다() {
        when(followRepository.existsByFollowerIdAndFolloweeId(1L, 2L)).thenReturn(true);
        when(followRepository.countByFolloweeId(2L)).thenReturn(5L);

        assertThat(followService.follow(1L, 2L)).isEqualTo(new FollowAppResponse(true, 5));
        verify(followRepository, never()).save(any());
    }

    @Test
    void 자기_자신은_팔로우할_수_없다() {
        assertThatThrownBy(() -> followService.follow(1L, 1L))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.CANNOT_FOLLOW_SELF);

        verifyNoInteractions(userReader, followRepository, communityGuard);
    }

    @Test
    void 없는_사용자는_팔로우할_수_없고_로그인하지_않으면_팔로우할_수_없다() {
        when(userReader.getUserForUpdate(404L)).thenThrow(new MockBitException(MockbitErrorCode.USER_NOT_FOUND));

        assertThatThrownBy(() -> followService.follow(1L, 404L))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NOT_FOUND);
        assertThatThrownBy(() -> followService.follow(null, 2L)).isInstanceOf(AuthenticationException.class);

        verify(followRepository, never()).save(any());
    }

    @Test
    void 이용이_정지된_사용자는_팔로우할_수_없지만_취소는_할_수_있다() {
        doThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED))
                .when(communityGuard).requireNotSuspended(1L);
        when(followRepository.countByFolloweeId(2L)).thenReturn(4L);

        assertThatThrownBy(() -> followService.follow(1L, 2L))
                .isInstanceOf(ForbiddenException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.COMMUNITY_SUSPENDED);
        verify(followRepository, never()).save(any());

        assertThat(followService.unfollow(1L, 2L)).isEqualTo(new FollowAppResponse(false, 4));
        verify(followRepository).deleteByFollowerIdAndFolloweeId(1L, 2L);
    }

    @Test
    void 정지_여부는_두_사용자_행을_잠근_뒤에_확인한다() {
        followService.follow(1L, 2L);

        InOrder order = inOrder(userReader, communityGuard, followRepository);
        order.verify(userReader).getMemberForUpdate(1L);
        order.verify(userReader).getUserForUpdate(2L);
        order.verify(communityGuard).requireNotSuspended(1L);
        order.verify(followRepository).save(any());
    }

    @Test
    void 팔로우를_취소하면_관계를_지우고_하지_않은_팔로우를_취소해도_성공이다() {
        when(followRepository.deleteByFollowerIdAndFolloweeId(1L, 2L)).thenReturn(1, 0);
        when(followRepository.countByFolloweeId(2L)).thenReturn(4L);

        assertThat(followService.unfollow(1L, 2L)).isEqualTo(new FollowAppResponse(false, 4));
        assertThat(followService.unfollow(1L, 2L)).isEqualTo(new FollowAppResponse(false, 4));
        verify(userReader, org.mockito.Mockito.times(2)).getMemberForUpdate(1L);
    }

    @Test
    void 팔로워_목록은_최근에_팔로우한_순서이고_보는_사람이_팔로우하는지_표시한다() {
        when(followRepository.findFollowersOf(2L, Long.MAX_VALUE, PageRequest.of(0, 3)))
                .thenReturn(List.of(follow(9, 3, 2), follow(8, 1, 2), follow(7, 5, 2)));
        when(followRepository.findFolloweeIdsAmong(1L, List.of(3L, 1L))).thenReturn(List.of(3L));

        CommunityUserPageAppResponse response = followService.getFollowers(1L, 2L, PageQuery.first(2));

        assertThat(response.users()).extracting(CommunityUserAppResponse::nickname).containsExactly("캐럴", "앨리스");
        assertThat(response.users()).extracting(CommunityUserAppResponse::following).containsExactly(true, false);
        assertThat(response.users()).extracting(CommunityUserAppResponse::me).containsExactly(false, true);
        assertThat(response.nextCursor()).isEqualTo("8");
    }

    @Test
    void 팔로잉_목록은_로그아웃_상태로도_보이고_표시는_모두_꺼진다() {
        when(followRepository.findFollowingsOf(2L, 8L, PageRequest.of(0, 21))).thenReturn(List.of(follow(7, 2, 3), follow(6, 2, 1)));

        CommunityUserPageAppResponse response = followService.getFollowings(null, 2L, new PageQuery("8", 20));

        assertThat(response.users()).extracting(CommunityUserAppResponse::userId).containsExactly(3L, 1L);
        assertThat(response.users()).allSatisfy(user -> {
            assertThat(user.following()).isFalse();
            assertThat(user.me()).isFalse();
        });
        assertThat(response.nextCursor()).isNull();
        verify(followRepository, never()).findFolloweeIdsAmong(any(), any());
    }

    @Test
    void 없는_사용자의_목록과_프로필은_없다고_답한다() {
        when(userReader.getUser(404L)).thenThrow(new MockBitException(MockbitErrorCode.USER_NOT_FOUND));

        assertThatThrownBy(() -> followService.getFollowers(null, 404L, PageQuery.first(20)))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NOT_FOUND);
        assertThatThrownBy(() -> followService.getFollowings(null, 404L, PageQuery.first(20)))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NOT_FOUND);
        assertThatThrownBy(() -> profileService.getProfile(null, 404L))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NOT_FOUND);
    }

    @Test
    void 프로필에는_글_수와_팔로워_팔로잉_수와_보는_사람과의_관계를_담는다() {
        bob.changeProfileImage("0123456789abcdef0123456789abcdef.png");
        when(postRepository.countByAuthorId(2L)).thenReturn(12L);
        when(followRepository.countByFolloweeId(2L)).thenReturn(5L);
        when(followRepository.countByFollowerId(2L)).thenReturn(3L);
        when(followRepository.existsByFollowerIdAndFolloweeId(1L, 2L)).thenReturn(true);

        CommunityProfileAppResponse seenByFollower = profileService.getProfile(1L, 2L);
        CommunityProfileAppResponse seenByGuest = profileService.getProfile(null, 2L);
        CommunityProfileAppResponse seenByMyself = profileService.getProfile(2L, 2L);

        assertThat(seenByFollower).isEqualTo(new CommunityProfileAppResponse(
                2L, "바비", "/api/profile-images/0123456789abcdef0123456789abcdef.png", 12, 5, 3, true, false));
        assertThat(seenByGuest.following()).isFalse();
        assertThat(seenByGuest.me()).isFalse();
        assertThat(seenByMyself.following()).isFalse();
        assertThat(seenByMyself.me()).isTrue();
    }
}
