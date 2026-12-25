package io.github.mohith027.orderflow.catalogue;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

import io.micrometer.observation.ObservationRegistry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.configuration.support.MapJobRegistry;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.support.TaskExecutorJobOperator;
import org.springframework.batch.core.repository.support.ResourcelessJobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.context.annotation.Profile;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Profile("postgres")
class ProductImportController {
    private final JdbcClient db;
    private final PlatformTransactionManager transactions;
    private final ObservationRegistry observations;

    ProductImportController(JdbcClient db, PlatformTransactionManager transactions, ObservationRegistry observations) {
        this.db = db;
        this.transactions = transactions;
        this.observations = observations;
    }

    record Row(@NotNull @Pattern(regexp = "[A-Z0-9][A-Z0-9-]{0,31}") String sku,
               @NotBlank @Size(max = 120) @Pattern(regexp = "[^\\p{Cc}]+") String name,
               @NotNull @Pattern(regexp = "[a-z][a-z0-9-]{0,39}") String category,
               @NotNull @Min(1) @Max(1_000_000_000_000L) Long unitPricePaise) {}

    record Upload(@NotEmpty @Size(max = 500) List<@NotNull @Valid Row> products) {}
    record Result(int imported) {}

    @PostMapping("/api/v1/admin/products/import")
    @ResponseStatus(HttpStatus.CREATED)
    Result upload(@RequestBody @Valid Upload upload) throws Exception {
        var seen = new HashSet<String>();
        for (Row row : upload.products()) {
            if (!seen.add(row.sku())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Repeated SKU in import.");
            }
        }

        // A bounded, synchronous job per request. Never share this non-thread-safe repository.
        var repository = new ResourcelessJobRepository();
        var step = new StepBuilder("insertProducts", repository).tasklet((contribution, context) -> {
            for (Row row : upload.products().stream().sorted(Comparator.comparing(Row::sku)).toList()) {
                int count = db.sql("""
                        INSERT INTO products(sku, name, category, unit_price_paise)
                        VALUES (?, ?, ?, ?) ON CONFLICT (sku) DO NOTHING
                        """).params(row.sku(), row.name().strip(), row.category(), row.unitPricePaise()).update();
                if (count == 0) throw new ExistingProduct();
                contribution.incrementWriteCount(1);
            }
            return RepeatStatus.FINISHED;
        }, transactions).build();
        var job = new JobBuilder("importCatalogue", repository).start(step).build();
        var operator = new TaskExecutorJobOperator();
        operator.setJobRepository(repository);
        operator.setJobRegistry(new MapJobRegistry());
        operator.setTaskExecutor(new SyncTaskExecutor());
        operator.setObservationRegistry(observations);
        operator.afterPropertiesSet();
        var execution = operator.start(job, new JobParameters());
        if (execution.getAllFailureExceptions().stream().anyMatch(ExistingProduct.class::isInstance)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "SKU already exists. No products imported.");
        }
        if (execution.getStatus() != BatchStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Import failed.");
        }
        return new Result(upload.products().size());
    }

    private static class ExistingProduct extends RuntimeException {}
}
