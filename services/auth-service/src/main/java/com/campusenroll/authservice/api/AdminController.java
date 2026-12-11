package com.campusenroll.authservice.api;

import com.campusenroll.authservice.service.AdminAccounts;
import com.campusenroll.authservice.support.RequestIds;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/admin")
public class AdminController {

    private final AdminAccounts accounts;

    public AdminController(AdminAccounts accounts) {
        this.accounts = accounts;
    }

    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody LoginRequest credentials,
                                            HttpServletRequest request) {
        return ApiResponse.success(accounts.login(credentials.username(), credentials.password()),
                RequestIds.from(request));
    }

    @GetMapping("/me")
    public ApiResponse<AdminIdentity> me(@AuthenticationPrincipal Jwt token, HttpServletRequest request) {
        return ApiResponse.success(new AdminIdentity(token.getSubject(), "ADMIN"),
                RequestIds.from(request));
    }

    public record LoginRequest(@NotBlank @Size(max = 64) String username,
                               @NotBlank @Size(max = 72) String password) {
        @Override
        public String toString() {
            return "LoginRequest[credentials redacted]";
        }
    }

    public record AdminIdentity(String username, String role) {
    }
}
