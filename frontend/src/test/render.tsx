import type { ReactElement, ReactNode } from 'react';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import { AuthProvider } from '../contexts/AuthContext';
import { CartProvider } from '../contexts/CartContext';
import { server } from './server';
import { makeApiError, type WireUser } from './factories';

export const TEST_TOKEN = 'test-token';
const SESSION_TOKEN_KEY = 'al_session_token';

/**
 * Starts a session the same way the app restores one: a token in
 * sessionStorage that GET /api/auth/me accepts. The real AuthProvider runs.
 */
export function loginAs(user: WireUser, token = TEST_TOKEN) {
  sessionStorage.setItem(SESSION_TOKEN_KEY, token);
  server.use(
    http.get('/api/auth/me', ({ request }) =>
      request.headers.get('Authorization') === `Bearer ${token}`
        ? HttpResponse.json(user)
        : HttpResponse.json(makeApiError(401, 'UNAUTHORIZED', 'Invalid token'), { status: 401 }),
    ),
  );
}

/** Renders the current router location so tests can assert navigation. */
export function LocationDisplay() {
  const location = useLocation();
  return <div data-testid="location">{location.pathname + location.search}</div>;
}

export function currentLocation() {
  return screen.getByTestId('location').textContent;
}

interface RenderOptions {
  /** Initial URL, e.g. '/orders/42?payment=return', or an entry with router state. */
  route?: string | { pathname: string; search?: string; state?: unknown };
  /** Route pattern for `ui`, so useParams works, e.g. '/orders/:orderId'. */
  path?: string;
  /** Log this user in before rendering. */
  user?: WireUser | null;
  /** Extra routes (e.g. redirect targets) rendered alongside `ui`. */
  routes?: ReactNode;
  /** Pass when the test uses fake timers. */
  advanceTimers?: (ms: number) => unknown;
}

/**
 * Renders `ui` inside the providers the app really uses: Router, AuthProvider
 * and CartProvider. There is no data-fetching library to wrap.
 */
export function renderWithProviders(ui: ReactElement, options: RenderOptions = {}) {
  const { route = '/', path = '*', user = null, routes, advanceTimers } = options;
  if (user) loginAs(user);

  const userEvents = userEvent.setup(advanceTimers ? { advanceTimers } : {});
  const result = render(
    <MemoryRouter initialEntries={[route]}>
      <AuthProvider>
        <CartProvider>
          <Routes>
            <Route path={path} element={ui} />
            {routes}
          </Routes>
          <LocationDisplay />
        </CartProvider>
      </AuthProvider>
    </MemoryRouter>,
  );
  return { user: userEvents, ...result };
}

/** Render the whole <App /> at a URL (it owns its BrowserRouter). */
export async function renderApp(route: string, user: WireUser | null = null) {
  if (user) loginAs(user);
  window.history.pushState({}, '', route);
  const { default: App } = await import('../App');
  const userEvents = userEvent.setup();
  const result = render(<App />);
  return { user: userEvents, ...result };
}
