import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../test/server';
import { loginAs } from '../test/render';
import { makeApiError, makeAuthResponse, makeStudent } from '../test/factories';
import { AuthProvider } from './AuthContext';
import { useAuth } from './useAuth';

const TOKEN_KEY = 'al_session_token';

function Probe() {
  const { user, isAuthenticated, isLoading, login, logout } = useAuth();
  if (isLoading) return <p>loading session</p>;
  return (
    <div>
      <p>{isAuthenticated ? `signed in as ${user?.email} (${user?.role})` : 'signed out'}</p>
      <button onClick={() => login({ email: 'nimal@example.com', password: 'Secret#123' }).catch(() => {})}>
        log in
      </button>
      <button onClick={logout}>log out</button>
    </div>
  );
}

const renderProbe = () =>
  render(
    <AuthProvider>
      <Probe />
    </AuthProvider>,
  );

describe('AuthContext', () => {
  it('starts signed out when there is no stored token', async () => {
    renderProbe();
    expect(await screen.findByText('signed out')).toBeInTheDocument();
  });

  it('restores a session from a stored token via /api/auth/me', async () => {
    loginAs(makeStudent({ email: 'restored@example.com' }));
    renderProbe();

    expect(screen.getByText('loading session')).toBeInTheDocument();
    expect(await screen.findByText('signed in as restored@example.com (STUDENT)')).toBeInTheDocument();
  });

  it('drops an expired/invalid token (401 from /me) and signs out', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'expired-token');
    renderProbe();

    expect(await screen.findByText('signed out')).toBeInTheDocument();
    expect(sessionStorage.getItem(TOKEN_KEY)).toBeNull();
  });

  it('stores the token on login and clears all state on logout', async () => {
    const user = userEvent.setup();
    server.use(http.post('/api/auth/login', () => HttpResponse.json(makeAuthResponse(makeStudent(), 'fresh-token'))));
    renderProbe();
    await screen.findByText('signed out');

    await user.click(screen.getByRole('button', { name: 'log in' }));
    expect(await screen.findByText('signed in as nimal@example.com (STUDENT)')).toBeInTheDocument();
    expect(sessionStorage.getItem(TOKEN_KEY)).toBe('fresh-token');

    await user.click(screen.getByRole('button', { name: 'log out' }));
    expect(screen.getByText('signed out')).toBeInTheDocument();
    expect(sessionStorage.getItem(TOKEN_KEY)).toBeNull();
  });

  it('does not store anything when login fails', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('/api/auth/login', () =>
        HttpResponse.json(makeApiError(401, 'UNAUTHORIZED', 'Invalid email or password'), { status: 401 }),
      ),
    );
    renderProbe();
    await screen.findByText('signed out');

    await user.click(screen.getByRole('button', { name: 'log in' }));

    await waitFor(() => expect(screen.getByText('signed out')).toBeInTheDocument());
    expect(sessionStorage.getItem(TOKEN_KEY)).toBeNull();
  });

  it('throws a helpful error when useAuth is used outside the provider', () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    expect(() => render(<Probe />)).toThrow('useAuth must be used inside <AuthProvider>');
  });
});
