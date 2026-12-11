CREATE TABLE admin_account (
  id TINYINT UNSIGNED NOT NULL PRIMARY KEY,
  username VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  password_hash CHAR(60) CHARACTER SET ascii NOT NULL,
  CONSTRAINT chk_single_admin_account CHECK (id = 1)
) ENGINE=InnoDB;
