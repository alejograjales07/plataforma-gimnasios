import { apiGet } from './client';

export type EffectiveStatus = 'PENDING_VERIFICATION' | 'ACTIVE' | 'SCHEDULED' | 'EXPIRED' | 'NONE';

export type CurrentMembership = {
  planName: string;
  startDate: string;
  endDate: string;
  daysLeft: number;
  inGracePeriod: boolean;
  visitsIncluded: number | null;
  visitsRemaining: number | null;
  branchAccess: string;
  branchIds: string[];
  includesGroupClasses: boolean;
};

export type NextMembership = { planName: string; startDate: string; endDate: string };

/** GET /api/v1/me/membership */
export type MyMembership = {
  status: EffectiveStatus;
  today: string;
  current: CurrentMembership | null;
  next: NextMembership | null;
  paidThrough: string | null;
};

export function getMyMembership(): Promise<MyMembership> {
  return apiGet<MyMembership>('/api/v1/me/membership');
}
