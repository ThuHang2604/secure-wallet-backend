package com.ewallet.dto.transaction;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(requiredProperties = { "items", "page", "size", "totalItems", "totalPages" })
public record TransactionPage(
        @Schema(description = "Newest first") List<TransactionItem> items,
        @Schema(description = "Starts at 0") int page,
        int size,
        long totalItems,
        int totalPages) {
}
