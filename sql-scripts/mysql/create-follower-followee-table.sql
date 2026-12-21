use `twitter`;

CREATE TABLE IF NOT EXISTS `connections` (
    connection_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    follower_id BIGINT NOT NULL,
    followee_id BIGINT NOT NULL,

    UNIQUE (follower_id, followee_id),

    CHECK (follower_id <> followee_id),
    INDEX `idx_connections_followee_id` (`followee_id`),

    CONSTRAINT `fk_connection_follower`
        FOREIGN KEY (`follower_id`) REFERENCES `users` (`user_id`)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT `fk_connection_followee`
        FOREIGN KEY (`followee_id`) REFERENCES `users` (`user_id`)
        ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE TABLE IF NOT EXISTS `blocked_users` (
    blocker_id BIGINT NOT NULL,
    blocked_id BIGINT NOT NULL,
    blocked_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (blocker_id, blocked_id)
);