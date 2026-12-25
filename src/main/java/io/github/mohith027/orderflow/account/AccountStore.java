package io.github.mohith027.orderflow.account;

import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@Profile("postgres")
class AccountStore {
    private final JdbcClient db;

    AccountStore(JdbcClient db) {
        this.db = db;
    }

    record Account(UUID id, String email, String role) {}

    Optional<Account> register(String email, String hash) {
        return db.sql("""
                INSERT INTO accounts (id, email, password_hash) VALUES (?, ?, ?)
                ON CONFLICT (email) DO NOTHING
                RETURNING id, email, role
                """).params(UUID.randomUUID(), email, hash).query(Account.class).optional();
    }

    Optional<Account> find(UUID id) {
        return db.sql("SELECT id, email, role FROM accounts WHERE id = ?")
                .param(id).query(Account.class).optional();
    }

    record Login(UUID id, String passwordHash) {
        @Override public String toString() {
            return "Login[redacted]";
        }
    }

    Optional<Login> credentials(String email) {
        return db.sql("SELECT id, password_hash FROM accounts WHERE email = ?")
                .param(email).query(Login.class).optional();
    }
}
