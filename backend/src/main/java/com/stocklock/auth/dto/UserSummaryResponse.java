package com.stocklock.auth.dto;

import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;

import java.util.UUID;

public record UserSummaryResponse(
        UUID id,
        String email,
        String fullName,
        UserRole role
) {
    public static UserSummaryResponse from(UserAccount user) {
        return new UserSummaryResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole()
        );
    }
}
