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

---

## The 7 Core Concepts of Spring Batch

These are the building blocks you must understand. Every Spring Batch application uses them.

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

**In this project (`StudentProcessor.java`):**
```java
public Student process(Student student) {
    String grade;
    if (student.getMarks() > 80) {
        grade = "A";          // marks > 80
    } else if (student.getMarks() >= 60) {
        grade = "B";          // marks 60–80
    } else {
        grade = "C";          // marks < 60
    }
    student.setGrade(grade);
    student.setFirstName(student.getFirstName().toUpperCase());
    student.setLastName(student.getLastName().toUpperCase());
    return student;
}
```
Adds a `grade` field based on marks and uppercases the student's name before saving to DB.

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
new JdbcBatchItemWriterBuilder<Student>()
    .dataSource(dataSource)
    .sql("INSERT INTO students (id, first_name, last_name, email, marks, grade) " +
         "VALUES (:id, :firstName, :lastName, :email, :marks, :grade)")
    .beanMapped()   // maps Student getters → SQL named parameters
    .build();
```
Inserts all students in a chunk into the H2 `students` table in one batch SQL call.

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
Read(1) → Process(1) → buffer
Read(2) → Process(2) → buffer
Read(3) → Process(3) → buffer  ← chunk size reached!
                              → Write([1,2,3]) → COMMIT
Read(4) → Process(4) → buffer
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
    // .next(anotherStep)   ← you can chain more steps here
    .build();
```
This Job has one Step. When the app starts, Spring Boot automatically launches this Job.

---

## How All 7 Concepts Connect

```
┌─────────────────────────────────────────────────────────┐
│                        JOB (7)                          │
│                   "importStudentJob"                    │
│                                                         │
│  ┌──────────────────────────────────────────────────┐   │
│  │                   STEP (6)                       │   │
│  │             "importStudentStep"                  │   │
│  │                chunk size = 3                    │   │
│  │                                                  │   │
│  │  ┌──────────┐  ┌─────────────┐  ┌────────────┐  │   │
│  │  │  READER  │→ │  PROCESSOR  │→ │   WRITER   │  │   │
│  │  │   (3)    │  │    (4)      │  │    (5)     │  │   │
│  │  │ CSV File │  │ Add grade + │  │ Insert to  │  │   │
│  │  │          │  │ Uppercase   │  │ H2 DB      │  │   │
│  │  └──────────┘  └─────────────┘  └────────────┘  │   │
│  │                                                  │   │
│  │  Managed by: TransactionManager (2)              │   │
│  └──────────────────────────────────────────────────┘   │
│                                                         │
│  Tracked by: JobRepository (1)                          │
└─────────────────────────────────────────────────────────┘
```

---

## Project Structure

```
spring-batch-application/
├── pom.xml                                         ← Maven dependencies
└── src/main/
    ├── java/com/example/batch/
    │   ├── SpringBatchApplication.java             ← App entry point (@SpringBootApplication)
    │   ├── config/
    │   │   └── BatchConfig.java                   ← All 7 concepts wired here
    │   ├── model/
    │   │   └── Student.java                       ← Data model (CSV → DB)
    │   └── processor/
    │       └── StudentProcessor.java              ← Business logic (ItemProcessor)
    └── resources/
        ├── application.properties                 ← H2 + batch config
        ├── students.csv                           ← Input data (8 students)
        └── schema.sql                             ← Creates the students table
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
- marks > 80  → `A`
- marks 60–80 → `B`
- marks < 60  → `C`

---

## How to Run

**Prerequisites:** Java 21+, Maven 3.x

```bash
# Clone or open the project, then run:
mvn spring-boot:run
```

You will see logs like:
```
Executing step: [importStudentStep]
Processed: Student{id=1, name=ALICE SMITH, marks=92, grade=A}
Processed: Student{id=2, name=BOB JONES, marks=55, grade=C}
...
Job: [importStudentJob] completed with status: [COMPLETED]
```

---

## View Data in H2 Console

1. Run the app with `mvn spring-boot:run`
2. Open your browser → `http://localhost:8080/h2-console`
3. Use these settings:
   - JDBC URL: `jdbc:h2:mem:batchdb`
   - Username: `sa`
   - Password: _(leave blank)_
4. Click **Connect**, then run:

```sql
-- See your processed students
SELECT * FROM students;

-- See Spring Batch job history (auto-created by JobRepository)
SELECT * FROM BATCH_JOB_EXECUTION;

-- See step-level details (read count, write count, etc.)
SELECT * FROM BATCH_STEP_EXECUTION;
```

---

## Things to Experiment With (Next Steps)

| Experiment | How |
|---|---|
| Skip records | Return `null` in `StudentProcessor` for students with marks < 60 |
| Change chunk size | Change `chunk(3, ...)` to `chunk(1, ...)` or `chunk(8, ...)` and observe commit count |
| Add a second Step | Add `.next(anotherStep)` in `importStudentJob` |
| Read from DB instead | Replace `FlatFileItemReader` with `JdbcCursorItemReader` |
| Write to a file | Replace `JdbcBatchItemWriter` with `FlatFileItemWriter` |

---

## Key Takeaway

> In Spring Batch: **Job → Step → (Reader → Processor → Writer)**
>
> The `JobRepository` remembers everything. The `TransactionManager` keeps data safe.
> The `chunk` size controls how often data is committed to the database.
