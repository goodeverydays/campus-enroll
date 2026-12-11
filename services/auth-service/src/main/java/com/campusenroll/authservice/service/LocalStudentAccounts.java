package com.campusenroll.authservice.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

import com.campusenroll.authservice.api.TokenResponse;
import com.campusenroll.authservice.support.AuthConflictException;
import com.campusenroll.authservice.support.AuthUnauthorizedException;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@Profile("local-student-registration & !prod & !production")
public class LocalStudentAccounts {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;
    private final JwtTokenService tokens;
    private final String dummyHash;

    public LocalStudentAccounts(JdbcTemplate jdbc, PasswordEncoder passwords, JwtTokenService tokens) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.tokens = tokens;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    public void register(String studentNo, String code, String username, String password) {
        if (!supportedPassword(password)) {
            throw new IllegalArgumentException("密码至少 12 个字符，最多 72 个 UTF-8 字节，且不能包含空字符");
        }
        int created;
        try {
            // Claim and create in one statement. The unique student ID is the invitation's redemption record.
            created = jdbc.update("""
                    INSERT INTO local_student_account (student_id, username, password_hash)
                    SELECT student_id, ?, ? FROM local_student_invitation
                    WHERE student_no = ? AND code_hash = ? AND expires_at > UTC_TIMESTAMP(3)
                    """, normalize(username), passwords.encode(password), studentNo, codeHash(code));
        } catch (DuplicateKeyException exception) {
            throw registrationRejected();
        }
        if (created != 1) {
            throw registrationRejected();
        }
    }

    public TokenResponse login(String username, String password) {
        if (!supportedPassword(password)) {
            throw loginRejected();
        }
        Account account = jdbc.query("""
                SELECT student_id, password_hash FROM local_student_account WHERE username = ?
                """, rows -> rows.next() ? new Account(rows.getLong(1), rows.getString(2)) : null,
                normalize(username));
        if (!passwords.matches(password, account == null ? dummyHash : account.passwordHash()) || account == null) {
            throw loginRejected();
        }
        return tokens.issueStudent(account.studentId());
    }

    private static String normalize(String username) {
        return username.toLowerCase(Locale.ROOT);
    }

    private static boolean supportedPassword(String password) {
        return !password.isBlank() && password.length() >= 12
                && password.getBytes(StandardCharsets.UTF_8).length <= 72 && password.indexOf(0) < 0;
    }

    private static String codeHash(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static AuthConflictException registrationRejected() {
        return new AuthConflictException("无法注册。请核对学号、邀请码或更换用户名");
    }

    private static AuthUnauthorizedException loginRejected() {
        return new AuthUnauthorizedException(40106, "学生用户名或密码错误");
    }

    private record Account(long studentId, String passwordHash) {}
}
