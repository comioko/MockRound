CREATE TABLE topic (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(48) NOT NULL UNIQUE,
    directions VARCHAR(300) NOT NULL,
    summary VARCHAR(200) NOT NULL
);
INSERT INTO topic (name, directions, summary) VALUES
('Java 集合','Java 后端','Map 的键、覆盖与查找'),
('MySQL 索引','Java 后端,数据库开发','联合索引、排序和写入成本'),
('计算机网络','Java 后端,前端开发,软件测试','TCP 连接与 HTTP 请求语义'),
('Java 并发','Java 后端','线程安全与并发控制'),
('Spring','Java 后端','依赖注入与事务管理'),
('Redis','Java 后端,数据库开发','缓存策略与过期机制'),
('软件测试','Java 后端,软件测试','边界值与等价类');

CREATE TABLE material (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    family CHAR(36) NOT NULL,
    revision INT NOT NULL,
    topic_id BIGINT NOT NULL,
    title VARCHAR(180) NOT NULL,
    url VARCHAR(1000) NOT NULL,
    notes VARCHAR(300) NOT NULL,
    content MEDIUMTEXT NOT NULL,
    state VARCHAR(16) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY material_revision (family, revision),
    INDEX search_material (topic_id, state),
    FOREIGN KEY (topic_id) REFERENCES topic(id)
);

CREATE TABLE question (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    family CHAR(36) NOT NULL,
    revision INT NOT NULL,
    topic_id BIGINT NOT NULL,
    concept VARCHAR(80) NOT NULL,
    difficulty VARCHAR(12) NOT NULL,
    kind VARCHAR(24) NOT NULL,
    prompt TEXT NOT NULL,
    body JSON NOT NULL,
    state VARCHAR(16) NOT NULL,
    review_note VARCHAR(500) NOT NULL DEFAULT '',
    invalid_items JSON,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY question_revision (family, revision),
    INDEX question_catalog (state, topic_id, difficulty),
    FOREIGN KEY (topic_id) REFERENCES topic(id)
);
CREATE TABLE question_material (
    question_id BIGINT NOT NULL,
    material_id BIGINT NOT NULL,
    PRIMARY KEY (question_id, material_id),
    FOREIGN KEY (question_id) REFERENCES question(id),
    FOREIGN KEY (material_id) REFERENCES material(id)
);

CREATE TABLE seed_log (
    name VARCHAR(64) PRIMARY KEY,
    loaded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE activity_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    task VARCHAR(36) NOT NULL,
    outcome VARCHAR(48) NOT NULL,
    elapsed_ms BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE feedback (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    question_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    message VARCHAR(1000) NOT NULL,
    reply VARCHAR(500) NOT NULL DEFAULT '',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (question_id) REFERENCES question(id),
    FOREIGN KEY (user_id) REFERENCES account(id)
);
