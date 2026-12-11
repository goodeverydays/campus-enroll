package com.campusenroll.authservice.api;

import com.campusenroll.authservice.service.TeacherAccounts;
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
@RequestMapping("/api/v1/auth/teacher")
public class TeacherLoginController {

    private final TeacherAccounts accounts;

    public TeacherLoginController(TeacherAccounts accounts) {
        this.accounts = accounts;
    }

    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody AdminController.LoginRequest credentials,
                                            HttpServletRequest request) {
        return ApiResponse.success(accounts.login(credentials.username(), credentials.password()),
                RequestIds.from(request));
    }

}
