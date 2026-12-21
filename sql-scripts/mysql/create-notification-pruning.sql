USE `twitter`;

-- MySQL does not allow a trigger to modify the table that fired it
-- (ERROR 1442: Can't update table 'notifications' in stored function/trigger ...).
-- The original AFTER INSERT trigger therefore cannot delete rows from `notifications`.
-- Retention is implemented as a stored procedure invoked by the MySQL Event Scheduler.
--
-- Prune policy (same as originally intended):
--   keep all UNREAD notifications and at most 20 READ notifications per user;
--   when the total exceeds (unread + 20), delete the oldest READ notifications.
--
-- The Event Scheduler must be enabled for pruning to run automatically, e.g.:
--   SET GLOBAL event_scheduler = ON;
-- (or start mysqld with --event-scheduler=ON).

DROP EVENT IF EXISTS `prune_notifications_event`;
DROP PROCEDURE IF EXISTS `prune_notifications`;

DELIMITER //

CREATE PROCEDURE `prune_notifications`()
BEGIN
    DECLARE done INT DEFAULT FALSE;
    DECLARE v_user_id BIGINT;
    DECLARE v_unread_count INT;
    DECLARE v_total_count INT;
    DECLARE v_excess_count INT;
    DECLARE user_cursor CURSOR FOR
        SELECT notified_user_id
        FROM notifications
        GROUP BY notified_user_id;

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = TRUE;

    OPEN user_cursor;

    read_loop: LOOP
        FETCH user_cursor INTO v_user_id;
        IF done THEN
            LEAVE read_loop;
        END IF;

        SELECT COUNT(*) INTO v_unread_count
        FROM notifications
        WHERE notified_user_id = v_user_id
          AND notification_status = 'UNREAD';

        SELECT COUNT(*) INTO v_total_count
        FROM notifications
        WHERE notified_user_id = v_user_id;

        IF v_total_count > (v_unread_count + 20) THEN
            SET v_excess_count = v_total_count - (v_unread_count + 20);

            DELETE FROM notifications
            WHERE notification_id IN (
                SELECT notification_id
                FROM (
                    SELECT notification_id
                    FROM notifications
                    WHERE notified_user_id = v_user_id
                      AND notification_status = 'READ'
                    ORDER BY notification_time ASC
                    LIMIT v_excess_count
                ) AS sub
            );
        END IF;
    END LOOP;

    CLOSE user_cursor;
END //

DELIMITER ;

CREATE EVENT IF NOT EXISTS `prune_notifications_event`
ON SCHEDULE EVERY 1 HOUR
DO CALL `prune_notifications`();
