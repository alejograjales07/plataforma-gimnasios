/** Claves de las consultas en un solo lugar (para refrescar y borrar datos con precision). */
export const queryKeys = {
  membership: ['membership'] as const,
  unreadCount: ['notifications', 'unread-count'] as const,
  news: ['news'] as const,
  newsComments: (newsId: string) => ['news', newsId, 'comments'] as const,
  branches: ['branches'] as const,
};
