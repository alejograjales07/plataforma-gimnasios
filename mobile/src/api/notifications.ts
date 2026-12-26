import { apiGet } from './client';

export async function getUnreadCount(): Promise<number> {
  const result = await apiGet<{ unread: number }>('/api/v1/me/notifications/unread-count');
  return result.unread;
}
