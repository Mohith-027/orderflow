package io.github.mohith027.orderflow.assistant;

import java.util.List;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Profile("postgres & ai-rag")
class PolicyCorpus {
    private final DataSource dataSource;
    private final JdbcClient db;

    PolicyCorpus(DataSource dataSource, JdbcClient db) {
        this.dataSource = dataSource;
        this.db = db;
    }

    record Passage(String id, String title, String passage) {}

    void migrate() {
        Flyway.configure().dataSource(dataSource).schemas("orderflow_policy")
                .locations("classpath:db/policy").cleanDisabled(true).load().migrate();
    }

    List<Passage> passages() {
        return db.sql("select id, title, passage from orderflow_policy.passages order by id")
                .query(Passage.class).list();
    }

    @Transactional
    public void save(String model, List<Passage> passages, List<String> vectors) {
        for (int i = 0; i < passages.size(); i++) {
            db.sql("""
                    update orderflow_policy.passages set embedding_model=?, embedding=cast(? as public.vector)
                    where id=?
                    """).params(model, vectors.get(i), passages.get(i).id()).update();
        }
    }

    List<Passage> find(String model, String vector) {
        return db.sql("""
                SELECT id, title, passage FROM (
                    SELECT id, title, passage, embedding OPERATOR(public.<=>) cast(? as public.vector) AS distance
                    FROM orderflow_policy.passages WHERE embedding_model=? AND embedding IS NOT NULL
                ) matches
                WHERE distance <= 0.45 ORDER BY distance, id LIMIT 3
                """).params(vector, model).query(Passage.class).list();
    }

    boolean indexed(String model) {
        return db.sql("""
                select exists(select 1 from orderflow_policy.passages where embedding_model=? and embedding is not null)
                """).param(model).query(Boolean.class).single();
    }
}
