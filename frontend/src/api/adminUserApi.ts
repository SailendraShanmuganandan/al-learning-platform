import { apiFetch } from './authApi';
import type { PageResponse } from './classApi';

export type UserRole = 'STUDENT' | 'ADMIN';
export type AccountStatus = 'ACTIVE' | 'SUSPENDED' | 'DELETED';

export interface AdminUserSummary {
  userId: number;
  fullName: string;
  email: string;
  phone: string | null;
  role: UserRole;
  accountStatus: AccountStatus;
  emailVerified: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface AdminUserDetail {
  userId: number;
  fullName: string;
  email: string;
  phone: string | null;
  role: UserRole;
  accountStatus: AccountStatus;
  emailVerified: boolean;
  createdAt: string;
  updatedAt: string;
  orderCount: number;
  classRegistrationCount: number;
  lastLearningActivityAt: string | null;
  lastLearningActivityType: string | null;
}

export interface GetAdminUsersParams {
  search?: string;
  role?: UserRole | '';
  status?: AccountStatus | '';
  emailVerified?: boolean | '';
  page?: number;
  size?: number;
  sort?: string;
}

export async function getAdminUsers(params: GetAdminUsersParams = {}): Promise<PageResponse<AdminUserSummary>> {
  const query = new URLSearchParams();
  if (params.search?.trim()) query.set('search', params.search.trim());
  if (params.role) query.set('role', params.role);
  if (params.status) query.set('status', params.status);
  if (typeof params.emailVerified === 'boolean') query.set('emailVerified', String(params.emailVerified));
  if (typeof params.page === 'number') query.set('page', String(params.page));
  if (typeof params.size === 'number') query.set('size', String(params.size));
  if (params.sort) query.set('sort', params.sort);

  const qs = query.toString();
  return apiFetch<PageResponse<AdminUserSummary>>(`/api/admin/users${qs ? `?${qs}` : ''}`);
}

export async function getAdminUser(id: number): Promise<AdminUserDetail> {
  return apiFetch<AdminUserDetail>(`/api/admin/users/${id}`);
}

export async function updateAdminUserStatus(id: number, status: 'ACTIVE' | 'SUSPENDED'): Promise<AdminUserDetail> {
  return apiFetch<AdminUserDetail>(`/api/admin/users/${id}/status`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ status }),
  });
}

export async function updateAdminUserRole(id: number, role: 'STUDENT' | 'ADMIN'): Promise<AdminUserDetail> {
  return apiFetch<AdminUserDetail>(`/api/admin/users/${id}/role`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ role }),
  });
}
