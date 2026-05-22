package com.example.batch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point — Spring Boot auto-configures:
 *   - JobRepository (uses H2 to store batch metadata tables like BATCH_JOB_INSTANCE)
 *   - PlatformTransactionManager (DataSourceTransactionManager for H2)
 *   - Job is NOT auto-launched (spring.batch.job.enabled=false)
 *   - @EnableScheduling activates JobScheduler to trigger the job every 30 seconds
 */
@SpringBootApplication
@EnableScheduling
public class SpringBatchApplication {
    public static void main(String[] args) {
        SpringApplication.run(SpringBatchApplication.class, args);
    }
}
