package com.example.mockbit.user;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.AdminProperties;
import com.example.mockbit.user.application.AdminAccountInitializer;
import com.example.mockbit.user.application.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class AdminAccountInitializerTest {

    private final UserService userService = mock(UserService.class);

    private void runWith(AdminProperties properties) {
        new AdminAccountInitializer(properties, userService).run(new DefaultApplicationArguments());
    }

    @Test
    void 설정에_관리자_아이디와_비밀번호가_있으면_서버가_뜰_때_그_계정을_준비한다() {
        runWith(new AdminProperties(" admin0001 ", "Admin123!", "운영자"));

        verify(userService).ensureAdmin("admin0001", "Admin123!", "운영자");
    }

    @Test
    void 닉네임을_적지_않아도_계정을_준비한다() {
        runWith(new AdminProperties("admin0001", "Admin123!", null));

        verify(userService).ensureAdmin("admin0001", "Admin123!", null);
    }

    @Test
    void 아이디나_비밀번호가_비어_있으면_아무_계정도_만들지_않는다() {
        for (AdminProperties properties : new AdminProperties[]{
                new AdminProperties(null, null, null),
                new AdminProperties("admin0001", null, "운영자"),
                new AdminProperties("admin0001", "  ", "운영자"),
                new AdminProperties(null, "Admin123!", "운영자"),
                new AdminProperties(" ", "Admin123!", "운영자")}) {
            assertThat(properties.isConfigured()).isFalse();
            runWith(properties);
        }

        verifyNoInteractions(userService);
    }

    @Test
    void 설정이_잘못돼_계정을_만들지_못해도_서버는_그대로_뜬다() {
        doThrow(new MockBitException(MockbitErrorCode.USER_PASSWORD_FORMAT_INVALID))
                .when(userService).ensureAdmin("admin0001", "weak", null);

        assertThatCode(() -> runWith(new AdminProperties("admin0001", "weak", null))).doesNotThrowAnyException();

        verify(userService).ensureAdmin("admin0001", "weak", null);
    }
}
