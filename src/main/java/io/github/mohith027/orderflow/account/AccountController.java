package io.github.mohith027.orderflow.account;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
@Profile("postgres")
class AccountController {
    private static final int TTL_SECONDS = 900;
    private final AccountStore accounts;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final String dummyHash;

    AccountController(AccountStore accounts, PasswordEncoder passwords, JwtEncoder tokens) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.tokens = tokens;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    record Credentials(
            @NotBlank @Email @Size(max = 254) @Pattern(regexp = "[!-~]+") String email,
            @NotBlank @Size(min = 12, max = 128) String password) {
        String canonicalEmail() {
            return email.toLowerCase(Locale.ROOT);
        }

        @Override public String toString() {
            return "Credentials[redacted]";
        }
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    AccountStore.Account register(@Valid @RequestBody Credentials input) {
        return accounts.register(input.canonicalEmail(), passwords.encode(input.password()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered."));
    }

    record Token(String accessToken, String tokenType, int expiresIn) {
        @Override public String toString() {
            return "Token[redacted]";
        }
    }

    @PostMapping("/auth/login")
    Token login(@Valid @RequestBody Credentials input) {
        var login = accounts.credentials(input.canonicalEmail());
        String hash = login.map(AccountStore.Login::passwordHash).orElse(dummyHash);
        if (!passwords.matches(input.password(), hash) || login.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials.");
        }
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(ApiSecurity.ISSUER)
                .subject(login.get().id().toString()).issuedAt(now).expiresAt(now.plusSeconds(TTL_SECONDS))
                .id(UUID.randomUUID().toString()).build();
        return new Token(tokens.encode(JwtEncoderParameters.from(claims)).getTokenValue(), "Bearer", TTL_SECONDS);
    }

    @GetMapping("/me")
    AccountStore.Account me(@AuthenticationPrincipal Jwt jwt) {
        return accounts.find(UUID.fromString(jwt.getSubject()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
