package com.campusenroll.authservice.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.campusenroll.authservice.api.TokenResponse;
import com.campusenroll.authservice.config.SecurityProperties;
import com.campusenroll.authservice.domain.TicketPrincipal;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {

    private final JwtEncoder jwtEncoder;
    private final SecurityProperties properties;

    public JwtTokenService(JwtEncoder jwtEncoder, SecurityProperties properties) {
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
    }

    public TokenResponse issue(TicketPrincipal principal) {
        return encode(claims(Long.toString(principal.studentId()), "student")
                .claim("student_id", principal.studentId())
                .claim("legacy_system", principal.legacySystem())
                .build());
    }

    public TokenResponse issueStudent(long studentId) {
        return encode(claims(Long.toString(studentId), "student").claim("student_id", studentId).build());
    }

    public TokenResponse issueTeacher(long teacherId) {
        return encode(claims(Long.toString(teacherId), "teacher").build());
    }

    public TokenResponse issueAdmin(String username) {
        return encode(claims(username, "admin").build());
    }

    private JwtClaimsSet.Builder claims(String subject, String scope) {
        Instant issuedAt = Instant.now();
        long ttlSeconds = properties.jwt().ttlSeconds();
        return JwtClaimsSet.builder()
                .issuer(properties.jwt().issuer())
                .subject(subject)
                .audience(List.of(properties.jwt().audience()))
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plusSeconds(ttlSeconds))
                .id(UUID.randomUUID().toString())
                .claim("scope", scope);
    }

    private TokenResponse encode(JwtClaimsSet claims) {
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new TokenResponse("Bearer", token, properties.jwt().ttlSeconds());
    }
}
