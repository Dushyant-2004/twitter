-- Run while connected to the `twitter` database.

-- Prune policy:
--   keep all UNREAD notifications and at most 20 READ notifications per user;
--   when the total exceeds (unread + 20), delete the oldest READ notifications.

CREATE OR REPLACE FUNCTION prune_notifications_after_insert()
RETURNS TRIGGER AS $$
DECLARE
    v_unread_count INT;
    v_total_count INT;
    v_excess_count INT;
BEGIN
    -- Count unread for this user
    SELECT COUNT(*) INTO v_unread_count
    FROM notifications
    WHERE notified_user_id = NEW.notified_user_id
      AND notification_status = 'UNREAD';

    -- Count total for this user
    SELECT COUNT(*) INTO v_total_count
    FROM notifications
    WHERE notified_user_id = NEW.notified_user_id;

    -- If more than allowed total, delete oldest read ones
    IF v_total_count > (v_unread_count + 20) THEN
        v_excess_count := v_total_count - (v_unread_count + 20);

        DELETE FROM notifications
        WHERE notification_id IN (
            SELECT notification_id
            FROM notifications
            WHERE notified_user_id = NEW.notified_user_id
              AND notification_status = 'READ'
            ORDER BY notification_time ASC
            LIMIT v_excess_count
        );
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS prune_notifications_after_insert ON notifications;

CREATE TRIGGER prune_notifications_after_insert
AFTER INSERT ON notifications
FOR EACH ROW
EXECUTE FUNCTION prune_notifications_after_insert();
