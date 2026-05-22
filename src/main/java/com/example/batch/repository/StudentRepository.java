package com.example.batch.repository;

import com.example.batch.model.Student;
import org.springframework.data.jpa.repository.JpaRepository;

// JpaRepository gives you save(), findAll(), findById(), delete() etc. for free
public interface StudentRepository extends JpaRepository<Student, Integer> {
}
