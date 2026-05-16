package com.example.batch.model;

// Single model used for both CSV reading and DB writing
public class Student {

    private int id;
    private String firstName;
    private String lastName;
    private String email;
    private int marks;
    private String grade; // Set by ItemProcessor, not in CSV

    public Student() {}

    public Student(int id, String firstName, String lastName, String email, int marks, String grade) {
        this.id = id;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.marks = marks;
        this.grade = grade;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }

    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public int getMarks() { return marks; }
    public void setMarks(int marks) { this.marks = marks; }

    public String getGrade() { return grade; }
    public void setGrade(String grade) { this.grade = grade; }

    @Override
    public String toString() {
        return "Student{id=" + id + ", name=" + firstName + " " + lastName +
               ", marks=" + marks + ", grade=" + grade + "}";
    }
}
