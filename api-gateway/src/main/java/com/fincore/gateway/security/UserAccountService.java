package com.fincore.gateway.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Credential store using BCrypt password hashing for demo/sandbox users and newly registered customers.
 */
@Service
public class UserAccountService {

    public record UserAccount(String userId, String fullName, String email, String passwordHash, String role) {}

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final ConcurrentHashMap<String, UserAccount> usersByEmail = new ConcurrentHashMap<>();
    private final RestClient coreLedgerClient;

    public UserAccountService(RestClient.Builder builder,
                              @Value("${fincore.routes.core-ledger-url:http://localhost:8080}") String coreLedgerUrl) {
        this.coreLedgerClient = builder.baseUrl(coreLedgerUrl).build();

        // Seed standard platform roles with BCrypt hashes
        seed("admin-1", "System Administrator", "admin@fincore.bank", "Admin@123", "ADMIN");
        seed("officer-1", "Compliance Officer", "officer@fincore.bank", "Officer@123", "COMPLIANCE_OFFICER");
        seed("cust-alice", "Alice Sharma", "alice@fincore.bank", "Demo@123", "CUSTOMER");
        seed("cust-bob", "Bob Verma", "bob@fincore.bank", "Demo@123", "CUSTOMER");
    }

    private void seed(String userId, String fullName, String email, String rawPassword, String role) {
        usersByEmail.put(email.toLowerCase(), new UserAccount(
                userId, fullName, email.toLowerCase(), passwordEncoder.encode(rawPassword), role));
    }

    public UserAccount authenticate(String email, String rawPassword) {
        if (email == null || rawPassword == null) {
            return null;
        }
        UserAccount user = usersByEmail.get(email.trim().toLowerCase());
        if (user == null || !passwordEncoder.matches(rawPassword, user.passwordHash())) {
            return null;
        }
        // Ensure seeded demo customers exist in Core Ledger on login
        if ("CUSTOMER".equals(user.role()) && ("alice@fincore.bank".equals(user.email()) || "bob@fincore.bank".equals(user.email()))) {
            ensureDemoCustomerSeeded();
        }
        return user;
    }

    public UserAccount registerCustomer(String fullName, String email, String rawPassword, String panNumber, String currency) {
        String normalizedEmail = email.trim().toLowerCase();
        if (usersByEmail.containsKey(normalizedEmail)) {
            throw new IllegalStateException("Email is already registered");
        }

        // Create Customer & Wallet in Core Ledger Service
        Map<?, ?> customerRes = coreLedgerClient.post()
                .uri("/api/v1/customers")
                .header("X-Actor-Id", "self-registration")
                .header("X-Actor-Role", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("fullName", fullName.trim(), "email", normalizedEmail, "panNumber", panNumber))
                .retrieve()
                .body(Map.class);

        coreLedgerClient.post()
                .uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("ownerName", fullName.trim(), "currency", currency != null ? currency : "INR"))
                .retrieve()
                .body(Map.class);

        String userId = customerRes != null && customerRes.get("id") != null
                ? customerRes.get("id").toString()
                : "cust-" + UUID.randomUUID();
        UserAccount created = new UserAccount(
                userId, fullName.trim(), normalizedEmail, passwordEncoder.encode(rawPassword), "CUSTOMER");
        usersByEmail.put(normalizedEmail, created);
        return created;
    }

    public void ensureDemoCustomerSeeded() {
        try {
            List<Map<String, Object>> existing = coreLedgerClient.get()
                    .uri("/api/v1/customers")
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            boolean hasAlice = existing != null && existing.stream()
                    .anyMatch(c -> "alice@fincore.bank".equalsIgnoreCase(String.valueOf(c.get("email"))));
            if (hasAlice) {
                return;
            }

            Map<?, ?> alice = coreLedgerClient.post().uri("/api/v1/customers")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("fullName", "Alice Sharma", "email", "alice@fincore.bank", "panNumber", "ABCDE1234F"))
                    .retrieve().body(Map.class);
            Map<?, ?> bob = coreLedgerClient.post().uri("/api/v1/customers")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("fullName", "Bob Verma", "email", "bob@fincore.bank", "panNumber", "XYZPQ5678K"))
                    .retrieve().body(Map.class);

            if (alice != null && alice.get("id") != null) {
                coreLedgerClient.post().uri("/api/v1/customers/" + alice.get("id") + "/kyc/decision")
                        .header("X-Actor-Id", "officer-1").header("X-Actor-Role", "COMPLIANCE_OFFICER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("decision", "VERIFIED", "remarks", "Verified demo customer"))
                        .retrieve().toBodilessEntity();
            }
            if (bob != null && bob.get("id") != null) {
                coreLedgerClient.post().uri("/api/v1/customers/" + bob.get("id") + "/kyc/decision")
                        .header("X-Actor-Id", "officer-1").header("X-Actor-Role", "COMPLIANCE_OFFICER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("decision", "VERIFIED", "remarks", "Verified demo customer"))
                        .retrieve().toBodilessEntity();
            }

            Map<?, ?> aliceWallet = coreLedgerClient.post().uri("/api/v1/accounts")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("ownerName", "Alice Sharma", "currency", "INR"))
                    .retrieve().body(Map.class);
            Map<?, ?> bobWallet = coreLedgerClient.post().uri("/api/v1/accounts")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("ownerName", "Bob Verma", "currency", "INR"))
                    .retrieve().body(Map.class);

            if (aliceWallet != null && aliceWallet.get("id") != null) {
                coreLedgerClient.post().uri("/api/v1/transactions/deposit")
                        .header("Idempotency-Key", "seed-alice-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("accountId", aliceWallet.get("id"), "amount", 5000.00, "description", "Opening Salary Credit"))
                        .retrieve().toBodilessEntity();
            }
            if (bobWallet != null && bobWallet.get("id") != null) {
                coreLedgerClient.post().uri("/api/v1/transactions/deposit")
                        .header("Idempotency-Key", "seed-bob-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("accountId", bobWallet.get("id"), "amount", 1000.00, "description", "Opening Deposit"))
                        .retrieve().toBodilessEntity();
            }
        } catch (Exception ignored) {
            // Core Ledger may be mocked or offline during isolated gateway unit tests
        }
    }
}
