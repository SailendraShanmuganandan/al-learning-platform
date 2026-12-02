import { createContext, useContext } from 'react';
import type { LoginPayload, UserResponse } from '../api/authApi';

export interface AuthState {
  user: UserResponse | null;
  token: string | null;
  isLoading: boolean;
}

export interface AuthContextValue extends AuthState {
  login: (payload: LoginPayload) => Promise<void>;
  logout: () => void;
  updateUser: (user: UserResponse) => void;
  isAuthenticated: boolean;
}

/** Provided by <AuthProvider> (AuthContext.tsx). */
export const AuthContext = createContext<AuthContextValue | null>(null);

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used inside <AuthProvider>');
  }
  return ctx;
}
