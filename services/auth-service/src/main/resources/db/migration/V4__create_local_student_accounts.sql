CREATE TABLE local_student_invitation (
    student_id BIGINT UNSIGNED NOT NULL,
    student_no VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    code_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    PRIMARY KEY (student_id),
    UNIQUE KEY uk_local_invitation_student_no (student_no),
    UNIQUE KEY uk_local_invitation_code (code_hash)
) ENGINE=InnoDB;

CREATE TABLE local_student_account (
    student_id BIGINT UNSIGNED NOT NULL,
    username VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    password_hash VARCHAR(72) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (student_id),
    UNIQUE KEY uk_local_student_username (username),
    CONSTRAINT fk_local_account_invitation FOREIGN KEY (student_id)
        REFERENCES local_student_invitation (student_id)
) ENGINE=InnoDB;
