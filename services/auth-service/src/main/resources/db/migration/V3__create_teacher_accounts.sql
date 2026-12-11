CREATE TABLE teacher_account (
    teacher_id BIGINT UNSIGNED PRIMARY KEY,
    username VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    password_hash CHAR(60) CHARACTER SET ascii NOT NULL
) ENGINE=InnoDB;
