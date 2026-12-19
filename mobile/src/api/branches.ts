import { apiGet } from './client';

/** Sede publica (GET /api/v1/branches). */
export type Branch = {
  id: string;
  name: string;
  slug: string;
  address: string | null;
  city: string | null;
  phone: string | null;
};

export function listBranches(): Promise<Branch[]> {
  return apiGet<Branch[]>('/api/v1/branches', { auth: false });
}
