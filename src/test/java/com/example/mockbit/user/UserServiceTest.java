package com.example.mockbit.user;

import com.example.mockbit.account.application.AccountClosingService;
import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.CommunityDataRemover;
import com.example.mockbit.suggestion.application.SuggestionService;
import com.example.mockbit.user.application.DefaultProfileImagePicker;
import com.example.mockbit.user.application.ProfileImageStorage;
import com.example.mockbit.user.application.RandomNicknameGenerator;
import com.example.mockbit.user.application.UserService;
import com.example.mockbit.user.application.request.PasswordChangeAppRequest;
import com.example.mockbit.user.application.request.UserJoinAppRequest;
import com.example.mockbit.user.application.request.UserLoginAppRequest;
import com.example.mockbit.user.application.request.UserUpdateAppRequest;
import com.example.mockbit.user.application.request.UserWithdrawAppRequest;
import com.example.mockbit.user.application.response.MyInfoAppResponse;
import com.example.mockbit.user.application.ProfileImageUrl;
import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;
import com.example.mockbit.user.domain.Nickname;
import com.example.mockbit.user.domain.User;
import com.example.mockbit.user.domain.UserRole;
import com.example.mockbit.user.domain.Userid;
import com.example.mockbit.user.domain.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final Long USER_ID = 1L;
    private static final String CURRENT = "Current1!";
    private static final String NEXT = "Changed2@";
    private static final String TOKEN = "current-token";
    /** 무작위로 고를 때 늘 네 번째 그림(토끼)이 나오게 한다. */
    private static final int RANDOM_INDEX = 3;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccountService accountService;

    @Mock
    private AccountClosingService accountClosingService;

    @Mock
    private CommunityDataRemover communityDataRemover;

    @Mock
    private SuggestionService suggestionService;

    @Mock
    private ProfileImageStorage profileImageStorage;

    @Mock
    private RandomNicknameGenerator nicknameGenerator;

    @Spy
    private DefaultProfileImagePicker defaultProfileImagePicker = new DefaultProfileImagePicker(new RandomGenerator() {
        @Override
        public long nextLong() {
            return RANDOM_INDEX;
        }

        @Override
        public int nextInt(int bound) {
            return RANDOM_INDEX;
        }
    });

    @Mock
    private AuthService authService;

    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private UserService userService;

    private User user;

    @BeforeEach
    void setUp() {
        user = User.createUser("tester01", CURRENT, "테스터");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        lenient().when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        lenient().when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
    }

    @Test
    void 내_정보는_아이디와_닉네임을_문자열로_돌려준다() {
        MyInfoAppResponse response = userService.getMyInfo(USER_ID);

        assertThat(response.userid()).isEqualTo("tester01");
        assertThat(response.nickname()).isEqualTo("테스터");
    }

    @Test
    void 내_정보에는_일반_사용자인지_관리자인지가_담긴다() {
        assertThat(userService.getMyInfo(USER_ID).role()).isEqualTo("USER");

        user.grantAdmin();

        assertThat(userService.getMyInfo(USER_ID).role()).isEqualTo("ADMIN");
    }

    @Test
    void 로그인은_사용자_행을_잠그고_비밀번호를_확인한_뒤_새_세션의_토큰을_돌려준다() {
        when(userRepository.findByUserid(new Userid("tester01"))).thenReturn(Optional.of(user));
        when(authService.createUserToken(USER_ID)).thenReturn("new-token");

        String token = userService.login(new UserLoginAppRequest("tester01", CURRENT));

        assertThat(token).isEqualTo("new-token");
        InOrder order = inOrder(userRepository, entityManager, authService);
        order.verify(userRepository).findByIdForUpdate(USER_ID);
        order.verify(entityManager).refresh(user, LockModeType.PESSIMISTIC_WRITE);
        order.verify(authService).createUserToken(USER_ID);
    }

    @Test
    void 비밀번호가_틀리거나_없는_아이디면_세션을_만들지_않는다() {
        when(userRepository.findByUserid(new Userid("tester01"))).thenReturn(Optional.of(user));
        when(userRepository.findByUserid(new Userid("nobody01"))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.login(new UserLoginAppRequest("tester01", "Wrong999!")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ID_PASSWORD_INVALID);
        assertThatThrownBy(() -> userService.login(new UserLoginAppRequest("nobody01", CURRENT)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ID_PASSWORD_INVALID);

        verifyNoInteractions(authService);
    }

    @Test
    void 아이디를_확인한_뒤_잠그기_전에_탈퇴한_사용자는_로그인하지_못한다() {
        when(userRepository.findByUserid(new Userid("tester01"))).thenReturn(Optional.of(user));
        when(userRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.login(new UserLoginAppRequest("tester01", CURRENT)))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ID_PASSWORD_INVALID);

        verifyNoInteractions(authService);
    }

    @Test
    void 현재_비밀번호가_맞으면_새_비밀번호로_바꾼다() {
        userService.changePassword(USER_ID, new PasswordChangeAppRequest(CURRENT, NEXT), TOKEN);

        assertThat(user.isPasswordMismatch(NEXT)).isFalse();
        assertThat(user.isPasswordMismatch(CURRENT)).isTrue();
    }

    @Test
    void 비밀번호를_바꾸면_사용자_행을_잠근_채_바꾸고_지금_로그인만_남기고_나머지를_끊는다() {
        userService.changePassword(USER_ID, new PasswordChangeAppRequest(CURRENT, NEXT), TOKEN);

        InOrder order = inOrder(userRepository, entityManager, authService);
        order.verify(userRepository).findByIdForUpdate(USER_ID);
        order.verify(entityManager).refresh(user, LockModeType.PESSIMISTIC_WRITE);
        order.verify(authService).expireOtherSessions(USER_ID, TOKEN);
        verify(authService, never()).expireAllSessions(any());
    }

    @Test
    void 비밀번호를_바꾸지_못하면_다른_로그인을_끊지_않는다() {
        assertThatThrownBy(() -> userService.changePassword(USER_ID, new PasswordChangeAppRequest("Wrong999!", NEXT), TOKEN))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PASSWORD_MISMATCH);
        assertThatThrownBy(() -> userService.changePassword(USER_ID, new PasswordChangeAppRequest(CURRENT, CURRENT), TOKEN))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SAME_AS_CURRENT_PASSWORD);
        assertThatThrownBy(() -> userService.changePassword(USER_ID, new PasswordChangeAppRequest(CURRENT, "short1!"), TOKEN))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_PASSWORD_LENGTH_INVALID);

        verifyNoInteractions(authService);
    }

    @Test
    void 현재_비밀번호가_틀리면_바꾸지_않는다() {
        assertThatThrownBy(() -> userService.changePassword(USER_ID, new PasswordChangeAppRequest("Wrong999!", NEXT), TOKEN))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PASSWORD_MISMATCH);
        assertThatThrownBy(() -> userService.changePassword(USER_ID, new PasswordChangeAppRequest(null, NEXT), TOKEN))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PASSWORD_MISMATCH);

        assertThat(user.isPasswordMismatch(CURRENT)).isFalse();
    }

    @Test
    void 새_비밀번호가_현재와_같으면_거부한다() {
        assertThatThrownBy(() -> userService.changePassword(USER_ID, new PasswordChangeAppRequest(CURRENT, CURRENT), TOKEN))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.SAME_AS_CURRENT_PASSWORD);
    }

    @Test
    void 새_비밀번호도_가입할_때와_같은_규칙을_따른다() {
        assertThatThrownBy(() -> userService.changePassword(USER_ID, new PasswordChangeAppRequest(CURRENT, "short1!"), TOKEN))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_PASSWORD_LENGTH_INVALID);
        assertThatThrownBy(() -> userService.changePassword(USER_ID, new PasswordChangeAppRequest(CURRENT, "onlyletters"), TOKEN))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_PASSWORD_FORMAT_INVALID);
        assertThatThrownBy(() -> userService.changePassword(USER_ID, new PasswordChangeAppRequest(CURRENT, null), TOKEN))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_PASSWORD_FORMAT_INVALID);

        assertThat(user.isPasswordMismatch(CURRENT)).isFalse();
    }

    @Test
    void 닉네임_변경_요청으로는_비밀번호가_바뀌지_않는다() {
        userService.updateUser(USER_ID, new UserUpdateAppRequest(null, "새닉네임"));

        assertThat(user.getNickname().getValue()).isEqualTo("새닉네임");
        assertThat(user.isPasswordMismatch(CURRENT)).isFalse();
    }

    @Test
    void 탈퇴는_사용자_행을_잠그고_비밀번호를_확인한_뒤_커뮤니티_활동과_거래_데이터와_사용자를_지운다() {
        userService.withdraw(USER_ID, new UserWithdrawAppRequest(CURRENT));

        InOrder order = inOrder(communityDataRemover, suggestionService, accountClosingService, userRepository);
        order.verify(userRepository).findByIdForUpdate(USER_ID);
        order.verify(communityDataRemover).removeAllOf(USER_ID);
        order.verify(suggestionService).removeAllOf(USER_ID);
        order.verify(accountClosingService).closeAccount(USER_ID);
        order.verify(userRepository).delete(user);
        verify(profileImageStorage, never()).delete(any());
    }

    @Test
    void 탈퇴하면_프로필_사진_파일도_지운다() {
        user.changeProfileImage("0123456789abcdef0123456789abcdef.jpg");

        userService.withdraw(USER_ID, new UserWithdrawAppRequest(CURRENT));

        verify(profileImageStorage).delete("0123456789abcdef0123456789abcdef.jpg");
    }

    @Test
    void 탈퇴해도_모두가_함께_쓰는_기본_프로필_그림은_지우지_않는다() {
        user.changeProfileImage("default-tiger.svg");

        userService.withdraw(USER_ID, new UserWithdrawAppRequest(CURRENT));

        verify(userRepository).delete(user);
        verify(profileImageStorage, never()).delete(any());
    }

    @Test
    void 탈퇴하면_그_사용자의_로그인을_모두_끊는다() {
        userService.withdraw(USER_ID, new UserWithdrawAppRequest(CURRENT));

        InOrder order = inOrder(userRepository, authService);
        order.verify(userRepository).delete(user);
        order.verify(authService).expireAllSessions(USER_ID);
    }

    @Test
    void 비밀번호가_틀리면_탈퇴하지_않는다() {
        assertThatThrownBy(() -> userService.withdraw(USER_ID, new UserWithdrawAppRequest("Wrong999!")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PASSWORD_MISMATCH);
        assertThatThrownBy(() -> userService.withdraw(USER_ID, new UserWithdrawAppRequest(" ")))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.PASSWORD_MISMATCH);

        verify(communityDataRemover, never()).removeAllOf(any());
        verify(suggestionService, never()).removeAllOf(any());
        verify(accountClosingService, never()).closeAccount(any());
        verify(userRepository, never()).delete(any());
        verify(authService, never()).expireAllSessions(any());
    }

    @Test
    void 이미_탈퇴한_사용자의_토큰으로는_내_정보를_쓸_수_없다() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getMyInfo(USER_ID))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ONLY_FOR_MEMBER);
        assertThatThrownBy(() -> userService.getMyInfo(null))
                .isInstanceOf(AuthenticationException.class);
    }

    @Test
    void 탈퇴한_사용자는_토큰이_남아_있어도_로그인_상태가_아니다() {
        when(userRepository.existsById(USER_ID)).thenReturn(false);
        assertThat(userService.isLoggedIn("token", USER_ID)).isFalse();

        when(userRepository.existsById(USER_ID)).thenReturn(true);
        assertThat(userService.isLoggedIn("token", USER_ID)).isTrue();
        assertThat(userService.isLoggedIn(null, USER_ID)).isFalse();
    }

    @Test
    void 닉네임을_바꾸고_바뀐_내_정보를_돌려준다() {
        MyInfoAppResponse response = userService.changeNickname(USER_ID, "  새닉네임  ");

        assertThat(response.nickname()).isEqualTo("새닉네임");
        assertThat(user.getNickname().getValue()).isEqualTo("새닉네임");
        verify(userRepository).flush();
    }

    @Test
    void 다른_사람이_쓰는_닉네임으로는_바꿀_수_없다() {
        when(userRepository.findByNickname(new Nickname("이미있음"))).thenReturn(Optional.of(User.createUser("other001", CURRENT, "이미있음")));

        assertThatThrownBy(() -> userService.changeNickname(USER_ID, "이미있음"))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NICKNAME_ALREADY_EXIST);
        assertThat(user.getNickname().getValue()).isEqualTo("테스터");
    }

    @Test
    void 확인한_직후에_다른_사람이_먼저_가져간_닉네임도_중복으로_답한다() {
        doThrow(new DataIntegrityViolationException("duplicate")).when(userRepository).flush();

        assertThatThrownBy(() -> userService.changeNickname(USER_ID, "새닉네임"))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NICKNAME_ALREADY_EXIST);
    }

    @Test
    void 지금_닉네임과_같으면_중복_확인_없이_그대로_둔다() {
        MyInfoAppResponse response = userService.changeNickname(USER_ID, "테스터");

        assertThat(response.nickname()).isEqualTo("테스터");
        verify(userRepository, never()).findByNickname(any());
        verify(userRepository, never()).flush();
    }

    @Test
    void 닉네임_길이_규칙을_벗어나면_바꾸지_않는다() {
        assertThatThrownBy(() -> userService.changeNickname(USER_ID, "   "))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NICKNAME_LENGTH_INVALID);
        assertThatThrownBy(() -> userService.changeNickname(USER_ID, null))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NICKNAME_LENGTH_INVALID);
        assertThatThrownBy(() -> userService.changeNickname(USER_ID, "가".repeat(15)))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NICKNAME_LENGTH_INVALID);

        assertThat(user.getNickname().getValue()).isEqualTo("테스터");
    }

    @Test
    void 자동_닉네임은_쓰이지_않는_것이_나올_때까지_다시_만든다() {
        when(nicknameGenerator.generate(3)).thenReturn("순조로운곰123", "용감한여우456");
        when(userRepository.findByNickname(new Nickname("순조로운곰123")))
                .thenReturn(Optional.of(User.createUser("other001", CURRENT, "순조로운곰123")));
        when(userRepository.findByNickname(new Nickname("용감한여우456"))).thenReturn(Optional.empty());

        assertThat(userService.generateNickname()).isEqualTo("용감한여우456");
    }

    @Test
    void 자동_닉네임이_계속_겹치면_숫자_자릿수를_늘리다가_끝내_실패로_답한다() {
        when(nicknameGenerator.generate(anyInt())).thenReturn("순조로운곰123");
        when(userRepository.findByNickname(any()))
                .thenReturn(Optional.of(User.createUser("other001", CURRENT, "순조로운곰123")));

        assertThatThrownBy(() -> userService.generateNickname())
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NICKNAME_GENERATION_FAILED);

        verify(nicknameGenerator, times(5)).generate(3);
        verify(nicknameGenerator, times(5)).generate(4);
        verify(nicknameGenerator, times(5)).generate(6);
    }

    @Test
    void 닉네임_없이_가입하면_자동_닉네임을_붙인다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(any())).thenReturn(Optional.empty());
        when(nicknameGenerator.generate(3)).thenReturn("순조로운곰123");

        userService.join(new UserJoinAppRequest("newbie001", CURRENT, "  ", null, null));
        userService.join(new UserJoinAppRequest("newbie002", CURRENT, null, null, null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(2)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(joined -> joined.getNickname().getValue())
                .containsExactly("순조로운곰123", "순조로운곰123");
        verify(accountService, times(2)).createAccountForUser(any());
    }

    @Test
    void 닉네임을_적어_가입하면_앞뒤_공백을_뺀_그_닉네임을_쓴다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(new Nickname("직접정함"))).thenReturn(Optional.empty());

        userService.join(new UserJoinAppRequest("newbie001", CURRENT, " 직접정함 ", null, null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getNickname().getValue()).isEqualTo("직접정함");
        verify(nicknameGenerator, never()).generate(anyInt());
    }

    @Test
    void 가입할_때_이미_쓰이는_닉네임이면_거부한다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(new Nickname("테스터"))).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> userService.join(new UserJoinAppRequest("newbie001", CURRENT, "테스터", null, null)))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.USER_NICKNAME_ALREADY_EXIST);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void 가입할_때_고른_기본_프로필_그림을_프로필_사진으로_한다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(any())).thenReturn(Optional.empty());

        userService.join(new UserJoinAppRequest("newbie001", CURRENT, "직접정함", " dragon ", null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getProfileImage()).isEqualTo("default-dragon.svg");
        assertThat(saved.getValue().getRole()).isEqualTo(UserRole.USER);
    }

    @Test
    void 가입할_때_그림을_고르지_않으면_아무거나_하나를_준다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(any())).thenReturn(Optional.empty());

        userService.join(new UserJoinAppRequest("newbie001", CURRENT, "직접정함", null, null));
        userService.join(new UserJoinAppRequest("newbie002", CURRENT, "직접정함2", "  ", null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(2)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(User::getProfileImage)
                .containsExactly("default-rabbit.svg", "default-rabbit.svg");
    }

    @Test
    void 가입할_때_고른_배경_색상을_그림과_함께_적는다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(any())).thenReturn(Optional.empty());

        userService.join(new UserJoinAppRequest("newbie001", CURRENT, "직접정함", "dragon", " navy "));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getProfileImage()).isEqualTo("default-dragon.svg");
        assertThat(saved.getValue().getProfileColor()).isEqualTo("navy");
        assertThat(ProfileImageUrl.of(saved.getValue())).isEqualTo("/api/profile-images/default-dragon.svg?color=navy");
    }

    @Test
    void 가입할_때_배경_색상을_고르지_않으면_그림의_원래_배경을_쓴다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(any())).thenReturn(Optional.empty());

        userService.join(new UserJoinAppRequest("newbie001", CURRENT, "직접정함", "dragon", null));
        userService.join(new UserJoinAppRequest("newbie002", CURRENT, "직접정함2", "dragon", ""));
        userService.join(new UserJoinAppRequest("newbie003", CURRENT, "직접정함3", "dragon", "  "));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(3)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(User::getProfileColor).containsOnlyNulls();
        assertThat(saved.getAllValues()).extracting(ProfileImageUrl::of)
                .containsOnly("/api/profile-images/default-dragon.svg");
    }

    @Test
    void 가입할_때_그림은_고르지_않고_배경_색상만_고르면_아무_그림에나_그_색상을_입힌다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(any())).thenReturn(Optional.empty());

        userService.join(new UserJoinAppRequest("newbie001", CURRENT, "직접정함", null, "mint"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(ProfileImageUrl.of(saved.getValue())).isEqualTo("/api/profile-images/default-rabbit.svg?color=mint");
    }

    @Test
    void 가입할_때_없는_배경_색상을_고르면_가입시키지_않는다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(any())).thenReturn(Optional.empty());

        for (String color : new String[]{"rainbow", "#CFE6FF", "SKY"}) {
            assertThatThrownBy(() -> userService.join(new UserJoinAppRequest("newbie001", CURRENT, "직접정함", "dragon", color)))
                    .isInstanceOf(MockBitException.class)
                    .extracting("errorCode").isEqualTo(MockbitErrorCode.DEFAULT_PROFILE_COLOR_NOT_FOUND);
        }

        verify(userRepository, never()).saveAndFlush(any());
        verify(accountService, never()).createAccountForUser(any());
    }

    @Test
    void 가입할_때_없는_그림을_고르면_가입시키지_않는다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.join(new UserJoinAppRequest("newbie001", CURRENT, "직접정함", "unicorn", null)))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.DEFAULT_PROFILE_IMAGE_NOT_FOUND);

        verify(userRepository, never()).saveAndFlush(any());
        verify(accountService, never()).createAccountForUser(any());
    }

    @Test
    void 없는_아이디면_관리자_계정을_새로_만들고_계좌도_만든다() {
        when(userRepository.findByUserid(new Userid("admin0001"))).thenReturn(Optional.empty());
        when(userRepository.findByNickname(new Nickname("운영자"))).thenReturn(Optional.empty());

        userService.ensureAdmin("admin0001", CURRENT, " 운영자 ");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        User admin = saved.getValue();
        assertThat(admin.isAdmin()).isTrue();
        assertThat(admin.getUserid().getValue()).isEqualTo("admin0001");
        assertThat(admin.getNickname().getValue()).isEqualTo("운영자");
        assertThat(admin.isPasswordMismatch(CURRENT)).isFalse();
        assertThat(admin.getProfileImage()).isEqualTo("default-rabbit.svg");
        verify(accountService).createAccountForUser(admin);
    }

    @Test
    void 관리자_닉네임을_적지_않으면_관리자라고_하고_그_이름이_쓰이고_있으면_자동으로_만든다() {
        when(userRepository.findByUserid(any())).thenReturn(Optional.empty());
        when(userRepository.findByNickname(new Nickname("관리자"))).thenReturn(Optional.empty(), Optional.of(user));
        when(userRepository.findByNickname(new Nickname("순조로운곰123"))).thenReturn(Optional.empty());
        when(nicknameGenerator.generate(3)).thenReturn("순조로운곰123");

        userService.ensureAdmin("admin0001", CURRENT, null);
        userService.ensureAdmin("admin0002", CURRENT, "  ");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(2)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(admin -> admin.getNickname().getValue())
                .containsExactly("관리자", "순조로운곰123");
    }

    @Test
    void 이미_있는_아이디면_관리자_권한만_주고_비밀번호와_계좌는_건드리지_않는다() {
        when(userRepository.findByUserid(new Userid("tester01"))).thenReturn(Optional.of(user));

        userService.ensureAdmin("tester01", NEXT, "운영자");

        assertThat(user.isAdmin()).isTrue();
        assertThat(user.isPasswordMismatch(CURRENT)).isFalse();
        assertThat(user.getNickname().getValue()).isEqualTo("테스터");
        verify(userRepository, never()).saveAndFlush(any());
        verify(accountService, never()).createAccountForUser(any());
    }

    @Test
    void 프로필_사진을_바꾸면_예전_파일_이름을_돌려준다() {
        assertThat(userService.changeProfileImage(USER_ID, "a.jpg")).isNull();
        assertThat(userService.changeProfileImage(USER_ID, "b.png")).isEqualTo("a.jpg");
        // 잠근 뒤에 다시 읽어, 같은 요청에서 먼저 읽어 둔 값으로 예전 파일 이름을 판단하지 않는다.
        verify(entityManager, times(2)).refresh(user, LockModeType.PESSIMISTIC_WRITE);
        assertThat(userService.getMyInfo(USER_ID).profileImageUrl()).isEqualTo("/api/profile-images/b.png");

        assertThat(userService.removeProfileImage(USER_ID)).isEqualTo("b.png");
        assertThat(userService.removeProfileImage(USER_ID)).isNull();
        assertThat(userService.getMyInfo(USER_ID).profileImageUrl()).isNull();
    }

    @Test
    void 기본_프로필_그림과_배경_색상으로_바꾸면_주소에_색상이_붙고_예전_파일_이름을_돌려준다() {
        assertThat(userService.changeProfileImage(USER_ID, "a.jpg")).isNull();

        assertThat(userService.changeDefaultProfileImage(USER_ID, DefaultProfileImage.TIGER, DefaultProfileColor.NAVY))
                .isEqualTo("a.jpg");
        assertThat(userService.getMyInfo(USER_ID).profileImageUrl())
                .isEqualTo("/api/profile-images/default-tiger.svg?color=navy");
        verify(entityManager, times(2)).refresh(user, LockModeType.PESSIMISTIC_WRITE);

        // 색상 없이 다시 고르면 그림의 원래 배경으로 돌아간다.
        assertThat(userService.changeDefaultProfileImage(USER_ID, DefaultProfileImage.RAT, null))
                .isEqualTo("default-tiger.svg");
        assertThat(user.getProfileColor()).isNull();
        assertThat(userService.getMyInfo(USER_ID).profileImageUrl()).isEqualTo("/api/profile-images/default-rat.svg");
    }

    @Test
    void 배경_색상을_고른_뒤_사진을_올리거나_지우면_색상도_지운다() {
        userService.changeDefaultProfileImage(USER_ID, DefaultProfileImage.TIGER, DefaultProfileColor.SKY);
        assertThat(userService.changeProfileImage(USER_ID, "a.jpg")).isEqualTo("default-tiger.svg");
        assertThat(user.getProfileColor()).isNull();
        assertThat(userService.getMyInfo(USER_ID).profileImageUrl()).isEqualTo("/api/profile-images/a.jpg");

        userService.changeDefaultProfileImage(USER_ID, DefaultProfileImage.TIGER, DefaultProfileColor.SKY);
        assertThat(userService.removeProfileImage(USER_ID)).isEqualTo("default-tiger.svg");
        assertThat(user.getProfileColor()).isNull();
        assertThat(userService.getMyInfo(USER_ID).profileImageUrl()).isNull();
    }
}
