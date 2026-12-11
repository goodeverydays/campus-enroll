package com.campusenroll.authservice.service;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;

import com.campusenroll.authservice.api.TokenResponse;
import com.campusenroll.authservice.support.AuthUnauthorizedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class TeacherAccounts {

    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_.-]{1,64}");

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final JwtTokenService tokens;
    private final String dummyHash;

    public TeacherAccounts(JdbcTemplate jdbc, PasswordEncoder encoder, JwtTokenService tokens) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.tokens = tokens;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    public void bootstrap(String username, String password, long teacherId) {
        if (teacherId <= 0 || username == null || !USERNAME.matcher(username).matches()
                || password == null || password.isBlank() || password.length() < 12
                || !isSupportedPassword(password)) {
            throw new IllegalStateException("Invalid local teacher bootstrap credentials");
        }
        jdbc.update("""
                INSERT INTO teacher_account (teacher_id, username, password_hash) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE teacher_id = teacher_id
                """, teacherId, username, encoder.encode(password));
        String storedUsername = jdbc.queryForObject(
                "SELECT username FROM teacher_account WHERE teacher_id = ?", String.class, teacherId);
        if (!username.equals(storedUsername)) {
            throw new IllegalStateException("A different local teacher account already exists");
        }
    }

    public TokenResponse login(String username, String password) {
        if (!USERNAME.matcher(username).matches() || !isSupportedPassword(password)) {
            throw invalidCredentials();
        }
        String hash = jdbc.query("SELECT password_hash FROM teacher_account WHERE username = ?",
                rows -> rows.next() ? rows.getString(1) : null, username);
        if (!encoder.matches(password, hash == null ? dummyHash : hash) || hash == null) {
            throw invalidCredentials();
        }
        return tokens.issueTeacher(jdbc.queryForObject("SELECT teacher_id FROM teacher_account WHERE username = ?", Long.class, username));
    }

    private static boolean isSupportedPassword(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72 && password.indexOf('\0') < 0;
    }

    private static AuthUnauthorizedException invalidCredentials() {
        return new AuthUnauthorizedException(40104, "Invalid teacher credentials");
    }
}
