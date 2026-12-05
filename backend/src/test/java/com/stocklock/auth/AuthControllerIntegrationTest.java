package com.stocklock.auth;

import com.stocklock.config.JwtProperties;
import com.stocklock.security.JwtTokenProvider;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private JwtProperties jwtProperties;

    @BeforeEach
    void setUp() {
        userAccountRepository.deleteAll();
    }

    // =========================================================================
    // REGISTRATION TESTS
    // =========================================================================

    @Test
    @DisplayName("1. Customer registration returns 201 Created and valid response")
    void customerRegistrationReturns201() throws Exception {
        String json = """
                {
                    "fullName": "Alice Customer",
                    "email": "alice@stocklock.io",
                    "password": "Password123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.tokenType", is("Bearer")))
                .andExpect(jsonPath("$.expiresInSeconds", is(1800)))
                .andExpect(jsonPath("$.user.email", is("alice@stocklock.io")))
                .andExpect(jsonPath("$.user.fullName", is("Alice Customer")))
                .andExpect(jsonPath("$.user.role", is("CUSTOMER")));
    }

    @Test
    @DisplayName("2. Seller registration returns 201 Created and SELLER role")
    void sellerRegistrationReturns201() throws Exception {
        String json = """
                {
                    "fullName": "Bob Seller",
                    "email": "bob@stocklock.io",
                    "password": "Password123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register/seller")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.user.role", is("SELLER")));
    }

    @Test
    @DisplayName("3. Password is stored as a BCrypt hash in database")
    void passwordIsStoredAsBCryptHash() throws Exception {
        String rawPassword = "StrongPassword123!";
        String json = String.format("""
                {
                    "fullName": "Charlie Dev",
                    "email": "charlie@stocklock.io",
                    "password": "%s"
                }
                """, rawPassword);

        mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated());

        UserAccount user = userAccountRepository.findByEmailIgnoreCase("charlie@stocklock.io")
                .orElseThrow();

        assertThat(user.getPasswordHash()).startsWith("$2a$");
        assertThat(passwordEncoder.matches(rawPassword, user.getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("4. Password and password hash are never returned in response")
    void passwordIsNeverReturnedInResponse() throws Exception {
        String json = """
                {
                    "fullName": "Dana Test",
                    "email": "dana@stocklock.io",
                    "password": "Password123!"
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("password");
        assertThat(body).doesNotContain("passwordHash");
        assertThat(body).doesNotContain("$2a$");
    }

    @Test
    @DisplayName("5. Admin role cannot be assigned through customer registration")
    void adminRoleCannotBeAssignedViaCustomerRegistration() throws Exception {
        String maliciousJson = """
                {
                    "fullName": "Hacker Customer",
                    "email": "hacker1@stocklock.io",
                    "password": "Password123!",
                    "role": "ADMIN"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(maliciousJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role", is("CUSTOMER")));

        UserAccount user = userAccountRepository.findByEmailIgnoreCase("hacker1@stocklock.io").orElseThrow();
        assertThat(user.getRole()).isEqualTo(UserRole.CUSTOMER);
    }

    @Test
    @DisplayName("6. Admin role cannot be assigned through seller registration")
    void adminRoleCannotBeAssignedViaSellerRegistration() throws Exception {
        String maliciousJson = """
                {
                    "fullName": "Hacker Seller",
                    "email": "hacker2@stocklock.io",
                    "password": "Password123!",
                    "role": "ADMIN"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register/seller")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(maliciousJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role", is("SELLER")));

        UserAccount user = userAccountRepository.findByEmailIgnoreCase("hacker2@stocklock.io").orElseThrow();
        assertThat(user.getRole()).isEqualTo(UserRole.SELLER);
    }

    @Test
    @DisplayName("7. Duplicate email returns 409 Conflict")
    void duplicateEmailReturns409() throws Exception {
        String json = """
                {
                    "fullName": "User One",
                    "email": "duplicate@stocklock.io",
                    "password": "Password123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error", is("Conflict")));
    }

    @Test
    @DisplayName("8. Case-insensitive duplicate email is rejected with 409")
    void caseInsensitiveDuplicateEmailRejected() throws Exception {
        String json1 = """
                {
                    "fullName": "User One",
                    "email": "case.test@stocklock.io",
                    "password": "Password123!"
                }
                """;
        String json2 = """
                {
                    "fullName": "User Two",
                    "email": "CASE.TEST@STOCKLOCK.IO",
                    "password": "Password123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json1))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json2))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("9. Invalid email returns 400 Bad Request")
    void invalidEmailReturns400() throws Exception {
        String invalidJson = """
                {
                    "fullName": "Invalid Email",
                    "email": "not-an-email",
                    "password": "Password123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Bad Request")));
    }

    @Test
    @DisplayName("10. Weak password (< 8 chars) returns 400 Bad Request")
    void weakPasswordReturns400() throws Exception {
        String weakPasswordJson = """
                {
                    "fullName": "Short Pass",
                    "email": "short@stocklock.io",
                    "password": "short"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weakPasswordJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Bad Request")));
    }

    // =========================================================================
    // LOGIN TESTS
    // =========================================================================

    @Test
    @DisplayName("11. Correct credentials return 200 OK and valid JWT")
    void correctCredentialsReturn200AndJwt() throws Exception {
        UserAccount user = new UserAccount(
                "login.test@stocklock.io",
                passwordEncoder.encode("SecurePassword123!"),
                "Login User",
                UserRole.CUSTOMER
        );
        userAccountRepository.save(user);

        String loginJson = """
                {
                    "email": "login.test@stocklock.io",
                    "password": "SecurePassword123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.user.email", is("login.test@stocklock.io")));
    }

    @Test
    @DisplayName("12. Email lookup on login is case-insensitive")
    void emailLookupOnLoginIsCaseInsensitive() throws Exception {
        UserAccount user = new UserAccount(
                "case.user@stocklock.io",
                passwordEncoder.encode("SecurePassword123!"),
                "Case User",
                UserRole.CUSTOMER
        );
        userAccountRepository.save(user);

        String loginJson = """
                {
                    "email": "CASE.USER@STOCKLOCK.IO",
                    "password": "SecurePassword123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", notNullValue()));
    }

    @Test
    @DisplayName("13. Incorrect password returns generic 401 Unauthorized")
    void incorrectPasswordReturnsGeneric401() throws Exception {
        UserAccount user = new UserAccount(
                "wrong.pass@stocklock.io",
                passwordEncoder.encode("CorrectPassword123!"),
                "Wrong Pass User",
                UserRole.CUSTOMER
        );
        userAccountRepository.save(user);

        String loginJson = """
                {
                    "email": "wrong.pass@stocklock.io",
                    "password": "IncorrectPassword!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", is("Invalid email or password")));
    }

    @Test
    @DisplayName("14. Unknown email returns same generic 401 Unauthorized")
    void unknownEmailReturnsGeneric401() throws Exception {
        String loginJson = """
                {
                    "email": "nonexistent@stocklock.io",
                    "password": "AnyPassword123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", is("Invalid email or password")));
    }

    @Test
    @DisplayName("15. Disabled user cannot log in (returns 401)")
    void disabledUserCannotLogin() throws Exception {
        UserAccount disabledUser = new UserAccount(
                "disabled@stocklock.io",
                passwordEncoder.encode("Password123!"),
                "Disabled User",
                UserRole.CUSTOMER,
                false
        );
        userAccountRepository.save(disabledUser);

        String loginJson = """
                {
                    "email": "disabled@stocklock.io",
                    "password": "Password123!"
                }
                """;

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", containsString("Invalid email or password")));
    }

    // =========================================================================
    // JWT PROTECTED ENDPOINT & TOKEN VALIDATION TESTS
    // =========================================================================

    @Test
    @DisplayName("16. Valid token can access /api/v1/auth/me")
    void validTokenCanAccessAuthMe() throws Exception {
        UserAccount user = new UserAccount(
                "me@stocklock.io",
                passwordEncoder.encode("Password123!"),
                "Me User",
                UserRole.CUSTOMER
        );
        UserAccount saved = userAccountRepository.save(user);

        String token = jwtTokenProvider.generateToken(saved.getId(), saved.getEmail(), saved.getRole());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(saved.getId().toString())))
                .andExpect(jsonPath("$.email", is("me@stocklock.io")))
                .andExpect(jsonPath("$.fullName", is("Me User")))
                .andExpect(jsonPath("$.role", is("CUSTOMER")));
    }

    @Test
    @DisplayName("17. Missing token returns 401 Unauthorized")
    void missingTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Unauthorized")));
    }

    @Test
    @DisplayName("18. Malformed token returns 401 Unauthorized")
    void malformedTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token-string"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Unauthorized")));
    }

    @Test
    @DisplayName("19. Tampered token returns 401 Unauthorized")
    void tamperedTokenReturns401() throws Exception {
        UserAccount user = new UserAccount(
                "tamper@stocklock.io",
                passwordEncoder.encode("Password123!"),
                "Tamper User",
                UserRole.CUSTOMER
        );
        UserAccount saved = userAccountRepository.save(user);

        String token = jwtTokenProvider.generateToken(saved.getId(), saved.getEmail(), saved.getRole());
        String tampered = token.substring(0, token.length() - 6) + "xxxxxx";

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Unauthorized")));
    }

    @Test
    @DisplayName("20. Expired token returns 401 Unauthorized")
    void expiredTokenReturns401() throws Exception {
        byte[] keyBytes = Decoders.BASE64.decode(jwtProperties.getSecret());
        SecretKey key = Keys.hmacShaKeyFor(keyBytes);

        String expiredToken = Jwts.builder()
                .issuer(jwtProperties.getIssuer())
                .subject("expired@stocklock.io")
                .claim("userId", UUID.randomUUID().toString())
                .claim("role", "CUSTOMER")
                .issuedAt(new Date(System.currentTimeMillis() - 100000))
                .expiration(new Date(System.currentTimeMillis() - 1000))
                .signWith(key)
                .compact();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Unauthorized")));
    }

    @Test
    @DisplayName("21. Disabled user cannot use an old token (returns 401)")
    void disabledUserCannotUseOldToken() throws Exception {
        UserAccount user = new UserAccount(
                "tobidisabled@stocklock.io",
                passwordEncoder.encode("Password123!"),
                "To Be Disabled",
                UserRole.CUSTOMER,
                true
        );
        UserAccount saved = userAccountRepository.save(user);
        String token = jwtTokenProvider.generateToken(saved.getId(), saved.getEmail(), saved.getRole());

        // Now disable user in database
        saved.setEnabled(false);
        userAccountRepository.save(saved);

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Unauthorized")));
    }
}
