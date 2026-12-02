import { act, screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError, makePage, makePublicProduct, makeSubject } from '../../test/factories';
import ProductsPage from './ProductsPage';

function serve(content = [makePublicProduct(), makePublicProduct({ id: 777, type: 'VIDEO' })]) {
  const requests: URLSearchParams[] = [];
  server.use(
    http.get('/api/subjects', () => HttpResponse.json([makeSubject()])),
    http.get('/api/products', ({ request }) => {
      requests.push(new URL(request.url).searchParams);
      return HttpResponse.json(makePage(content));
    }),
  );
  return requests;
}

describe('ProductsPage', () => {
  it('lists notes and videos with links to their pages', async () => {
    serve();
    renderWithProviders(<ProductsPage />, { route: '/products', path: '/products' });

    expect(await screen.findByText('Data Representation Notes')).toBeInTheDocument();
    expect(screen.getByText('Networking Video Course')).toBeInTheDocument();
    const hrefs = screen.getAllByRole('link').map(a => a.getAttribute('href'));
    expect(hrefs).toEqual(expect.arrayContaining(['/products/data-representation-notes', '/products/networking-video-course']));
  });

  it('filters by type and sorts by price through the API', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true, toFake: ['setTimeout', 'clearTimeout'] });
    const requests = serve();
    const { user } = renderWithProviders(<ProductsPage />, {
      route: '/products',
      path: '/products',
      advanceTimers: ms => vi.advanceTimersByTime(ms),
    });
    await screen.findByText('Data Representation Notes');
    // Let the 400 ms search debounce settle first (see the it.fails below).
    await act(() => vi.advanceTimersByTimeAsync(500));

    await user.selectOptions(screen.getByDisplayValue('All types'), 'VIDEO');
    await user.selectOptions(screen.getByDisplayValue('Newest first'), 'price_asc');

    await vi.waitFor(() => {
      const last = requests.at(-1)!;
      expect(last.get('type')).toBe('VIDEO');
      expect(last.get('sort')).toBe('price_asc');
    });
  });

  // BUG (found while testing): the debounced search effect calls updateParams
  // with the searchParams captured at the previous render, 400 ms later. Any
  // filter chosen inside that window (e.g. right after the page loads, or
  // right after typing in search) is overwritten and silently dropped.
  it.fails('keeps a filter chosen right after the page loads [bug: stale debounce closure]', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true, toFake: ['setTimeout', 'clearTimeout'] });
    const requests = serve();
    const { user } = renderWithProviders(<ProductsPage />, {
      route: '/products',
      path: '/products',
      advanceTimers: ms => vi.advanceTimersByTime(ms),
    });
    await screen.findByText('Data Representation Notes');

    await user.selectOptions(screen.getByDisplayValue('All types'), 'VIDEO');
    await act(() => vi.advanceTimersByTimeAsync(500));

    expect(screen.getByDisplayValue('Videos')).toBeInTheDocument();
    expect(requests.at(-1)!.get('type')).toBe('VIDEO');
  });

  it('shows an empty state', async () => {
    serve([]);
    renderWithProviders(<ProductsPage />, { route: '/products', path: '/products' });

    expect(await screen.findByRole('heading', { name: 'No products found' })).toBeInTheDocument();
  });

  it('shows the API error', async () => {
    serve();
    server.use(
      http.get('/api/products', () => HttpResponse.json(makeApiError(503, 'UNAVAILABLE', 'Catalog is offline'), { status: 503 })),
    );
    renderWithProviders(<ProductsPage />, { route: '/products', path: '/products' });

    expect(await screen.findByText('Catalog is offline')).toBeInTheDocument();
  });
});
