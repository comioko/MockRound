CREATE TABLE interview (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    direction VARCHAR(48) NOT NULL,
    difficulty VARCHAR(12) NOT NULL,
    follow_limit INT NOT NULL,
    stage VARCHAR(16) NOT NULL,
    round_id CHAR(36) NOT NULL,
    position_no INT NOT NULL DEFAULT 0,
    plan JSON NOT NULL,
    background JSON NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    finished_at DATETIME,
    INDEX interview_user (user_id, id),
    FOREIGN KEY (user_id) REFERENCES account(id)
);

CREATE TABLE project_profile (
    user_id BIGINT PRIMARY KEY,
    title VARCHAR(80) NOT NULL,
    content TEXT NOT NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES account(id)
);

ALTER TABLE learning_state
    ADD FOREIGN KEY (origin_interview) REFERENCES interview(id) ON DELETE SET NULL;
ALTER TABLE practice_attempt
    ADD FOREIGN KEY (origin_interview) REFERENCES interview(id) ON DELETE SET NULL;
