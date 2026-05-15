package com.example.batch.processor;

import com.example.batch.model.Student;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.item.ItemProcessor;

/**
 * STEP 4 — ItemProcessor
 *
 * Receives each Student read from CSV, applies business logic,
 * and returns the modified Student to be written to DB.
 *
 * Return null to SKIP a record (it won't be written).
 */
public class StudentProcessor implements ItemProcessor<Student, Student> {

    private static final Logger log = LoggerFactory.getLogger(StudentProcessor.class);

    @Override
    public Student process(Student student) {

        // Business logic: assign grade based on age
        String grade = switch (student.getAge() / 5) {
            case 3  -> "A";   // age 15-19
            case 4  -> "B";   // age 20-24
            default -> "C";   // age 25+
        };

        student.setGrade(grade);
        student.setFirstName(student.getFirstName().toUpperCase());   // normalize name
        student.setLastName(student.getLastName().toUpperCase());

        log.info("Processed: {}", student);
        return student; // returning null here would skip this record
    }
}
