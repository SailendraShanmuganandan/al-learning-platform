import { http, HttpResponse } from 'msw';
import { makeAiStatus, makeApiError, makeCartWire, makePage } from './factories';

/** Requests that reached the catch-all handler during the current test. */
export const unhandledRequests: string[] = [];

/**
 * Baseline handlers: only background calls that layouts/providers make on
 * every page. Tests add what they need with `server.use(...)` (which takes
 * precedence over these).
 */
export const defaultHandlers = [
  // No session unless a test logs in (see loginAs in render.tsx).
  http.get('/api/auth/me', () =>
    HttpResponse.json(makeApiError(401, 'UNAUTHORIZED', 'Authentication required'), { status: 401 }),
  ),

  // CartProvider loads the cart for students.
  http.get('/api/cart', () => HttpResponse.json(makeCartWire())),

  // AI features are off unless a test turns them on.
  http.get('/api/ai/status', () => HttpResponse.json(makeAiStatus(false))),

  // AdminLayout badge counts.
  http.get('/api/admin/payments/needs-review-count', () => HttpResponse.json({ count: 0 })),
  http.get('/api/admin/class-registrations/pending-count', () => HttpResponse.json({ count: 0 })),
  http.get('/api/admin/contact-messages/unread-count', () => HttpResponse.json({ unreadCount: 0 })),
  http.get('/api/admin/question-reports', () => HttpResponse.json(makePage([]))),
  http.get('/api/admin/questions', () => HttpResponse.json(makePage([]))),

  // Anything else is a missing mock: record it and fail the test (see setup.ts).
  // Never let a test reach a real server.
  http.all('*', ({ request }) => {
    const url = new URL(request.url);
    unhandledRequests.push(`${request.method} ${url.pathname}${url.search}`);
    return HttpResponse.json(makeApiError(501, 'NO_MOCK', `No MSW handler for ${url.pathname}`), { status: 501 });
  }),
];
