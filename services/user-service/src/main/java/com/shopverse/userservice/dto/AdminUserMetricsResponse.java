package com.shopverse.userservice.dto;

public record AdminUserMetricsResponse(
        long totalUsers,
        long activeUsers,
        long inactiveUsers,
        long suspendedUsers,
        long deactivatedUsers,
        long deletedUsers,
        long adminUsers,
        long customerUsers
) {
}
