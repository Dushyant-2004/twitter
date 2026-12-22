import { toast } from "react-toastify";
import Stomp from "stompjs";
import type { Client, Message, Subscription } from "stompjs";
import type { NotificationEntity } from "@/types/Notifications/NotificationEntity";
import { getUserByUserId } from "@/api/service/UserService";
import { queryClient } from "@/main";
import { SPRING_BOOT_LOCALHOST } from "@/constants/MiscConstants";

let socketClient: Client | null = null;
let notificationSubscription: Subscription | null = null;

function closeRawSocket(client: Client) {
  const ws = client.ws;
  if (!ws) return;

  ws.onopen = null;
  ws.onmessage = null;
  ws.onclose = null;
  ws.onerror = null;

  if (ws.readyState === WebSocket.CONNECTING || ws.readyState === WebSocket.OPEN) {
    ws.close();
  }
}

export function connectSocket(onConnected?: (client: Client) => void) {
  if (socketClient) {
    disconnectSocket();
  }

  const wsUrl = SPRING_BOOT_LOCALHOST.replace(/^http/, 'ws') + '/ws';
  const socket = new WebSocket(wsUrl);
  const client = Stomp.over(socket);
  socketClient = client;

  client.connect({},
    () => {
      if (socketClient !== client) return;
      console.log("Connected to WebSocket");
      if (onConnected) onConnected(client);
    },
    (error) => {
      if (socketClient === client) {
        socketClient = null;
      }
      console.error("WebSocket connection error:", error);
    }
  );
}

export function disconnectSocket() {
  const client = socketClient;
  socketClient = null;
  notificationSubscription = null;
  if (!client) return;

  const ws = client.ws;
  if (client.connected && ws && ws.readyState === WebSocket.OPEN) {
    try {
      client.disconnect(() => {
        console.log("WebSocket disconnected");
      });
    } catch (error) {
      console.error("Error disconnecting WebSocket:", error);
      closeRawSocket(client);
    }
  } else {
    closeRawSocket(client);
  }
}

export function getSocketClient() {
  return socketClient;
}

export function subscribeToNotifications(userId: number, client: Client | null = socketClient) {
  if (!client || !client.connected || client.ws.readyState !== WebSocket.OPEN) return;

  if (notificationSubscription) {
    try {
      notificationSubscription.unsubscribe();
    } catch (error) {
      console.error("Error removing previous notification subscription:", error);
    }
    notificationSubscription = null;
  }

  notificationSubscription = client.subscribe(`/user/notification`, async (message: Message) => {
    try {
      const parsedBody: NotificationEntity = JSON.parse(message.body);
      const triggeredByUser = await getUserByUserId(parsedBody.triggeredByUserId);

      if (parsedBody.notificationType === "LIKE"){
        toast(`${triggeredByUser.data.name} liked your post.`);
      }
      else if (parsedBody.notificationType === "FOLLOW") {
        toast(`${triggeredByUser.data.name} follows you now!`);
      }
      else if (parsedBody.notificationType === "QUOTE") {
        toast(`${triggeredByUser.data.name} quote retweeted for post!`);
      }
      else if (parsedBody.notificationType === "REPLY") {
        toast(`${triggeredByUser.data.name} replied to your post.`);
      }
      else {
        toast(`${triggeredByUser.data.name} mentioned you in a post.`);        
      }
      
      queryClient.invalidateQueries({
        queryKey: ["user-notifications", userId]
      });
      queryClient.invalidateQueries({
        queryKey: ["user-unread-notifications-count", userId]
      });
    } catch (e) {
      console.error("Error parsing message body:", e);
    }
  });
}

export default subscribeToNotifications;
