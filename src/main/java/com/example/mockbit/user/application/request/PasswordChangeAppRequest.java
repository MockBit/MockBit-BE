package com.example.mockbit.user.application.request;

public record PasswordChangeAppRequest(
        String currentPassword,
        String newPassword
) {
}
