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

        // Grade logic based on marks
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

        log.info("Processed: {}", student);
        return student;
    }
}
