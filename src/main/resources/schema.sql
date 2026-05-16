-- This table stores the processed student data written by ItemWriter
CREATE TABLE IF NOT EXISTS students (
    id          INT PRIMARY KEY,
    first_name  VARCHAR(50),
    last_name   VARCHAR(50),
    email       VARCHAR(100),
    marks       INT,
    grade       VARCHAR(5)   -- Added by ItemProcessor based on marks
);
