package com.ewallet.dto;

public record ApiErrorResponse (int status, String code, String message, String path) {
   
}
