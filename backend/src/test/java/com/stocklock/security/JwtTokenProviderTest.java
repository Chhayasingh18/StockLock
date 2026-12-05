package com.stocklock.security;

import com.stocklock.config.JwtProperties;
import com.stocklock.user.entity.UserRole;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JwtTokenProviderTest {

    private static final String TEST_SECRET = "U3RvY2tMb2NrVGVzdFNlY3JldEtleUZvckp3dEF1dGhlbnRpY2F0aW9uT25seTI1Ng==";
    private JwtProperties jwtProperties;
    private JwtTokenProvider jwtTokenProvider;

    @BeforeEach
    void setUp() {
        jwtProperties = new JwtProperties();
        jwtProperties.setSecret(TEST_SECRET);
        jwtProperties.setExpirationMinutes(30);
        jwtProperties.setIssuer("stocklock-api");
        jwtProperties.validate();

        jwtTokenProvider = new JwtTokenProvider(jwtProperties);
    }

    @Test
    @DisplayName("Generate token should create a valid JWT with expected claims")
    void shouldGenerateAndValidateToken() {
        UUID userId = UUID.randomUUID();
        String email = "Customer@StockLock.io";
        UserRole role = UserRole.CUSTOMER;

        String token = jwtTokenProvider.generateToken(userId, email, role);

        assertThat(token).isNotBlank();
        assertThat(jwtTokenProvider.validateToken(token)).isTrue();
        assertThat(jwtTokenProvider.extractSubject(token)).isEqualTo("customer@stocklock.io");
        assertThat(jwtTokenProvider.extractUserId(token)).isEqualTo(userId);
        assertThat(jwtTokenProvider.extractRole(token)).isEqualTo(UserRole.CUSTOMER);
    }

    @Test
    @DisplayName("Validate token should reject tampered token")
    void shouldRejectTamperedToken() {
        UUID userId = UUID.randomUUID();
        String token = jwtTokenProvider.generateToken(userId, "seller@stocklock.io", UserRole.SELLER);

        String tamperedToken = token.substring(0, token.length() - 5) + "abcde";

        assertThat(jwtTokenProvider.validateToken(tamperedToken)).isFalse();
    }

    @Test
    @DisplayName("Validate token should reject malformed token")
    void shouldRejectMalformedToken() {
        assertThat(jwtTokenProvider.validateToken("not-a-valid-jwt-token")).isFalse();
        assertThat(jwtTokenProvider.validateToken("")).isFalse();
        assertThat(jwtTokenProvider.validateToken(null)).isFalse();
    }

    @Test
    @DisplayName("Validate token should reject expired token")
    void shouldRejectExpiredToken() {
        byte[] keyBytes = Decoders.BASE64.decode(TEST_SECRET);
        SecretKey key = Keys.hmacShaKeyFor(keyBytes);

        Date pastDate = new Date(System.currentTimeMillis() - 60000);
        Date issuedAt = new Date(System.currentTimeMillis() - 120000);

        String expiredToken = Jwts.builder()
                .issuer("stocklock-api")
                .subject("expired@stocklock.io")
                .claim("userId", UUID.randomUUID().toString())
                .claim("role", "CUSTOMER")
                .issuedAt(issuedAt)
                .expiration(pastDate)
                .signWith(key)
                .compact();

        assertThat(jwtTokenProvider.validateToken(expiredToken)).isFalse();
    }
}
