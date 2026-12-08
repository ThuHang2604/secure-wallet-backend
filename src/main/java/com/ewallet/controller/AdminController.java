package com.ewallet.controller;

import com.ewallet.config.ApiErrors;
import com.ewallet.dto.ErrorCode;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    @GetMapping("/dashboard")
    @Operation(summary = "Admin dashboard (ADMIN role only)")
    @ApiResponse(responseCode = "200", description = "Dashboard",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string")))
    @ApiErrors({ ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED })
    public String getAdminDashboard() {
        return "Admin Dashboard";
    }
}
