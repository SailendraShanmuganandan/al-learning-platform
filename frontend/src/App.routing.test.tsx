import { screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from './test/server';
import { renderApp } from './test/render';
import { makeAdmin, makeApiError, makeAuthResponse, makeStudent } from './test/factories';

const TOKEN_KEY = 'al_session_token';

// Importing <App /> pulls in every page; do it once, outside the per-test timeout.
beforeAll(async () => {
  await import('./App');
}, 60_000);

/** The admin dashboard's own data calls; their content is tested elsewhere. */
function stubAdminDashboardData() {
  const down = () => HttpResponse.json(makeApiError(503, 'UNAVAILABLE', 'later'), { status: 503 });
  server.use(
    http.get('/api/admin/dashboard/summary', down),
    http.get('/api/admin/dashboard/revenue', down),
    http.get('/api/admin/dashboard/top-products', down),
  );
}

/** Student dashboard asks for AI study advice; 204 = feature off (StudentAiAdviceController). */
function stubStudentDashboardData() {
  server.use(http.get('/api/me/study-advice', () => new HttpResponse(null, { status: 204 })));
}

const loginHeading = () => screen.findByRole('heading', { name: 'Sign in to your account' });

describe('route guards', () => {
  it('sends a signed-out visitor from a student page to /login', async () => {
    await renderApp('/orders');

    expect(await loginHeading()).toBeInTheDocument();
    expect(window.location.pathname).toBe('/login');
  });

  it('sends a signed-out visitor from an admin page to /login', async () => {
    await renderApp('/admin/orders');

    expect(await loginHeading()).toBeInTheDocument();
  });

  it('treats an expired token (401 from /me) as signed out and removes it', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'expired');
    await renderApp('/orders');

    expect(await loginHeading()).toBeInTheDocument();
    expect(sessionStorage.getItem(TOKEN_KEY)).toBeNull();
  });

  it('blocks a student from /admin routes with Access Denied', async () => {
    await renderApp('/admin/orders', makeStudent());

    expect(await screen.findByRole('heading', { name: 'Access Denied' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Return to Dashboard/ })).toHaveAttribute('href', '/dashboard');
    expect(screen.queryByRole('heading', { name: 'Admin Dashboard' })).not.toBeInTheDocument();
  });

  it('lets an admin into the admin area', async () => {
    stubAdminDashboardData();
    await renderApp('/admin', makeAdmin());

    expect(await screen.findByRole('heading', { name: 'Admin Dashboard' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Access Denied' })).not.toBeInTheDocument();
  });

  it('lets a student into student pages', async () => {
    stubStudentDashboardData();
    await renderApp('/dashboard', makeStudent({ fullName: 'Nimal Perera' }));

    expect(await screen.findByRole('heading', { name: 'Welcome back, Nimal!' })).toBeInTheDocument();
  });

  it('shows the 404 page for unknown URLs', async () => {
    await renderApp('/no-such-page');

    expect(await screen.findByText(/page not found/i)).toBeInTheDocument();
  });
});

describe('switching accounts in one tab', () => {
  async function signOutFromStudentMenu(user: Awaited<ReturnType<typeof renderApp>>['user']) {
    const menuButton = (await screen.findAllByRole('button')).find(b => b.getAttribute('aria-haspopup') === 'true');
    await user.click(menuButton!);
    await user.click(screen.getByRole('menuitem', { name: /Sign out/ }));
  }

  async function signIn(user: Awaited<ReturnType<typeof renderApp>>['user'], email: string) {
    await user.type(await screen.findByLabelText('Email'), email);
    await user.type(screen.getByLabelText('Password'), 'Secret#123');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
  }

  it('student signs out, admin signs in: lands on the admin dashboard, not a student page', async () => {
    stubStudentDashboardData();
    stubAdminDashboardData();
    const { user } = await renderApp('/dashboard', makeStudent({ fullName: 'Nimal Perera' }));
    await screen.findByRole('heading', { name: 'Welcome back, Nimal!' });

    await signOutFromStudentMenu(user);
    await loginHeading();
    expect(sessionStorage.getItem(TOKEN_KEY)).toBeNull();

    server.use(http.post('/api/auth/login', () => HttpResponse.json(makeAuthResponse(makeAdmin()))));
    await signIn(user, 'admin@example.com');

    expect(await screen.findByRole('heading', { name: 'Admin Dashboard' })).toBeInTheDocument();
    expect(window.location.pathname).toBe('/admin');
  });

  it('admin signs out, student signs in: lands on the student dashboard, not "Access Denied"', async () => {
    stubStudentDashboardData();
    stubAdminDashboardData();
    const { user } = await renderApp('/admin', makeAdmin());
    await screen.findByRole('heading', { name: 'Admin Dashboard' });

    const signOut = screen.getAllByRole('button', { name: /Sign out/ })[0];
    await user.click(signOut);
    await loginHeading();

    server.use(
      http.post('/api/auth/login', () => HttpResponse.json(makeAuthResponse(makeStudent({ fullName: 'Nimal Perera' })))),
    );
    await signIn(user, 'nimal@example.com');

    expect(await screen.findByRole('heading', { name: 'Welcome back, Nimal!' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Access Denied' })).not.toBeInTheDocument();
    await waitFor(() => expect(window.location.pathname).toBe('/dashboard'));
  });
});

describe('shell selection (SiteLayout)', () => {
  it('shows public pages in the public shell for guests, with all four policy links in the footer', async () => {
    await renderApp('/privacy');

    const footer = await screen.findByRole('contentinfo');
    for (const [name, href] of [
      ['Terms of Service', '/terms'],
      ['Privacy Policy', '/privacy'],
      ['Returns', '/returns'],
      ['Delivery', '/delivery'],
    ]) {
      expect(within(footer).getByRole('link', { name })).toHaveAttribute('href', href);
    }
  });

  it('shows public pages inside the student shell for a signed-in student, still linking every policy', async () => {
    await renderApp('/terms', makeStudent());

    await waitFor(() => expect(screen.getByRole('link', { name: 'Returns & Refunds' })).toBeInTheDocument());
    expect(screen.getByRole('link', { name: 'Delivery & Shipping' })).toHaveAttribute('href', '/delivery');
    expect(screen.getByRole('link', { name: 'Terms of Service' })).toHaveAttribute('href', '/terms');
    expect(screen.getByRole('link', { name: 'Privacy Policy' })).toHaveAttribute('href', '/privacy');
  });
});
