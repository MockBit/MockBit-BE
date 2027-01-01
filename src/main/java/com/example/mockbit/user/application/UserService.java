package com.example.mockbit.user.application;

import com.example.mockbit.account.application.AccountClosingService;
import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.support.AfterCommit;
import com.example.mockbit.community.application.CommunityDataRemover;
import com.example.mockbit.suggestion.application.SuggestionService;
import com.example.mockbit.user.application.request.PasswordChangeAppRequest;
import com.example.mockbit.user.application.request.UserJoinAppRequest;
import com.example.mockbit.user.application.request.UserLoginAppRequest;
import com.example.mockbit.user.application.request.UserUpdateAppRequest;
import com.example.mockbit.user.application.request.UserWithdrawAppRequest;
import com.example.mockbit.user.application.response.MyInfoAppResponse;
import com.example.mockbit.user.application.response.UserAppResponse;
import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;
import com.example.mockbit.user.domain.Nickname;
import com.example.mockbit.user.domain.User;
import com.example.mockbit.user.domain.Userid;
import com.example.mockbit.user.domain.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    /** 자동 닉네임이 계속 겹칠 때 다시 만들어 보는 횟수. 몇 번 겹치면 숫자 자릿수를 늘린다. */
    private static final int NICKNAME_ATTEMPTS = 20;
    private static final int NICKNAME_ATTEMPTS_PER_DIGIT = 5;
    private static final String DEFAULT_ADMIN_NICKNAME = "관리자";

    private final UserRepository userRepository;
    private final AccountService accountService;
    private final AccountClosingService accountClosingService;
    private final CommunityDataRemover communityDataRemover;
    private final SuggestionService suggestionService;
    private final ProfileImageStorage profileImageStorage;
    private final RandomNicknameGenerator nicknameGenerator;
    private final DefaultProfileImagePicker defaultProfileImagePicker;
    private final AuthService authService;
    private final EntityManager entityManager;

    /**
     * 닉네임을 비워 보내면 자동으로 만든 닉네임으로 가입한다.
     * 프로필 사진은 기본 프로필(동물) 가운데 고른 것으로 하고, 고르지 않았으면 아무거나 하나를 준다.
     * 배경 색상은 골랐을 때만 입힌다.
     */
    @Transactional
    public Long join(UserJoinAppRequest request) {
        if (isUseridExists(request.userid())) {
            throw new MockBitException(MockbitErrorCode.USER_ID_ALREADY_EXIST);
        }
        String nickname = normalize(request.nickname());
        if (nickname.isEmpty()) {
            nickname = generateNickname();
        } else if (isNicknameExists(nickname)) {
            throw new MockBitException(MockbitErrorCode.USER_NICKNAME_ALREADY_EXIST);
        }

        DefaultProfileImage profileImage = defaultProfileImagePicker.pickOrRandom(request.profileImage());
        DefaultProfileColor profileColor = defaultProfileImagePicker.pickColor(request.profileColor());

        User user = User.createUser(request.userid(), request.password(), nickname);
        user.changeDefaultProfileImage(profileImage, profileColor);
        userRepository.saveAndFlush(user);
        accountService.createAccountForUser(user);
        return user.getId();
    }

    /**
     * 관리자 계정을 준비한다. 없는 아이디면 관리자로 새로 만들고, 이미 있으면 관리자 권한만 준다.
     *
     * @param nickname 새로 만들 때 쓸 닉네임. 비었거나 이미 쓰이고 있으면 자동으로 만든다.
     */
    @Transactional
    public void ensureAdmin(String userid, String rawPassword, String nickname) {
        User existing = userRepository.findByUserid(new Userid(userid)).orElse(null);
        if (existing != null) {
            if (!existing.isAdmin()) {
                existing.grantAdmin();
                log.info("기존 계정에 관리자 권한을 주었습니다. - User: {}", existing.getId());
            }
            return;
        }
        String wanted = normalize(nickname).isEmpty() ? DEFAULT_ADMIN_NICKNAME : normalize(nickname);
        User admin = User.createUser(userid, rawPassword, isNicknameExists(wanted) ? generateNickname() : wanted);
        admin.grantAdmin();
        admin.changeProfileImage(defaultProfileImagePicker.pickOrRandom(null).fileName());
        userRepository.saveAndFlush(admin);
        accountService.createAccountForUser(admin);
        log.info("관리자 계정을 만들었습니다. - User: {}", admin.getId());
    }

    @Transactional(readOnly = true)
    public void validateUser(Userid userid, String rawPassword) {
        User user = getUserByUserid(userid);
        if (user.isPasswordMismatch(rawPassword)) {
            throw new AuthenticationException(MockbitErrorCode.ID_PASSWORD_INVALID);
        }
    }

    /**
     * 비밀번호가 맞으면 새 로그인 세션을 만들고 그 토큰을 돌려준다. 다른 기기의 로그인은 그대로 둔다.
     * 사용자 행을 잠근 채 비밀번호를 확인하고 세션을 만든다. 비밀번호 변경도 같은 행을 잠그므로,
     * 변경과 동시에 들어온 예전 비밀번호 로그인이 살아남지 못한다.
     */
    @Transactional
    public String login(UserLoginAppRequest request) {
        Long userId = getUserByUserid(new Userid(request.userid())).getId();
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.ID_PASSWORD_INVALID));
        entityManager.refresh(user, LockModeType.PESSIMISTIC_WRITE);
        if (user.isPasswordMismatch(request.password())) {
            throw new MockBitException(MockbitErrorCode.ID_PASSWORD_INVALID);
        }
        user.upgradePasswordHashIfLegacy(request.password());
        return authService.createUserToken(user.getId());
    }

    @Transactional
    public void updateUser(Long id, UserUpdateAppRequest request) {
        User user = getUserById(id);
        if (request.isNicknameExists() && !user.getNickname().getValue().equals(request.nickname())) {
            if (isNicknameExists(request.nickname())) {
                throw new MockBitException(MockbitErrorCode.USER_NICKNAME_ALREADY_EXIST);
            }
            user.changeNickname(request.nickname());
        }
    }

    /**
     * '순조로운곰123' 같은 닉네임을 지금 쓰이지 않는 것으로 골라 준다.
     * 고른 뒤 가입하기 전에 다른 사람이 먼저 쓸 수 있으므로, 가입할 때 한 번 더 확인한다.
     */
    @Transactional(readOnly = true)
    public String generateNickname() {
        for (int attempt = 0; attempt < NICKNAME_ATTEMPTS; attempt++) {
            int digits = RandomNicknameGenerator.DEFAULT_DIGITS + attempt / NICKNAME_ATTEMPTS_PER_DIGIT;
            String candidate = nicknameGenerator.generate(digits);
            if (isNicknameAvailable(candidate)) {
                return candidate;
            }
        }
        throw new MockBitException(MockbitErrorCode.NICKNAME_GENERATION_FAILED);
    }

    @Transactional(readOnly = true)
    public MyInfoAppResponse getMyInfo(Long userId) {
        return MyInfoAppResponse.of(getLoginUser(userId));
    }

    /**
     * 닉네임을 바꾼다. 앞뒤 공백은 잘라 내고, 지금 닉네임과 같으면 그대로 둔다.
     */
    @Transactional
    public MyInfoAppResponse changeNickname(Long userId, String nickname) {
        User user = getLoginUser(userId);
        String newNickname = normalize(nickname);
        if (!user.getNickname().getValue().equals(newNickname)) {
            if (isNicknameExists(newNickname)) {
                throw new MockBitException(MockbitErrorCode.USER_NICKNAME_ALREADY_EXIST);
            }
            user.changeNickname(newNickname);
            try {
                userRepository.flush();
            } catch (DataIntegrityViolationException e) {
                // 확인한 직후에 다른 사람이 같은 닉네임을 먼저 가져간 경우
                throw new MockBitException(MockbitErrorCode.USER_NICKNAME_ALREADY_EXIST);
            }
        }
        return MyInfoAppResponse.of(user);
    }

    /**
     * 사용자 행을 잠그고 바꾼다. 같은 사용자가 사진을 동시에 두 번 올려도 앞선 사진 파일이 주인 없이 남지 않는다.
     *
     * @return 바꾸기 전의 사진 파일 이름. 없었으면 null
     */
    @Transactional
    public String changeProfileImage(Long userId, String fileName) {
        User user = getLoginUserForUpdate(userId);
        String previous = user.getProfileImage();
        user.changeProfileImage(fileName);
        return previous;
    }

    /**
     * 기본 프로필 그림과 배경 색상으로 바꾼다.
     *
     * @param color 배경 색상. null이면 그림마다 정해 둔 배경을 쓴다.
     * @return 바꾸기 전의 사진 파일 이름. 없었으면 null
     */
    @Transactional
    public String changeDefaultProfileImage(Long userId, DefaultProfileImage image, DefaultProfileColor color) {
        User user = getLoginUserForUpdate(userId);
        String previous = user.getProfileImage();
        user.changeDefaultProfileImage(image, color);
        return previous;
    }

    /**
     * @return 지우기 전의 사진 파일 이름. 없었으면 null
     */
    @Transactional
    public String removeProfileImage(Long userId) {
        User user = getLoginUserForUpdate(userId);
        String previous = user.getProfileImage();
        user.removeProfileImage();
        return previous;
    }

    /**
     * 현재 비밀번호가 맞을 때만 새 비밀번호로 바꾼다. 새 비밀번호는 가입할 때와 같은 규칙을 따른다.
     * 바꾸고 나면 지금 쓰는 로그인만 남기고 다른 기기의 로그인을 모두 끊는다.
     *
     * @param currentToken 지금 요청에 쓰인 로그인 토큰. 이 로그인은 끊지 않는다.
     */
    @Transactional
    public void changePassword(Long userId, PasswordChangeAppRequest request, String currentToken) {
        User user = getLoginUserForUpdate(userId);
        validateCurrentPassword(user, request.currentPassword());
        if (request.newPassword() == null) {
            throw new MockBitException(MockbitErrorCode.USER_PASSWORD_FORMAT_INVALID);
        }
        if (request.newPassword().equals(request.currentPassword())) {
            throw new MockBitException(MockbitErrorCode.SAME_AS_CURRENT_PASSWORD);
        }
        user.changePassword(request.newPassword());
        authService.expireOtherSessions(userId, currentToken);
    }

    /**
     * 회원 탈퇴. 비밀번호를 다시 확인한 뒤 커뮤니티 활동, 거래 데이터, 프로필 사진과 사용자를 모두 지운다. 되돌릴 수 없다.
     * 맨 먼저 사용자 행을 잠가, 이 사용자가 그 사이에 남기는 글·좋아요·팔로우와 겹치지 않게 한다.
     */
    @Transactional
    public void withdraw(Long userId, UserWithdrawAppRequest request) {
        User user = getLoginUserForUpdate(userId);
        validateCurrentPassword(user, request.password());
        communityDataRemover.removeAllOf(userId);
        suggestionService.removeAllOf(userId);
        accountClosingService.closeAccount(userId);
        String profileImage = user.getProfileImage();
        userRepository.delete(user);
        AfterCommit.run(() -> authService.expireAllSessions(userId));
        if (profileImage != null && !DefaultProfileImage.isDefault(profileImage)) {
            AfterCommit.run(() -> profileImageStorage.delete(profileImage));
        }
    }

    @Transactional(readOnly = true)
    public UserAppResponse findById(Long id) {
        User user = getUserById(id);
        return UserAppResponse.of(user);
    }

    public boolean isUseridExists(String userid) {
        return userRepository.findByUserid(new Userid(userid)).isPresent();
    }

    public boolean isNicknameExists(String nickname) {
        return userRepository.findByNickname(new Nickname(nickname)).isPresent();
    }

    public boolean isUseridAvailable(String userid) {
        return !isUseridExists(userid);
    }

    public boolean isNicknameAvailable(String nickname) {
        return !isNicknameExists(nickname);
    }

    /**
     * 토큰이 유효해도 탈퇴한 사용자면 로그인 상태가 아니다.
     */
    public boolean isLoggedIn(String token, Long userId) {
        return token != null && !token.isBlank() && userId != null && userRepository.existsById(userId);
    }

    private String normalize(String nickname) {
        return nickname == null ? "" : nickname.strip();
    }

    private void validateCurrentPassword(User user, String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank() || user.isPasswordMismatch(rawPassword)) {
            throw new MockBitException(MockbitErrorCode.PASSWORD_MISMATCH);
        }
    }

    /**
     * 토큰은 남아 있지만 이미 탈퇴한 사용자면 로그인이 필요하다고 답한다.
     */
    private User getLoginUser(Long userId) {
        if (userId == null) {
            throw new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER);
        }
        return userRepository.findById(userId)
                .orElseThrow(() -> new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));
    }

    /**
     * 사용자 행을 잠그고 최신 값을 돌려준다.
     * 같은 요청에서 잠그기 전에 읽어 둔 값이 남아 있을 수 있으므로 잠근 뒤 다시 읽는다.
     */
    private User getLoginUserForUpdate(Long userId) {
        if (userId == null) {
            throw new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER);
        }
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new AuthenticationException(MockbitErrorCode.ONLY_FOR_MEMBER));
        entityManager.refresh(user, LockModeType.PESSIMISTIC_WRITE);
        return user;
    }

    private User getUserByUserid(Userid userid) {
        return userRepository.findByUserid(userid)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.ID_PASSWORD_INVALID));
    }

    private User getUserById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.NO_RESOURCE_REQUEST));
    }
}

