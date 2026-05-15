package com.example.batch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point — Spring Boot auto-configures:
 *   - JobRepository (uses H2 to store batch metadata tables like BATCH_JOB_INSTANCE)
 *   - PlatformTransactionManager (DataSourceTransactionManager for H2)
 *   - Runs the Job on startup (spring.batch.job.enabled=true)
 */
@SpringBootApplication
public class SpringBatchApplication {
    public static void main(String[] args) {
        SpringApplication.run(SpringBatchApplication.class, args);
    }
}
