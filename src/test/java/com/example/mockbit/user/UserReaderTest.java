package com.example.mockbit.user;

import com.example.mockbit.common.auth.application.AdminChecker;
import com.example.mockbit.common.exception.AuthenticationException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.user.application.UserReader;
import com.example.mockbit.user.domain.User;
import com.example.mockbit.user.domain.UserRole;
import com.example.mockbit.user.domain.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserReaderTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final UserReader userReader = new UserReader(userRepository);

    private User user() {
        return User.createUser("tester01", "Current1!", "테스터");
    }

    @Test
    void 새로_만든_사용자는_일반_사용자이고_권한을_주면_관리자가_된다() {
        User user = user();

        assertThat(user.getRole()).isEqualTo(UserRole.USER);
        assertThat(user.isAdmin()).isFalse();

        user.grantAdmin();

        assertThat(user.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(user.isAdmin()).isTrue();
    }

    @Test
    void 관리자_권한이_있는_사용자만_관리자라고_답한다() {
        User admin = user();
        admin.grantAdmin();
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.findById(2L)).thenReturn(Optional.of(user()));
        when(userRepository.findById(404L)).thenReturn(Optional.empty());
        AdminChecker adminChecker = userReader;

        assertThat(adminChecker.isAdmin(1L)).isTrue();
        assertThat(adminChecker.isAdmin(2L)).isFalse();
        assertThat(adminChecker.isAdmin(404L)).isFalse();
    }

    @Test
    void 로그인하지_않았으면_사용자를_찾아보지도_않고_관리자가_아니라고_답한다() {
        assertThat(userReader.isAdmin(null)).isFalse();

        verifyNoInteractions(userRepository);
    }

    @Test
    void 탈퇴한_사용자의_토큰으로_본인을_읽으면_로그인이_필요하다고_답한다() {
        when(userRepository.findById(404L)).thenReturn(Optional.empty());
        when(userRepository.findByIdForUpdate(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userReader.getMember(404L))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ONLY_FOR_MEMBER);
        assertThatThrownBy(() -> userReader.getMemberForUpdate(404L))
                .isInstanceOf(AuthenticationException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ONLY_FOR_MEMBER);
        assertThatThrownBy(() -> userReader.getMember(null)).isInstanceOf(AuthenticationException.class);
    }
}
