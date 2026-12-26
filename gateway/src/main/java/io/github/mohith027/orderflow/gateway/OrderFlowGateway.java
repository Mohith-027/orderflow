package io.github.mohith027.orderflow.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@SpringBootApplication
@RestController
public class OrderFlowGateway {
    public static void main(String[] args) {
        SpringApplication.run(OrderFlowGateway.class, args);
    }

    @Bean
    SecurityWebFilterChain gatewaySecurity(ServerHttpSecurity http) {
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .requestCache(ServerHttpSecurity.RequestCacheSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(auth -> auth
                        .pathMatchers(HttpMethod.GET, "/actuator/health", "/api/v1/categories",
                                "/api/v1/products", "/api/v1/products/*").permitAll()
                        .pathMatchers(HttpMethod.POST, "/api/v1/quotes", "/api/v1/accounts",
                                "/api/v1/auth/login").permitAll()
                        .pathMatchers("/api/v1/me", "/api/v1/me/**", "/api/v1/admin/**").authenticated()
                        .anyExchange().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .build();
    }

    @Bean
    KeyResolver authenticationBudget() {
        // One shared budget for public authentication writes in this synthetic demo.
        return exchange -> Mono.just("public-authentication");
    }

    @RequestMapping("/gateway-unavailable")
    ProblemDetail apiUnavailable() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The OrderFlow API is unavailable. For an uncertain checkout, keep the original idempotency key.");
    }
}
