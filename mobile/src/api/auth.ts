import * as Device from 'expo-device';

import type { TokenResponse } from '@/auth/session';

import { apiGet, apiPost } from './client';

export type DocumentType = 'CC' | 'CE' | 'PA' | 'PPT';

export type RegisterData = {
  email: string;
  password: string;
  firstNames: string;
  lastNames: string;
  documentType: DocumentType;
  documentNumber: string;
  birthDate: string;
  phone: string | null;
  alias: string;
  acceptedPolicyVersion: string;
};

/** GET /api/v1/me */
export type CurrentUser = {
  id: string;
  email: string;
  alias: string | null;
  roles: string[];
  permissions: string[];
};

type MessageResponse = { message: string };

export function login(email: string, password: string): Promise<TokenResponse> {
  // El nombre del dispositivo aparece en "mis sesiones" (por ejemplo "iPhone 15").
  const deviceName = (Device.modelName ?? 'Celular').slice(0, 100);
  return apiPost<TokenResponse>('/api/v1/auth/login', { email, password, deviceName }, { auth: false });
}

export function register(data: RegisterData): Promise<MessageResponse> {
  return apiPost<MessageResponse>('/api/v1/auth/register', data, { auth: false });
}

export function verifyEmail(token: string): Promise<MessageResponse> {
  return apiPost<MessageResponse>('/api/v1/auth/verify-email', { token }, { auth: false });
}

export function resendVerification(email: string): Promise<MessageResponse> {
  return apiPost<MessageResponse>('/api/v1/auth/resend-verification', { email }, { auth: false });
}

export function forgotPassword(email: string): Promise<MessageResponse> {
  return apiPost<MessageResponse>('/api/v1/auth/password/forgot', { email }, { auth: false });
}

export function resetPassword(token: string, newPassword: string): Promise<MessageResponse> {
  return apiPost<MessageResponse>('/api/v1/auth/password/reset', { token, newPassword }, { auth: false });
}

export function logout(): Promise<void> {
  return apiPost<void>('/api/v1/auth/logout');
}

export function getMe(): Promise<CurrentUser> {
  return apiGet<CurrentUser>('/api/v1/me');
}
