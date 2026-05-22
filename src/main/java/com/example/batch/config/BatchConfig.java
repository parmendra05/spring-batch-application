package com.example.batch.config;

import com.example.batch.model.Student;
import com.example.batch.repository.StudentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobExecutionListener;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.ItemProcessor;
import org.springframework.batch.item.data.RepositoryItemWriter;
import org.springframework.batch.item.data.builder.RepositoryItemWriterBuilder;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Central Spring Batch configuration.
 *
 * All 7 key concepts are wired here:
 *
 *  1. JobRepository              — Auto-configured by Spring Boot (stores job metadata in H2)
 *  2. PlatformTransactionManager — Auto-configured by Spring Boot (manages chunk transactions)
 *  3. ItemReader                 — FlatFileItemReader reads students.csv
 *  4. ItemProcessor              — Lambda directly inside processor() bean
 *  5. ItemWriter                 — RepositoryItemWriter saves via StudentRepository (JPA)
 *  6. Step                       — Ties Reader -> Processor -> Writer with chunk size
 *  7. Job                        — Orchestrates one or more Steps
 *  8. JobExecutionListener       — Hooks that run before/after the Job
 *  9. Fault Tolerance            — skip() lets the Step skip bad records instead of failing
 */
@Configuration
public class BatchConfig {

    private static final Logger log = LoggerFactory.getLogger(BatchConfig.class);

    // -------------------------------------------------------------------------
    // CONCEPT 3 — ItemReader
    // Reads students.csv line by line, maps columns to Student fields
    // -------------------------------------------------------------------------
    @Bean
    public FlatFileItemReader<Student> reader() {
        return new FlatFileItemReaderBuilder<Student>()
                .name("studentItemReader")
                .resource(new ClassPathResource("students.csv"))
                .delimited()
                .names("id", "firstName", "lastName", "email", "marks")  // CSV column headers
                .linesToSkip(1)                                           // skip header row
                .targetType(Student.class)
                .build();
    }

    // -------------------------------------------------------------------------
    // CONCEPT 4 — ItemProcessor
    // ItemProcessor is a functional interface — logic goes directly as a lambda
    // Return null to SKIP a record — it won't be written to DB
    // -------------------------------------------------------------------------
    @Bean
    public ItemProcessor<Student, Student> processor() {
        return student -> {
            String grade;
            if (student.getMarks() > 80) {
                grade = "A";          // marks > 80
            } else if (student.getMarks() >= 60) {
                grade = "B";          // marks 60-80
            } else {
                grade = "C";          // marks < 60
            }

            student.setGrade(grade);
            student.setFirstName(student.getFirstName().toUpperCase());
            student.setLastName(student.getLastName().toUpperCase());

            log.info("Processed: {}", student);
            return student;
        };
    }

    // -------------------------------------------------------------------------
    // CONCEPT 5 — ItemWriter
    // Uses JPA repository's save() method to persist each Student entity
    // No SQL needed — JPA handles it via @Entity mapping on Student
    // -------------------------------------------------------------------------
    @Bean
    public RepositoryItemWriter<Student> writer(StudentRepository studentRepository) {
        return new RepositoryItemWriterBuilder<Student>()
                .repository(studentRepository)
                .methodName("save")   // calls studentRepository.save(student) for each item
                .build();
    }

    // -------------------------------------------------------------------------
    // CONCEPT 6 — Step  +  CONCEPT 9 — Fault Tolerance
    // chunk(3) means: read 3 items -> process 3 items -> write 3 items -> commit
    //
    // faultTolerant()           — enables the fault-tolerance sub-system
    // .skip(Exception.class)    — if ANY exception occurs on a record, skip that record
    // .skipLimit(2)             — allow at most 2 skips total; 3rd bad record fails the job
    //
    // Without fault tolerance: one bad CSV row crashes the entire job.
    // With fault tolerance:    bad rows are skipped and logged; good rows still save.
    // -------------------------------------------------------------------------
    @Bean
    public Step importStudentStep(JobRepository jobRepository,
                                  PlatformTransactionManager transactionManager,
                                  FlatFileItemReader<Student> reader,
                                  ItemProcessor<Student, Student> processor,
                                  RepositoryItemWriter<Student> writer) {
        return new StepBuilder("importStudentStep", jobRepository)
                .<Student, Student>chunk(3, transactionManager)
                .reader(reader)
                .processor(processor)
                .writer(writer)
                .faultTolerant()
                .skip(Exception.class)
                .skipLimit(2)
                .build();
    }

    // -------------------------------------------------------------------------
    // CONCEPT 7 — Job  +  CONCEPT 8 — JobExecutionListener
    //
    // listener() is an anonymous class implementing JobExecutionListener.
    // beforeJob() runs before the first Step starts.
    // afterJob()  runs after the last Step finishes (even on failure).
    // -------------------------------------------------------------------------
    @Bean
    public JobExecutionListener listener() {
        return new JobExecutionListener() {
            @Override
            public void beforeJob(JobExecution jobExecution) {
                log.info(">>> JOB STARTING: {} | run.id={}",
                        jobExecution.getJobInstance().getJobName(),
                        jobExecution.getJobParameters().getLong("run.id"));
            }

            @Override
            public void afterJob(JobExecution jobExecution) {
                log.info(">>> JOB FINISHED: {} | Status={} | SkipCount={}",
                        jobExecution.getJobInstance().getJobName(),
                        jobExecution.getStatus(),
                        jobExecution.getStepExecutions().iterator().next().getSkipCount());
            }
        };
    }

    @Bean
    public Job importStudentJob(JobRepository jobRepository, Step importStudentStep,
                                JobExecutionListener listener) {
        return new JobBuilder("importStudentJob", jobRepository)
                .listener(listener)
                .start(importStudentStep)
                .build();
    }
}
