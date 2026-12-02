import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { getCurrentUser, loginUser, type AuthResponse, type LoginPayload, type UserResponse } from '../api/authApi';
import { AuthContext, type AuthContextValue, type AuthState } from './useAuth';

const SESSION_TOKEN_KEY = 'al_session_token';

// ---------------------------------------------------------------------------
// Provider
// ---------------------------------------------------------------------------

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [state, setState] = useState<AuthState>({
    user: null,
    token: null,
    isLoading: true, // starts true: we check for an existing session on mount
  });

  // On mount: if a token exists in sessionStorage, verify it with /me
  useEffect(() => {
    const stored = sessionStorage.getItem(SESSION_TOKEN_KEY);
    if (!stored) {
      setState(s => ({ ...s, isLoading: false }));
      return;
    }

    getCurrentUser(stored)
      .then(user => {
        setState({ user, token: stored, isLoading: false });
      })
      .catch(() => {
        sessionStorage.removeItem(SESSION_TOKEN_KEY);
        setState({ user: null, token: null, isLoading: false });
      });
  }, []);

  const login = useCallback(async (payload: LoginPayload) => {
    const response: AuthResponse = await loginUser(payload);
    sessionStorage.setItem(SESSION_TOKEN_KEY, response.token);
    setState({ user: response.user, token: response.token, isLoading: false });
  }, []);

  const logout = useCallback(() => {
    sessionStorage.removeItem(SESSION_TOKEN_KEY);
    setState({ user: null, token: null, isLoading: false });
  }, []);

  const updateUser = useCallback((user: UserResponse) => {
    setState(s => ({ ...s, user }));
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      ...state,
      login,
      logout,
      updateUser,
      isAuthenticated: state.user !== null && state.token !== null,
    }),
    [state, login, logout, updateUser],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

