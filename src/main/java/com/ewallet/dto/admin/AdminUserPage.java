package com.ewallet.dto.admin;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(requiredProperties = { "items", "page", "size", "totalItems", "totalPages" })
public record AdminUserPage(
        @Schema(description = "Highest id first") List<AdminUserItem> items,
        @Schema(description = "Starts at 0") int page,
        int size,
        long totalItems,
        int totalPages) {
}
