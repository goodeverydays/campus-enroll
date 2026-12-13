CREATE TABLE enrollment_outbox (
  request_id CHAR(36) PRIMARY KEY,
  candidate JSON NOT NULL,
  target_id BIGINT UNSIGNED NULL,
  target_source CHAR(36) NULL,
  prepared BOOLEAN NOT NULL DEFAULT FALSE,
  attempts INT UNSIGNED NOT NULL DEFAULT 0,
  next_attempt DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  confirmed_at DATETIME(3) NULL,
  last_error VARCHAR(100) NULL,
  INDEX due (confirmed_at, next_attempt),
  FOREIGN KEY (request_id) REFERENCES enrollment_request(request_id) ON DELETE CASCADE
) ENGINE=InnoDB;
