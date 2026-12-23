package com.ewallet.service.impl;

import org.springframework.data.domain.PageRequest;

import com.ewallet.dto.ErrorCode;
import com.ewallet.exception.ApiException;

final class Paging {

    static final int MAX_PAGE_SIZE = 50;

    private Paging() {
    }

    static PageRequest of(int page, int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "size must be between 1 and " + MAX_PAGE_SIZE);
        }
        // The upper bound keeps page * size within what a query offset can hold
        if (page < 0 || page > Integer.MAX_VALUE / MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "page is out of range");
        }
        return PageRequest.of(page, size);
    }
}
