package com.example.batch.config;

import com.example.batch.model.Student;
import com.example.batch.processor.StudentProcessor;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.database.JdbcBatchItemWriter;
import org.springframework.batch.item.database.builder.JdbcBatchItemWriterBuilder;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;

/**
 * Central Spring Batch configuration.
 *
 * All 7 key concepts are wired here:
 *
 *  1. JobRepository          — Auto-configured by Spring Boot (stores job metadata in H2)
 *  2. PlatformTransactionManager — Auto-configured by Spring Boot (manages chunk transactions)
 *  3. ItemReader             — FlatFileItemReader reads students.csv
 *  4. ItemProcessor          — StudentProcessor adds grade + uppercases names
 *  5. ItemWriter             — JdbcBatchItemWriter inserts into students table
 *  6. Step                   — Ties Reader → Processor → Writer with chunk size
 *  7. Job                    — Orchestrates one or more Steps
 */
@Configuration
public class BatchConfig {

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
                .linesToSkip(1)                                          // skip header row
                .targetType(Student.class)
                .build();
    }

    // -------------------------------------------------------------------------
    // CONCEPT 4 — ItemProcessor
    // -------------------------------------------------------------------------
    @Bean
    public StudentProcessor processor() {
        return new StudentProcessor();
    }

    // -------------------------------------------------------------------------
    // CONCEPT 5 — ItemWriter
    // Writes processed Student objects into the H2 students table
    // -------------------------------------------------------------------------
    @Bean
    public JdbcBatchItemWriter<Student> writer(DataSource dataSource) {
        return new JdbcBatchItemWriterBuilder<Student>()
                .dataSource(dataSource)
                .sql("INSERT INTO students (id, first_name, last_name, email, marks, grade) " +
                     "VALUES (:id, :firstName, :lastName, :email, :marks, :grade)")
                .beanMapped()   // maps Student getters to :namedParams above
                .build();
    }

    // -------------------------------------------------------------------------
    // CONCEPT 6 — Step
    // chunk(3) means: read 3 items → process 3 items → write 3 items → commit
    // JobRepository (concept 1) and TransactionManager (concept 2) are injected
    // -------------------------------------------------------------------------
    @Bean
    public Step importStudentStep(JobRepository jobRepository,
                                  PlatformTransactionManager transactionManager,
                                  FlatFileItemReader<Student> reader,
                                  StudentProcessor processor,
                                  JdbcBatchItemWriter<Student> writer) {
        return new StepBuilder("importStudentStep", jobRepository)
                .<Student, Student>chunk(3, transactionManager)  // chunk size = 3
                .reader(reader)
                .processor(processor)
                .writer(writer)
                .build();
    }

    // -------------------------------------------------------------------------
    // CONCEPT 7 — Job
    // A Job holds one or more Steps. JobRepository tracks execution history.
    // -------------------------------------------------------------------------
    @Bean
    public Job importStudentJob(JobRepository jobRepository, Step importStudentStep) {
        return new JobBuilder("importStudentJob", jobRepository)
                .start(importStudentStep)
                .build();
    }
}
