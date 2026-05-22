package com.example.batch.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * CONCEPT — Scheduler
 *
 * Spring Boot's auto-launch (JobLauncherApplicationRunner) is disabled via:
 *   spring.batch.job.enabled=false
 *
 * Instead, this scheduler triggers the job every 30 seconds.
 * Each run gets a unique "run.id" parameter (timestamp) so Spring Batch
 * treats it as a NEW job instance — otherwise it would refuse to re-run
 * a job that already COMPLETED with the same parameters.
 */
@Component
public class JobScheduler {

    private static final Logger log = LoggerFactory.getLogger(JobScheduler.class);

    private final JobLauncher jobLauncher;
    private final Job importStudentJob;

    public JobScheduler(JobLauncher jobLauncher, Job importStudentJob) {
        this.jobLauncher = jobLauncher;
        this.importStudentJob = importStudentJob;
    }

    // fixedRate = 30000ms → runs every 30 seconds
    // initialDelay = 3000ms → waits 3 seconds after app startup before first run
    @Scheduled(fixedRate = 30000, initialDelay = 3000)
    public void runJob() throws Exception {
        JobParameters params = new JobParametersBuilder()
                .addLong("run.id", System.currentTimeMillis())  // unique per run
                .toJobParameters();

        log.info("Scheduler triggering importStudentJob with run.id={}", params.getLong("run.id"));
        jobLauncher.run(importStudentJob, params);
    }
}
