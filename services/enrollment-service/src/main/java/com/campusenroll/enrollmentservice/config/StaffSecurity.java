package com.campusenroll.enrollmentservice.config;

import java.util.Base64;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class StaffSecurity {
    @Bean
    SecurityFilterChain staffRoutes(HttpSecurity http,
            @Value("${JWT_SECRET_BASE64}") String secret,
            @Value("${JWT_ISSUER:https://campus-enroll.local}") String issuer,
            @Value("${JWT_AUDIENCE:campus-enroll-api}") String audience) throws Exception {
        var key = new SecretKeySpec(Base64.getDecoder().decode(secret), "HmacSHA256");
        var decoder = NimbusJwtDecoder.withSecretKey(key).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<List<String>>("aud", values -> values != null && values.contains(audience))));
        return http.securityMatcher("/api/v1/staff/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/staff/teacher/**").hasAuthority("SCOPE_teacher")
                        .requestMatchers("/api/v1/staff/admin/**").hasAuthority("SCOPE_admin")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(server -> server.jwt(jwt -> jwt.decoder(decoder))).build();
    }
}
