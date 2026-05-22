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
Chunk size is `3` — so 8 students = 2 full chunks (6 records) + 1 partial chunk (2 records) = 3 commits total.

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
    .start(importStudentStep)
    // .next(anotherStep)   <- you can chain more steps here
    .build();
```
This Job has one Step. When the app starts, Spring Boot automatically launches this Job.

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
Spring Boot also creates a `JobLauncherApplicationRunner` that calls it automatically
the moment the application starts.

**You can see it in the logs when you run the app:**
```
o.s.b.c.l.s.TaskExecutorJobLauncher : Job: [SimpleJob: [name=importStudentJob]]
                                       launched with the following parameters: [{}]
```

**The property that controls it (`application.properties`):**
```properties
spring.batch.job.enabled=true   <- set to false to stop auto-launch on startup
```

**When would you use it manually?**
When you want to trigger a job from a REST API endpoint or a scheduler:
```java
@Autowired JobLauncher jobLauncher;
@Autowired Job importStudentJob;

jobLauncher.run(importStudentJob, new JobParametersBuilder()
    .addLong("run.id", System.currentTimeMillis())
    .toJobParameters());
```

**In this project:**
Spring Boot handles it automatically — no code needed.

---

### 9. JobParameters

**What it is:**
Key-value pairs passed to a Job when it is launched. They serve two purposes:
- **Identify** a unique job run — Spring Batch won't re-run a completed job with the same parameters
- **Pass input data** to the job at runtime (e.g., a file name, a date, a batch ID)

**Analogy:**
The work order handed to the factory manager each morning — it says which batch to process today.

**Example:**
```java
new JobParametersBuilder()
    .addString("fileName", "students.csv")
    .addLong("run.id", System.currentTimeMillis())  // makes each run unique
    .toJobParameters();
```

**In this project:**
The job is launched with empty parameters `[{}]` — which is fine for learning.
In production you would always pass a unique parameter (like a timestamp) so the job
can be re-run without Spring Batch thinking it already completed.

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
SELECT STEP_NAME, READ_COUNT, WRITE_COUNT, COMMIT_COUNT FROM BATCH_STEP_EXECUTION;
```

---

## How All Concepts Connect

```
App Starts
    |
    v
JobLauncherApplicationRunner         (auto-configured by Spring Boot)
    |
    v
JobLauncher.run(job, jobParameters)  (8) triggers the job with parameters (9)
    |
    v
+----------------------------------------------------------+
|                        JOB (7)                           |
|                   "importStudentJob"                     |
|                                                          |
|  +---------------------------------------------------+   |
|  |                   STEP (6)                        |   |
|  |             "importStudentStep"                   |   |
|  |                chunk size = 3                     |   |
|  |                                                   |   |
|  |  +----------+  +-------------+  +------------+   |   |
|  |  |  READER  |->|  PROCESSOR  |->|   WRITER   |   |   |
|  |  |   (3)    |  |    (4)      |  |    (5)     |   |   |
|  |  | CSV File |  | Add grade + |  | Insert to  |   |   |
|  |  |          |  | Uppercase   |  | H2 DB      |   |   |
|  |  +----------+  +-------------+  +------------+   |   |
|  |                                                   |   |
|  |  Managed by: TransactionManager (2)               |   |
|  +---------------------------------------------------+   |
|                                                          |
|  Tracked by: JobRepository (1)                           |
|  State stored in: JobExecution + StepExecution (10)      |
+----------------------------------------------------------+
```

---

## What Spring Boot Auto-Configures For You

As a beginner it's important to know what you get for free:

| Component | Auto-configured? | You write it? |
|---|---|---|
| `JobRepository` | Yes | No |
| `PlatformTransactionManager` | Yes | No |
| `JobLauncher` | Yes | No |
| `JobLauncherApplicationRunner` | Yes | No |
| `ItemReader` | No | Yes |
| `ItemProcessor` | No | Yes |
| `ItemWriter` | No | Yes |
| `Step` | No | Yes |
| `Job` | No | Yes |

---

## Project Structure

```
spring-batch-application/
├── pom.xml                                         <- Maven dependencies
└── src/main/
    ├── java/com/example/batch/
    │   ├── SpringBatchApplication.java             <- App entry point (@SpringBootApplication)
    │   ├── config/
    │   │   └── BatchConfig.java                   <- Job, Step, Reader, Processor (lambda), Writer
    │   ├── model/
    │   │   └── Student.java                       <- @Entity data model (CSV -> DB)
    │   └── repository/
    │       └── StudentRepository.java             <- JpaRepository — save() used by ItemWriter
    └── resources/
        ├── application.properties                 <- H2 + JPA + batch config
        └── students.csv                           <- Input data (8 students)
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

```
id,first_name,last_name,email,marks
1,Alice,Smith,alice@example.com,92
2,Bob,Jones,bob@example.com,55
3,Carol,White,carol@example.com,73
4,David,Brown,david@example.com,48
5,Eva,Davis,eva@example.com,85
6,Frank,Miller,frank@example.com,61
7,Grace,Wilson,grace@example.com,39
8,Henry,Moore,henry@example.com,78
```

---

## What the Processor Does

| Field       | Before (CSV)   | After (DB)       |
|-------------|----------------|------------------|
| `firstName` | `Alice`        | `ALICE`          |
| `lastName`  | `Smith`        | `SMITH`          |
| `grade`     | _(not in CSV)_ | `A` (marks 92)   |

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

You will see logs like:
```
o.s.b.c.l.s.TaskExecutorJobLauncher  : Job: [importStudentJob] launched with parameters: [{}]
Executing step: [importStudentStep]
Processed: Student{id=1, name=ALICE SMITH, marks=92, grade=A}
Processed: Student{id=2, name=BOB JONES, marks=55, grade=C}
...
Job: [importStudentJob] completed with status: [COMPLETED]
```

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
-- See your processed students
SELECT * FROM students;

-- See job execution history (tracked by JobRepository)
SELECT JOB_INSTANCE_ID, STATUS, START_TIME, END_TIME FROM BATCH_JOB_EXECUTION;

-- See step-level stats: read count, write count, commit count
SELECT STEP_NAME, READ_COUNT, WRITE_COUNT, COMMIT_COUNT FROM BATCH_STEP_EXECUTION;
```

---

## Why DB Column Order Does Not Match Your Entity Class

You may notice that `SELECT * FROM students` shows columns in a different order
than the fields defined in `Student.java` — for example:

```
ID | MARKS | EMAIL | FIRST_NAME | GRADE | LAST_NAME
```

instead of the expected:

```
ID | FIRST_NAME | LAST_NAME | EMAIL | MARKS | GRADE
```

This is completely normal. Here is why:

- Column order in `SELECT *` is determined by how the **database physically created the table** — not by your Java class field order
- When using `spring.jpa.hibernate.ddl-auto=create`, **Hibernate creates columns in its own internal order** (usually alphabetical in H2)
- Your `@Entity` class field order has **no effect** on the DB column display order
- This behaviour is the same across all databases — H2, MySQL, PostgreSQL, Oracle

The fix is simple — always **explicitly name the columns** in your query:

```sql
-- Columns will always appear in exactly this order
SELECT id, first_name, last_name, email, marks, grade FROM students;
```

> `SELECT *` column order is always the database's internal order and is never
> guaranteed to match your Java class field order.

---

## Things to Experiment With (Next Steps)

| Experiment | How |
|---|---|
| Skip records | Return `null` in the `processor()` lambda for students with marks < 60 |
| Change chunk size | Change `chunk(3, ...)` to `chunk(1, ...)` or `chunk(8, ...)` and observe commit count |
| Add a second Step | Add `.next(anotherStep)` in `importStudentJob` |
| Trigger job manually | Set `spring.batch.job.enabled=false` and inject `JobLauncher` to run it yourself |
| Read from DB instead | Replace `FlatFileItemReader` with `JdbcCursorItemReader` |
| Write to a file | Replace `RepositoryItemWriter` with `FlatFileItemWriter` |

---

## Key Takeaway

> In Spring Batch: **JobLauncher -> Job -> Step -> (Reader -> Processor -> Writer)**
>
> The `JobRepository` remembers everything. The `TransactionManager` keeps data safe.
> `JobParameters` make each run unique. The `chunk` size controls how often data is committed.
> Spring Boot auto-configures `JobLauncher`, `JobRepository`, and `TransactionManager` —
> so you only need to focus on writing the Reader, Processor, Writer, Step, and Job.
