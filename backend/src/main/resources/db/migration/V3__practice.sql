CREATE TABLE learning_state (
    user_id BIGINT NOT NULL,
    family CHAR(36) NOT NULL,
    favorite BOOLEAN NOT NULL DEFAULT FALSE,
    review BOOLEAN NOT NULL DEFAULT FALSE,
    mastery VARCHAR(12) NOT NULL DEFAULT '',
    origin_interview BIGINT,
    PRIMARY KEY (user_id, family),
    FOREIGN KEY (user_id) REFERENCES account(id)
);

CREATE TABLE practice_attempt (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    request_id CHAR(36) NOT NULL,
    mode VARCHAR(8) NOT NULL,
    answer TEXT NOT NULL,
    used_hint BOOLEAN NOT NULL DEFAULT FALSE,
    self_rating VARCHAR(12) NOT NULL DEFAULT '',
    assessment JSON,
    origin_interview BIGINT,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY submission (user_id, request_id),
    INDEX attempt_history (user_id, question_id, id),
    FOREIGN KEY (question_id) REFERENCES question(id),
    FOREIGN KEY (user_id) REFERENCES account(id)
);
