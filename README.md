# Spring Batch with Spring Boot 3.5.x — Beginner's Guide

A hands-on Spring Batch application that reads student data from a CSV file,
transforms it using a processor, and saves the result into an H2 in-memory database.

---

## What is Spring Batch?

Spring Batch is a framework for processing **large volumes of data** in bulk — like reading
thousands of records from a file, transforming them, and saving them to a database.

Think of it like an **assembly line in a factory**:
- A worker **picks up** raw material (Reader)
- Another worker **shapes** it (Processor)
- Another worker **packages** it (Writer)
- A **supervisor** manages the whole line (Job + Step)
- A **manager** gives the order to start (JobLauncher)

---

## Core Concepts of Spring Batch

These are the building blocks you must understand. Every Spring Batch application uses them.
Spring Boot auto-configures concepts 1, 2, 8, and 9 — you never write code for them.

---

### 1. JobRepository

**What it is:**
A storage system that keeps track of everything that happens during a batch job —
when it started, when it finished, whether it passed or failed, how many records were processed.

**Where it lives:**
Spring Boot auto-configures it. It creates special tables in your database automatically
(e.g., `BATCH_JOB_INSTANCE`, `BATCH_JOB_EXECUTION`, `BATCH_STEP_EXECUTION`).

**Analogy:**
A logbook that records every shift a factory worker does — start time, end time, output count.

**In this project:**
Spring Boot uses the H2 database to store all job metadata automatically.
You don't write any code for this — it's fully auto-configured.

---

### 2. PlatformTransactionManager

**What it is:**
Manages **database transactions** for each chunk of data. It ensures that if something
goes wrong while writing a chunk, the entire chunk is rolled back — not just half of it.

**Where it lives:**
Also auto-configured by Spring Boot. It wraps each chunk in a transaction:
`BEGIN → read → process → write → COMMIT` (or `ROLLBACK` on failure).

**Analogy:**
A safety net. If 3 items are being packaged and one fails, all 3 go back to the line —
nothing is half-done.

**In this project:**
Used inside the `Step` definition:
```java
.<Student, Student>chunk(3, transactionManager)
```
Every 3 records = 1 transaction. If writing record 3 fails, records 1 and 2 are also rolled back.
If the last chunk has fewer than 3 records, it still commits — chunk size is a **maximum**, not a strict requirement.

---

### 3. ItemReader

**What it is:**
Reads data **one item at a time** from a source (CSV file, database, API, XML, etc.).
It keeps reading until there is nothing left, then returns `null` to signal "done".

**Interface:**
```java
public interface ItemReader<T> {
    T read() throws Exception;  // returns null when input is exhausted
}
```

**Analogy:**
The worker at the start of the assembly line who picks up one raw item at a time from the input bin.

**In this project (`BatchConfig.java`):**
```java
new FlatFileItemReaderBuilder<Student>()
    .resource(new ClassPathResource("students.csv"))
    .delimited()
    .names("id", "firstName", "lastName", "email", "marks")
    .linesToSkip(1)   // skip the header row
    .targetType(Student.class)
    .build();
```
Reads `students.csv` line by line and maps each row to a `Student` object.

---

### 4. ItemProcessor

**What it is:**
Takes one item from the Reader, **applies business logic**, and returns a (possibly different)
item to be passed to the Writer.

- You can **transform** the data (e.g., uppercase a name, calculate a field)
- You can **filter/skip** a record by returning `null`
- The input type and output type can be different (e.g., read a `CsvRow`, write a `Student`)

**Interface:**
```java
public interface ItemProcessor<I, O> {
    O process(I item) throws Exception;  // return null to skip this item
}
```

**Analogy:**
The worker in the middle of the assembly line who inspects and modifies each item.
If the item is defective, they throw it away (return null = skip).

**In this project (`BatchConfig.java`):**
```java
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
```
Logic is written directly as a lambda inside the `processor()` bean — no separate class needed.
`ItemProcessor` is a functional interface, so a lambda works perfectly.

---

### 5. ItemWriter

**What it is:**
Receives a **list (chunk)** of processed items and writes them all at once to a destination
(database, file, API, etc.). It writes in batches, not one by one — this is what makes
Spring Batch efficient.

**Interface:**
```java
public interface ItemWriter<T> {
    void write(Chunk<? extends T> items) throws Exception;
}
```

**Analogy:**
The worker at the end of the assembly line who takes a box of finished items and ships them out.

**In this project (`BatchConfig.java`):**
```java
new RepositoryItemWriterBuilder<Student>()
    .repository(studentRepository)
    .methodName("save")   // calls studentRepository.save(student) for each item
    .build();
```
Uses Spring Data JPA `StudentRepository.save()` to persist each student.
No SQL needed — Hibernate generates it automatically from the `@Entity` mapping on `Student`.

---

### 6. Step

**What it is:**
A **Step** is one complete unit of work inside a Job. It wires together the Reader,
Processor, and Writer and defines the **chunk size** — how many items to read/process/write
before committing a transaction.

```
Step = Reader + Processor + Writer + chunk size + transaction
```

**Chunk-oriented processing (the most important concept):**
```
Read(1) -> Process(1) -> buffer
Read(2) -> Process(2) -> buffer
Read(3) -> Process(3) -> buffer  <- chunk size reached!
                               -> Write([1,2,3]) -> COMMIT
Read(4) -> Process(4) -> buffer
...
```

**Analogy:**
One shift on the assembly line. The supervisor says: "Process 3 items, then ship them out,
then start the next 3."

**In this project (`BatchConfig.java`):**
```java
new StepBuilder("importStudentStep", jobRepository)
    .<Student, Student>chunk(3, transactionManager)  // process 3 at a time
    .reader(reader)
    .processor(processor)
    .writer(writer)
    .build();
```
Chunk size is `3` — so 20 students = 6 full chunks (18 records) + 1 partial chunk (2 records) = 7 commits total.

For 20 records with `chunk(3)` it would be:
```
Chunk 1  -> Read(1,2,3)    -> Process -> Write -> COMMIT
Chunk 2  -> Read(4,5,6)    -> Process -> Write -> COMMIT
Chunk 3  -> Read(7,8,9)    -> Process -> Write -> COMMIT
Chunk 4  -> Read(10,11,12) -> Process -> Write -> COMMIT
Chunk 5  -> Read(13,14,15) -> Process -> Write -> COMMIT
Chunk 6  -> Read(16,17,18) -> Process -> Write -> COMMIT
Chunk 7  -> Read(19,20)    -> Reader returns null (end of file)
          -> Process(19,20) -> Write(19,20) -> COMMIT  <- partial chunk, still commits!
```
Total = 7 commits. The last chunk only had 2 records but still committed.
Chunk size is the **maximum** per transaction — a partial chunk at the end always commits.

---

### 7. Job

**What it is:**
A **Job** is the top-level container that holds one or more Steps and runs them in order.
It is the entry point for the entire batch process.

- A Job can have **one step** or **many steps** chained together
- Each Job execution is tracked by the `JobRepository`
- A Job can be re-run, scheduled, or triggered manually

**Analogy:**
The entire factory operation for one day. It may have multiple shifts (Steps) that run one after another.

**In this project (`BatchConfig.java`):**
```java
new JobBuilder("importStudentJob", jobRepository)
    .listener(listener)
    .start(importStudentStep)
    .build();
```
This Job has one Step and one Listener attached to it.

---

### 8. JobLauncher

**What it is:**
The component responsible for **actually starting a Job**. It takes a `Job` and `JobParameters`
and triggers the execution. Think of it as the ignition key — the Job is the engine,
but nothing moves until JobLauncher turns the key.

**Interface:**
```java
public interface JobLauncher {
    JobExecution run(Job job, JobParameters jobParameters) throws ...;
}
```

**Analogy:**
The factory manager who walks in every morning and says "start the assembly line" —
the line (Job) is already set up, but it won't move until he gives the order.

**Where it lives:**
Auto-configured by Spring Boot as `TaskExecutorJobLauncher`. You never write it.

**The property that controls auto-launch (`application.properties`):**
```properties
spring.batch.job.enabled=false   <- disabled in this project; JobScheduler controls launching
```

**In this project:**
`JobScheduler.java` injects `JobLauncher` and calls it on a schedule:
```java
jobLauncher.run(importStudentJob, new JobParametersBuilder()
    .addLong("run.id", System.currentTimeMillis())
    .toJobParameters());
```

---

### 9. JobParameters

**What it is:**
Key-value pairs passed to a Job when it is launched. They serve two purposes:
- **Identify** a unique job run — Spring Batch won't re-run a completed job with the same parameters
- **Pass input data** to the job at runtime (e.g., a file name, a date, a batch ID)

**Analogy:**
The work order handed to the factory manager each morning — it says which batch to process today.

**In this project:**
Each scheduled run passes a unique `run.id` (current timestamp) so Spring Batch treats
every scheduled trigger as a brand-new job instance:
```java
new JobParametersBuilder()
    .addLong("run.id", System.currentTimeMillis())
    .toJobParameters();
```
Without this, Spring Batch would refuse to re-run a job that already COMPLETED —
because it would see the same parameters and think "I already did this".

---

### 10. JobExecution & StepExecution

**What they are:**
Runtime objects that hold the **live state** of a running Job or Step.
They are created by `JobLauncher` when a job starts and updated throughout execution.

| Object | What it tracks |
|---|---|
| `JobExecution` | Start time, end time, status (COMPLETED/FAILED), exit code |
| `StepExecution` | Read count, write count, skip count, commit count per step |

**Where they live:**
Persisted automatically by `JobRepository` into these H2 tables:
- `BATCH_JOB_EXECUTION` — one row per job run
- `BATCH_STEP_EXECUTION` — one row per step per job run

**You can query them in H2 console:**
```sql
SELECT JOB_INSTANCE_ID, STATUS, START_TIME, END_TIME FROM BATCH_JOB_EXECUTION;
SELECT STEP_NAME, READ_COUNT, WRITE_COUNT, SKIP_COUNT, COMMIT_COUNT FROM BATCH_STEP_EXECUTION;
```

---

### 11. Scheduler

**What it is:**
A mechanism to **automatically trigger a Job on a time-based schedule** — instead of
running it once on startup. Spring's `@Scheduled` annotation handles this.

**Why you need it:**
In real applications, batch jobs run on a schedule — every night, every hour, every 30 seconds.
You don't want to manually restart the app each time.

**How it works:**
1. Disable Spring Boot's auto-launch: `spring.batch.job.enabled=false`
2. Add `@EnableScheduling` on your main class
3. Create a `@Component` with a `@Scheduled` method that calls `JobLauncher.run()`
4. Pass a unique `run.id` parameter each time so Spring Batch treats each trigger as a new run

**Analogy:**
An alarm clock that wakes up the factory manager every 30 seconds and tells him to start the line.

**In this project (`JobScheduler.java`):**
```java
@Scheduled(fixedRate = 30000, initialDelay = 3000)
public void runJob() throws Exception {
    JobParameters params = new JobParametersBuilder()
            .addLong("run.id", System.currentTimeMillis())
            .toJobParameters();
    jobLauncher.run(importStudentJob, params);
}
```
- `fixedRate = 30000` — runs every 30 seconds
- `initialDelay = 3000` — waits 3 seconds after startup before the first run
- `run.id = currentTimeMillis()` — makes each run unique so Spring Batch doesn't skip it

**You will see this in the logs:**
```
Scheduler triggering importStudentJob with run.id=1718000000000
>>> JOB STARTING: importStudentJob | run.id=1718000000000
Executing step: [importStudentStep]
...
>>> JOB FINISHED: importStudentJob | Status=COMPLETED | SkipCount=1
```

---

### 12. JobExecutionListener (Listener)

**What it is:**
Hooks that let you **run custom code before and after a Job executes**.
Spring Batch calls these automatically — you just implement the interface.

**Interface:**
```java
public interface JobExecutionListener {
    void beforeJob(JobExecution jobExecution);  // called before Step 1 starts
    void afterJob(JobExecution jobExecution);   // called after last Step finishes (even on failure)
}
```

**Analogy:**
A quality inspector who checks the assembly line before the shift starts (beforeJob)
and writes a report after the shift ends (afterJob) — regardless of whether the shift went well.

**Why use it:**
- Log job start/end with parameters
- Send a notification when a job fails
- Clean up temporary files after a job
- Record metrics (how many records were skipped, how long it took)

**In this project (`BatchConfig.java`):**
```java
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
```
The listener is attached to the Job via `.listener(listener)` in the `JobBuilder`.

**afterJob() always runs** — even if the job fails. This makes it the right place for
cleanup or alerting logic that must happen no matter what.

> There is also `StepExecutionListener` (beforeStep / afterStep) if you need hooks
> at the Step level instead of the Job level.

---

### 13. Fault Tolerance

**What it is:**
The ability of a Step to **skip bad records** instead of crashing the entire job when
an error occurs on a single item.

**The problem without fault tolerance:**
```
Read(19) -> Process(19) -> OK
Read(20) -> Process(20) -> OK
Read(21) -> BAD ROW -> NumberFormatException
            -> ENTIRE JOB FAILS — records 1-20 may be rolled back!
```

**The solution with fault tolerance:**
```
Read(21) -> BAD ROW -> NumberFormatException
            -> skip this record (skipCount++)
            -> continue with next record
            -> Job still COMPLETES
```

**How it works:**
- `.faultTolerant()` — enables the fault-tolerance sub-system on the Step
- `.skip(Exception.class)` — which exception type should trigger a skip
- `.skipLimit(2)` — maximum number of skips allowed; if exceeded, the job fails

**Analogy:**
A quality inspector on the assembly line. If one item is defective, they set it aside
and keep the line moving. But if more than 2 items are defective in a row, they stop
the entire line — something is seriously wrong.

**In this project (`BatchConfig.java`):**
```java
new StepBuilder("importStudentStep", jobRepository)
    .<Student, Student>chunk(3, transactionManager)
    .reader(reader)
    .processor(processor)
    .writer(writer)
    .faultTolerant()
    .skip(Exception.class)
    .skipLimit(2)
    .build();
```

**The bad row in `students.csv`:**
```
21,BAD_ROW,,,NOT_A_NUMBER
```
Row 21 has `NOT_A_NUMBER` in the `marks` column. When the Reader tries to map this
to an `int`, it throws a `NumberFormatException`. With fault tolerance enabled,
this row is skipped and the job still completes with `SkipCount=1`.

**You will see this in the logs:**
```
>>> JOB FINISHED: importStudentJob | Status=COMPLETED | SkipCount=1
```

**And in H2 console:**
```sql
SELECT STEP_NAME, READ_COUNT, WRITE_COUNT, SKIP_COUNT FROM BATCH_STEP_EXECUTION;
-- SKIP_COUNT will be 1
```

---

## How All Concepts Connect

```
App Starts
    |
    v
@EnableScheduling activates JobScheduler      (11 — Scheduler)
    |
    | every 30 seconds
    v
JobScheduler.runJob()
    |
    v
JobLauncher.run(job, jobParameters)           (8) triggers the job with unique run.id (9)
    |
    v
JobExecutionListener.beforeJob()              (12 — Listener: logs job start)
    |
    v
+----------------------------------------------------------+
|                        JOB (7)                           |
|                   "importStudentJob"                     |
|                                                          |
|  +---------------------------------------------------+   |
|  |                   STEP (6)                        |   |
|  |             "importStudentStep"                   |   |
|  |           chunk size = 3, skipLimit = 2           |   |
|  |                                                   |   |
|  |  +----------+  +-------------+  +------------+   |   |
|  |  |  READER  |->|  PROCESSOR  |->|   WRITER   |   |   |
|  |  |   (3)    |  |    (4)      |  |    (5)     |   |   |
|  |  | CSV File |  | Add grade + |  | Insert to  |   |   |
|  |  |          |  | Uppercase   |  | H2 DB      |   |   |
|  |  +----------+  +-------------+  +------------+   |   |
|  |       |                                           |   |
|  |  BAD ROW? -> skip (13 — Fault Tolerance)          |   |
|  |                                                   |   |
|  |  Managed by: TransactionManager (2)               |   |
|  +---------------------------------------------------+   |
|                                                          |
|  Tracked by: JobRepository (1)                           |
|  State stored in: JobExecution + StepExecution (10)      |
+----------------------------------------------------------+
    |
    v
JobExecutionListener.afterJob()               (12 — Listener: logs status + skip count)
```

---

## What Spring Boot Auto-Configures For You

| Component | Auto-configured? | You write it? |
|---|---|---|
| `JobRepository` | Yes | No |
| `PlatformTransactionManager` | Yes | No |
| `JobLauncher` | Yes | No |
| `JobLauncherApplicationRunner` | Yes (disabled here) | No |
| `ItemReader` | No | Yes |
| `ItemProcessor` | No | Yes |
| `ItemWriter` | No | Yes |
| `Step` | No | Yes |
| `Job` | No | Yes |
| `Scheduler` | No | Yes (`JobScheduler.java`) |
| `JobExecutionListener` | No | Yes (in `BatchConfig.java`) |
| Fault Tolerance | No | Yes (`.faultTolerant()` on Step) |

---

## Project Structure

```
spring-batch-application/
├── pom.xml                                         <- Maven dependencies
└── src/main/
    ├── java/com/example/batch/
    │   ├── SpringBatchApplication.java             <- @SpringBootApplication + @EnableScheduling
    │   ├── config/
    │   │   ├── BatchConfig.java                   <- Job, Step, Reader, Processor, Writer,
    │   │   │                                         Listener, Fault Tolerance
    │   │   └── JobScheduler.java                  <- @Scheduled trigger — runs job every 30s
    │   ├── model/
    │   │   └── Student.java                       <- @Entity data model (CSV -> DB)
    │   └── repository/
    │       └── StudentRepository.java             <- JpaRepository — save() used by ItemWriter
    └── resources/
        ├── application.properties                 <- H2 + JPA + batch config
        └── students.csv                           <- 20 good rows + 1 bad row (row 21)
```

---

## Tech Stack

| Technology        | Version | Purpose                          |
|-------------------|---------|----------------------------------|
| Spring Boot       | 3.5.0   | Application framework            |
| Spring Batch      | 5.x     | Batch processing framework       |
| H2 Database       | Runtime | In-memory database               |
| Java              | 21      | Programming language             |
| Maven             | 3.x     | Build tool                       |

---

## Input CSV (`students.csv`)

20 valid rows + 1 intentionally bad row to demonstrate fault tolerance:

```
id,first_name,last_name,email,marks
1,Sweta,Sharma,sweta.sharma@example.com,85
...
20,Simran,Malhotra,simran.malhotra@example.com,60
21,BAD_ROW,,,NOT_A_NUMBER    <- triggers NumberFormatException -> skipped by fault tolerance
```

---

## What the Processor Does

| Field       | Before (CSV)   | After (DB)        |
|-------------|----------------|-------------------|
| `firstName` | `Sweta`        | `SWETA`           |
| `lastName`  | `Sharma`       | `SHARMA`          |
| `grade`     | _(not in CSV)_ | `A` (marks 85)    |

Grade logic:
- marks > 80  -> `A`
- marks 60-80 -> `B`
- marks < 60  -> `C`

---

## How to Run

**Prerequisites:** Java 21+, Maven 3.x

```bash
mvn spring-boot:run
```

The job does NOT run on startup. Instead, `JobScheduler` waits 3 seconds then triggers
it every 30 seconds. You will see logs like:

```
Scheduler triggering importStudentJob with run.id=1718000000000
>>> JOB STARTING: importStudentJob | run.id=1718000000000
Executing step: [importStudentStep]
Processed: Student{id=1, name=SWETA SHARMA, marks=85, grade=A}
...
>>> JOB FINISHED: importStudentJob | Status=COMPLETED | SkipCount=1
```

`SkipCount=1` confirms that row 21 (the bad row) was skipped by fault tolerance.

---

## View Data in H2 Console

1. Run the app with `mvn spring-boot:run`
2. Open your browser -> `http://localhost:8080/h2-console`
3. Use these settings:
   - JDBC URL: `jdbc:h2:mem:batchdb`
   - Username: `sa`
   - Password: _(leave blank)_
4. Click **Connect**, then run:

```sql
-- See your processed students (20 rows — bad row 21 was skipped)
SELECT id, first_name, last_name, email, marks, grade FROM students;

-- See job execution history — one row per scheduled run
SELECT JOB_INSTANCE_ID, STATUS, START_TIME, END_TIME FROM BATCH_JOB_EXECUTION;

-- See step-level stats: read count, write count, SKIP count, commit count
SELECT STEP_NAME, READ_COUNT, WRITE_COUNT, SKIP_COUNT, COMMIT_COUNT FROM BATCH_STEP_EXECUTION;
```

---

## Why DB Column Order Does Not Match Your Entity Class

You may notice that `SELECT * FROM students` shows columns in a different order
than the fields defined in `Student.java`. This is completely normal:

- Column order in `SELECT *` is determined by how the **database physically created the table**
- When using `spring.jpa.hibernate.ddl-auto=create`, **Hibernate creates columns in its own internal order** (usually alphabetical in H2)
- Your `@Entity` class field order has **no effect** on the DB column display order

Always explicitly name the columns in your query:

```sql
SELECT id, first_name, last_name, email, marks, grade FROM students;
```

---

## Things to Experiment With (Next Steps)

| Experiment | How |
|---|---|
| Change schedule rate | Change `fixedRate = 30000` to `fixedRate = 10000` in `JobScheduler` |
| Add a StepExecutionListener | Implement `StepExecutionListener` for `beforeStep` / `afterStep` hooks |
| Increase skipLimit | Change `.skipLimit(2)` to `.skipLimit(5)` and add more bad rows |
| Add retry | Add `.retry(Exception.class).retryLimit(3)` alongside `.skip()` |
| Add a second Step | Add `.next(anotherStep)` in `importStudentJob` |
| Read from DB instead | Replace `FlatFileItemReader` with `JdbcCursorItemReader` |
| Write to a file | Replace `RepositoryItemWriter` with `FlatFileItemWriter` |

---

## Key Takeaway

> In Spring Batch: **Scheduler -> JobLauncher -> Job -> Step -> (Reader -> Processor -> Writer)**
>
> The `JobRepository` remembers everything. The `TransactionManager` keeps data safe.
> `JobParameters` make each run unique. The `chunk` size controls how often data is committed.
> The `Listener` hooks let you run code before/after the job.
> `Fault Tolerance` lets bad records be skipped so the job still completes.
> Spring Boot auto-configures `JobLauncher`, `JobRepository`, and `TransactionManager` —
> so you only need to focus on writing the Reader, Processor, Writer, Step, Job,
> Scheduler, Listener, and Fault Tolerance configuration.
