package com.stocklock.auth;

import com.stocklock.auth.dto.AuthResponse;
import com.stocklock.auth.dto.LoginRequest;
import com.stocklock.auth.dto.RegisterCustomerRequest;
import com.stocklock.auth.dto.RegisterSellerRequest;
import com.stocklock.auth.dto.UserSummaryResponse;
import com.stocklock.auth.exception.EmailAlreadyExistsException;
import com.stocklock.auth.exception.InvalidCredentialsException;
import com.stocklock.config.JwtProperties;
import com.stocklock.security.JwtTokenProvider;
import com.stocklock.security.UserPrincipal;
import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import com.stocklock.user.repository.UserAccountRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtProperties jwtProperties;
    private final AuthenticationManager authenticationManager;

    public AuthService(UserAccountRepository userAccountRepository,
                       PasswordEncoder passwordEncoder,
                       JwtTokenProvider jwtTokenProvider,
                       JwtProperties jwtProperties,
                       AuthenticationManager authenticationManager) {
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.jwtProperties = jwtProperties;
        this.authenticationManager = authenticationManager;
    }

    @Transactional
    public AuthResponse registerCustomer(RegisterCustomerRequest request) {
        return registerUser(request.email(), request.password(), request.fullName(), UserRole.CUSTOMER);
    }

    @Transactional
    public AuthResponse registerSeller(RegisterSellerRequest request) {
        return registerUser(request.email(), request.password(), request.fullName(), UserRole.SELLER);
    }

    private AuthResponse registerUser(String email, String password, String fullName, UserRole role) {
        String normalizedEmail = normalizeEmail(email);

        if (userAccountRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new EmailAlreadyExistsException("Email is already registered: " + normalizedEmail);
        }

        String hashedPassword = passwordEncoder.encode(password);
        UserAccount user = new UserAccount(normalizedEmail, hashedPassword, fullName.trim(), role);

        try {
            user = userAccountRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyExistsException("Email is already registered: " + normalizedEmail);
        }

        String token = jwtTokenProvider.generateToken(user.getId(), user.getEmail(), user.getRole());
        long expiresInSeconds = jwtProperties.getExpirationMinutes() * 60;

        return AuthResponse.of(token, expiresInSeconds, UserSummaryResponse.from(user));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());

        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
            );

            UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();

            if (!principal.isEnabled()) {
                throw new InvalidCredentialsException("Invalid email or password");
            }

            String token = jwtTokenProvider.generateToken(principal.getId(), principal.getEmail(), principal.getRole());
            long expiresInSeconds = jwtProperties.getExpirationMinutes() * 60;
            UserSummaryResponse summary = new UserSummaryResponse(
                    principal.getId(),
                    principal.getEmail(),
                    principal.getFullName(),
                    principal.getRole()
            );

            return AuthResponse.of(token, expiresInSeconds, summary);
        } catch (BadCredentialsException | DisabledException e) {
            throw new InvalidCredentialsException("Invalid email or password");
        } catch (AuthenticationException e) {
            throw new InvalidCredentialsException("Invalid email or password");
        }
    }

    @Transactional(readOnly = true)
    public UserSummaryResponse getCurrentUser(UUID userId) {
        UserAccount user = userAccountRepository.findById(userId)
                .orElseThrow(() -> new InvalidCredentialsException("User not found"));

        return UserSummaryResponse.from(user);
    }

    private String normalizeEmail(String email) {
        if (email == null) {
            return "";
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
