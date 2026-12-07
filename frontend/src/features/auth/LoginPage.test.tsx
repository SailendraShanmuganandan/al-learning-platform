import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { Route } from 'react-router-dom';
import { server } from '../../test/server';
import { currentLocation, renderWithProviders } from '../../test/render';
import { makeAdmin, makeApiError, makeAuthResponse, makeStudent, type WireUser } from '../../test/factories';
import LoginPage from './LoginPage';

function respondToLoginWith(user: WireUser) {
  server.use(http.post('/api/auth/login', () => HttpResponse.json(makeAuthResponse(user))));
}

function renderLogin(route = '/login', state?: unknown) {
  return renderWithProviders(<LoginPage />, {
    route: state ? { pathname: route, state } : route,
    path: '/login',
    routes: (
      <>
        <Route path="/dashboard" element={<h1>Student dashboard</h1>} />
        <Route path="/admin" element={<h1>Admin dashboard</h1>} />
        <Route path="/admin/orders" element={<h1>Admin orders</h1>} />
        <Route path="/orders" element={<h1>My orders</h1>} />
        <Route path="/products/:slug" element={<h1>Product page</h1>} />
      </>
    ),
  });
}

async function signIn(user: ReturnType<typeof renderLogin>['user'], email = 'nimal@example.com', password = 'Secret#123') {
  await user.type(screen.getByLabelText('Email'), email);
  await user.type(screen.getByLabelText('Password'), password);
  await user.click(screen.getByRole('button', { name: 'Sign in' }));
}

describe('LoginPage', () => {
  it('validates required fields and email format before calling the API', async () => {
    const loginSpy = vi.fn();
    server.use(http.post('/api/auth/login', loginSpy));
    const { user } = renderLogin();

    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByText('Email is required')).toBeInTheDocument();
    expect(screen.getByText('Password is required')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Email'), 'not-an-email');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByText('Enter a valid email address')).toBeInTheDocument();
    expect(loginSpy).not.toHaveBeenCalled();
  });

  it('shows the backend message on bad credentials and stays on /login', async () => {
    server.use(
      http.post('/api/auth/login', () =>
        HttpResponse.json(makeApiError(401, 'UNAUTHORIZED', 'Invalid email or password'), { status: 401 }),
      ),
    );
    const { user } = renderLogin();

    await signIn(user);

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password');
    expect(currentLocation()).toBe('/login');
    expect(sessionStorage.getItem('al_session_token')).toBeNull();
  });

  it('shows a generic message when the server is down', async () => {
    server.use(http.post('/api/auth/login', () => new HttpResponse('upstream error', { status: 503 })));
    const { user } = renderLogin();

    await signIn(user);

    expect(await screen.findByRole('alert')).toHaveTextContent('An unexpected error occurred');
  });

  it('can toggle password visibility', async () => {
    const { user } = renderLogin();
    const password = screen.getByLabelText('Password');
    expect(password).toHaveAttribute('type', 'password');

    await user.click(screen.getByRole('button', { name: 'Show password' }));
    expect(password).toHaveAttribute('type', 'text');
  });

  it('sends a student to /dashboard and stores the token', async () => {
    respondToLoginWith(makeStudent());
    const { user } = renderLogin();

    await signIn(user);

    expect(await screen.findByRole('heading', { name: 'Student dashboard' })).toBeInTheDocument();
    expect(sessionStorage.getItem('al_session_token')).toBe('test-token');
  });

  it('sends an admin to /admin', async () => {
    respondToLoginWith(makeAdmin());
    const { user } = renderLogin();

    await signIn(user, 'admin@example.com');

    expect(await screen.findByRole('heading', { name: 'Admin dashboard' })).toBeInTheDocument();
  });

  describe('redirect target left over from the previous session', () => {
    it('ignores an /admin target when a student signs in (no "Access Denied" detour)', async () => {
      respondToLoginWith(makeStudent());
      const { user } = renderLogin('/login', { from: { pathname: '/admin/orders' } });

      await signIn(user);

      expect(await screen.findByRole('heading', { name: 'Student dashboard' })).toBeInTheDocument();
    });

    it('ignores a student-area target when an admin signs in', async () => {
      respondToLoginWith(makeAdmin());
      const { user } = renderLogin('/login', { from: { pathname: '/dashboard' } });

      await signIn(user, 'admin@example.com');

      expect(await screen.findByRole('heading', { name: 'Admin dashboard' })).toBeInTheDocument();
    });

    it('returns an admin to the admin page they were sent away from', async () => {
      respondToLoginWith(makeAdmin());
      const { user } = renderLogin('/login', { from: { pathname: '/admin/orders' } });

      await signIn(user, 'admin@example.com');

      expect(await screen.findByRole('heading', { name: 'Admin orders' })).toBeInTheDocument();
    });

    it('returns a student to the protected page they tried to open', async () => {
      respondToLoginWith(makeStudent());
      const { user } = renderLogin('/login', { from: { pathname: '/orders' } });

      await signIn(user);

      expect(await screen.findByRole('heading', { name: 'My orders' })).toBeInTheDocument();
    });
  });

  it('honours ?returnUrl for a student (e.g. "log in to buy")', async () => {
    respondToLoginWith(makeStudent());
    const { user } = renderLogin('/login?returnUrl=/products/data-notes');

    await signIn(user);

    expect(await screen.findByRole('heading', { name: 'Product page' })).toBeInTheDocument();
  });

  it('refuses to redirect to another site via a crafted returnUrl', async () => {
    respondToLoginWith(makeStudent());
    const { user } = renderLogin('/login?returnUrl=//evil.example.com');

    await signIn(user);

    expect(await screen.findByRole('heading', { name: 'Student dashboard' })).toBeInTheDocument();
  });
});
