package io.github.mohith027.orderflow.account;

import java.util.Map;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("postgres")
class PublicSigningKeys {
    private final JWKSet publicKeys;

    PublicSigningKeys(RSAKey signingKey) {
        this.publicKeys = new JWKSet(signingKey.toPublicJWK());
    }

    @GetMapping("/internal/jwks")
    Map<String, Object> keys() {
        return publicKeys.toJSONObject();
    }
}
