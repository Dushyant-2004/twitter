import { queryClient } from "@/main";
import { markNotificationAsRead } from "@/api/service/NotificationService";
import type { NotificationEntity } from "@/types/Notifications/NotificationEntity";

const readsInFlight = new Set<number>();

// Marks one notification as read and updates the cached list and sidebar count
// immediately, so the UI does not depend on a follow-up refetch to refresh.
export async function markNotificationReadAndUpdateCaches(
    notification: NotificationEntity,
    userId: number
) {
    if (notification.notificationStatus !== "UNREAD") return;
    if (readsInFlight.has(notification.notificationId)) return;
    readsInFlight.add(notification.notificationId);

    queryClient.setQueryData<NotificationEntity[]>(["user-notifications", userId], oldData =>
        oldData
            ? oldData.map(item =>
                item.notificationId === notification.notificationId
                    ? { ...item, notificationStatus: "READ" }
                    : item
            )
            : oldData
    );

    queryClient.setQueryData<number>(["user-unread-notifications-count", userId], oldCount =>
        typeof oldCount === "number" ? Math.max(0, oldCount - 1) : oldCount
    );

    try {
        await markNotificationAsRead(notification.notificationId);
    } catch (error) {
        console.error("Failed to mark notification as read:", error);
    } finally {
        readsInFlight.delete(notification.notificationId);
    }

    await queryClient.invalidateQueries({ queryKey: ["user-notifications", userId] });
    await queryClient.invalidateQueries({ queryKey: ["user-unread-notifications-count", userId] });
}
