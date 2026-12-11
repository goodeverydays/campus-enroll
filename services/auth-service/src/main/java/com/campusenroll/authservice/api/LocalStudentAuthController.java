package com.campusenroll.authservice.api;

import com.campusenroll.authservice.service.LocalStudentAccounts;
import com.campusenroll.authservice.support.RequestIds;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/v1/auth/student")
@Profile("local-student-registration & !prod & !production")
public class LocalStudentAuthController {

    private static final String USERNAME = "[A-Za-z0-9_.-]{3,64}";
    private final LocalStudentAccounts accounts;

    public LocalStudentAuthController(LocalStudentAccounts accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/options")
    public ApiResponse<Boolean> options(HttpServletRequest request) {
        return ApiResponse.success(true, RequestIds.from(request));
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<?>> register(@Valid @RequestBody Registration input, HttpServletRequest request) {
        try {
            accounts.register(input.studentNo(), input.invitationCode(), input.username(), input.password());
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(40000, exception.getMessage(), RequestIds.from(request)));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(true, RequestIds.from(request)));
    }

    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody Login input, HttpServletRequest request) {
        return ApiResponse.success(accounts.login(input.username(), input.password()), RequestIds.from(request));
    }

    public record Registration(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_.-]{1,32}") String studentNo,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String invitationCode,
            @NotBlank @Pattern(regexp = USERNAME) String username,
            @NotBlank @Size(min = 12, max = 72) String password) {}

    public record Login(@NotBlank @Pattern(regexp = USERNAME) String username,
                        @NotBlank @Size(min = 12, max = 72) String password) {}
}
