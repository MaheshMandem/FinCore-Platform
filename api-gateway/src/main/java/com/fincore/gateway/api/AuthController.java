package com.fincore.gateway.api;

import com.fincore.gateway.security.JwtService;
import com.fincore.gateway.security.UserAccountService;
import com.fincore.gateway.security.UserAccountService.UserAccount;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpStatusCodeException;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Gateway Auth (Login, Register & JWT)", description = "BCrypt credential login, customer registration, and JWT session endpoints")
public class AuthController {

    private final JwtService jwtService;
    private final UserAccountService userAccountService;

    public AuthController(JwtService jwtService, UserAccountService userAccountService) {
        this.jwtService = jwtService;
        this.userAccountService = userAccountService;
    }

    public record TokenRequest(
            @NotBlank(message = "userId is required")
            String userId,
            @NotBlank(message = "role is required")
            @Pattern(regexp = "CUSTOMER|COMPLIANCE_OFFICER|ADMIN",
                    message = "Supported roles: CUSTOMER, COMPLIANCE_OFFICER, ADMIN")
            String role
    ) {}

    public record LoginRequest(
            @NotBlank(message = "email is required") @Email String email,
            @NotBlank(message = "password is required") String password
    ) {}

    public record RegisterRequest(
            @NotBlank(message = "fullName is required") String fullName,
            @NotBlank(message = "email is required") @Email String email,
            @NotBlank(message = "password is required") String password,
            @NotBlank(message = "panNumber is required") String panNumber,
            String currency
    ) {}

    public record TokenResponse(String accessToken, String tokenType, String userId, String role,
                                String fullName, String email) {}

    public record AuthError(String errorCode, String message) {}

    @PostMapping("/token")
    @Operation(summary = "Sandbox helper: generate signed JWT for a role")
    public TokenResponse issueToken(@Valid @RequestBody TokenRequest request) {
        String role = request.role().toUpperCase();
        String userId = request.userId().trim();
        String token = jwtService.issueToken(userId, role);
        return new TokenResponse(token, "Bearer", userId, role, userId, null);
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in with email & password (Customer, Compliance Officer, or Admin)")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        UserAccount user = userAccountService.authenticate(request.email(), request.password());
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new AuthError("INVALID_CREDENTIALS", "Invalid email or password"));
        }
        String token = jwtService.issueToken(user.userId(), user.role());
        return ResponseEntity.ok(new TokenResponse(token, "Bearer", user.userId(), user.role(), user.fullName(), user.email()));
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new Customer account (BCrypt password + KYC onboarding + Wallet)")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request) {
        try {
            UserAccount created = userAccountService.registerCustomer(
                    request.fullName(), request.email(), request.password(), request.panNumber(), request.currency());
            String token = jwtService.issueToken(created.userId(), created.role());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(new TokenResponse(token, "Bearer", created.userId(), created.role(), created.fullName(), created.email()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new AuthError("EMAIL_EXISTS", ex.getMessage()));
        } catch (HttpStatusCodeException ex) {
            return ResponseEntity.status(ex.getStatusCode()).body(ex.getResponseBodyAsString());
        }
    }

    @GetMapping("/me")
    @Operation(summary = "Get active authenticated user from JWT")
    public ResponseEntity<?> me(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new AuthError("UNAUTHORIZED", "Not authenticated"));
        }
        String role = authentication.getAuthorities().stream()
                .findFirst()
                .map(a -> a.getAuthority().replace("ROLE_", ""))
                .orElse("CUSTOMER");
        return ResponseEntity.ok(java.util.Map.of("userId", authentication.getName(), "role", role));
    }
}
