import { http, HttpResponse } from 'msw';
import { server } from '../test/server';
import { makeApiError, makeAuthResponse } from '../test/factories';
import { apiFetch, loginUser, registerUser } from './authApi';

const TOKEN_KEY = 'al_session_token';

describe('apiFetch', () => {
  it('attaches the stored JWT as a Bearer token', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'abc.def.ghi');
    let auth: string | null = null;
    server.use(
      http.get('/api/orders', ({ request }) => {
        auth = request.headers.get('Authorization');
        return HttpResponse.json([]);
      }),
    );

    await apiFetch('/api/orders');

    expect(auth).toBe('Bearer abc.def.ghi');
  });

  it('sends no Authorization header when there is no session', async () => {
    let hasAuth = true;
    server.use(
      http.get('/api/products', ({ request }) => {
        hasAuth = request.headers.has('Authorization');
        return HttpResponse.json([]);
      }),
    );

    await apiFetch('/api/products');

    expect(hasAuth).toBe(false);
  });

  it('sends JSON by default but lets the browser set the multipart boundary for FormData', async () => {
    const contentTypes: (string | null)[] = [];
    server.use(
      http.post('/api/upload', ({ request }) => {
        contentTypes.push(request.headers.get('Content-Type'));
        return HttpResponse.json({});
      }),
    );

    await apiFetch('/api/upload', { method: 'POST', body: JSON.stringify({ a: 1 }) });
    const form = new FormData();
    form.append('file', new Blob(['x']), 'a.pdf');
    await apiFetch('/api/upload', { method: 'POST', body: form });

    expect(contentTypes[0]).toBe('application/json');
    expect(contentTypes[1]).toMatch(/^multipart\/form-data; boundary=/);
  });

  it('returns undefined for 204 No Content', async () => {
    server.use(http.delete('/api/cart/items/1', () => new HttpResponse(null, { status: 204 })));

    await expect(apiFetch('/api/cart/items/1', { method: 'DELETE' })).resolves.toBeUndefined();
  });

  it('throws the structured backend error body for 4xx responses', async () => {
    server.use(
      http.post('/api/orders', () =>
        HttpResponse.json(makeApiError(409, 'PRICE_CHANGED', 'Prices changed', { fields: { productId: '5' } }), {
          status: 409,
        }),
      ),
    );

    await expect(apiFetch('/api/orders', { method: 'POST' })).rejects.toMatchObject({
      status: 409,
      error: 'PRICE_CHANGED',
      message: 'Prices changed',
      fields: { productId: '5' },
    });
  });

  it('normalizes a 5xx response without a JSON body into a generic error', async () => {
    server.use(http.get('/api/subjects', () => new HttpResponse('<html>Bad gateway</html>', { status: 502 })));

    await expect(apiFetch('/api/subjects')).rejects.toMatchObject({
      status: 502,
      error: 'Unknown Error',
      message: 'An unexpected error occurred',
    });
  });

  it('broadcasts al:email-not-verified when the backend blocks an unverified user', async () => {
    const listener = vi.fn();
    window.addEventListener('al:email-not-verified', listener);
    server.use(
      http.post('/api/diagnostic-assessments', () =>
        HttpResponse.json(makeApiError(403, 'EMAIL_NOT_VERIFIED', 'Verify your email first'), { status: 403 }),
      ),
    );

    await expect(apiFetch('/api/diagnostic-assessments', { method: 'POST' })).rejects.toMatchObject({
      error: 'EMAIL_NOT_VERIFIED',
    });

    expect(listener).toHaveBeenCalledTimes(1);
    expect((listener.mock.calls[0][0] as CustomEvent).detail).toMatchObject({
      error: 'EMAIL_NOT_VERIFIED',
      message: 'Verify your email first',
      status: 403,
    });
    window.removeEventListener('al:email-not-verified', listener);
  });
});

describe('auth endpoints', () => {
  it('logs in with JSON credentials and returns the token and user', async () => {
    let body: unknown;
    server.use(
      http.post('/api/auth/login', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeAuthResponse());
      }),
    );

    const res = await loginUser({ email: 'nimal@example.com', password: 'Secret#123' });

    expect(body).toEqual({ email: 'nimal@example.com', password: 'Secret#123' });
    expect(res.token).toBe('test-token');
    expect(res.user.role).toBe('STUDENT');
  });

  it('surfaces 401 bad credentials as an error', async () => {
    server.use(
      http.post('/api/auth/login', () =>
        HttpResponse.json(makeApiError(401, 'UNAUTHORIZED', 'Invalid email or password'), { status: 401 }),
      ),
    );

    await expect(loginUser({ email: 'x@example.com', password: 'nope' })).rejects.toMatchObject({
      status: 401,
      message: 'Invalid email or password',
    });
  });

  it('registers without sending a token', async () => {
    sessionStorage.setItem(TOKEN_KEY, 'stale');
    let hasAuth = true;
    server.use(
      http.post('/api/auth/register', ({ request }) => {
        hasAuth = request.headers.has('Authorization');
        return HttpResponse.json(makeAuthResponse().user, { status: 201 });
      }),
    );

    await registerUser({ fullName: 'A', email: 'a@example.com', password: 'Aa1!aaaa', acceptTerms: true });

    expect(hasAuth).toBe(false);
  });
});

describe('API base URL', () => {
  afterEach(() => {
    vi.resetModules();
  });

  async function captureUrls(fn: () => Promise<unknown>) {
    const urls: string[] = [];
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockImplementation(async input => {
      urls.push(typeof input === 'string' ? input : input instanceof URL ? input.href : input.url);
      return new Response(JSON.stringify({ count: 0, unreadCount: 0 }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    });
    await fn();
    fetchSpy.mockRestore();
    return urls;
  }

  it('uses same-origin relative URLs when VITE_API_BASE_URL is empty (production build)', async () => {
    vi.stubEnv('VITE_API_BASE_URL', '');
    vi.resetModules();
    const { apiFetch: freshApiFetch } = await import('./authApi');

    const urls = await captureUrls(() => freshApiFetch('/api/subjects'));

    expect(urls).toEqual(['/api/subjects']);
  });

  it('prefixes an absolute base URL once', async () => {
    vi.stubEnv('VITE_API_BASE_URL', 'http://localhost:8080');
    vi.resetModules();
    const { apiFetch: freshApiFetch } = await import('./authApi');

    const urls = await captureUrls(() => freshApiFetch('/api/subjects'));

    expect(urls).toEqual(['http://localhost:8080/api/subjects']);
  });

  // BUG (TESTING_PLAN.md §7.4): communicationApi passes `${API_BASE_URL}/api/...`
  // into apiFetch, which prefixes the base URL again. Works only when the base
  // URL is empty; with a dev base URL every announcements/contact call breaks.
  it.fails('communication API prefixes the base URL only once [bug: double base URL]', async () => {
    vi.stubEnv('VITE_API_BASE_URL', 'http://localhost:8080');
    vi.resetModules();
    const { getUnreadContactMessagesCount } = await import('./communicationApi');

    const urls = await captureUrls(() => getUnreadContactMessagesCount());

    expect(urls).toEqual(['http://localhost:8080/api/admin/contact-messages/unread-count']);
  });
});
