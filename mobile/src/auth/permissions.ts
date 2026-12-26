import type { CurrentUser } from '@/api/auth';

/** Permisos que la app usa para mostrar u ocultar botones. El backend los vuelve a exigir. */
export const Permissions = {
  NEWS_PUBLISH: 'news.publish',
} as const;

export function hasPermission(user: CurrentUser | null, permission: string): boolean {
  return user !== null && user.permissions.includes(permission);
}
