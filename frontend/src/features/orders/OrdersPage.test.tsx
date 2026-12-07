import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError, makeOrderWire, makePage, makeStudent } from '../../test/factories';
import OrdersPage from './OrdersPage';

const renderOrders = () => renderWithProviders(<OrdersPage />, { user: makeStudent(), route: '/orders', path: '/orders' });

describe('OrdersPage', () => {
  it('shows the empty state', async () => {
    server.use(http.get('/api/orders', () => HttpResponse.json(makePage([], { size: 10 }))));
    renderOrders();

    expect(await screen.findByRole('heading', { name: 'No orders yet' })).toBeInTheDocument();
  });

  it('lists orders with a payment badge per status and links to each order', async () => {
    server.use(
      http.get('/api/orders', () =>
        HttpResponse.json(
          makePage(
            [
              makeOrderWire({ order_id: 1, payment_status: 'PAID' }),
              makeOrderWire({ order_id: 2, payment_status: 'PENDING' }),
              makeOrderWire({ order_id: 3, payment_status: 'EXPIRED' }),
              makeOrderWire({ order_id: 4, payment_status: 'PENDING', latest_payment_status: 'FAILED' }),
            ],
            { size: 10 },
          ),
        ),
      ),
    );
    renderOrders();

    expect(await screen.findByText('Paid')).toBeInTheDocument();
    expect(screen.getByText('Awaiting payment')).toBeInTheDocument();
    expect(screen.getByText('Expired')).toBeInTheDocument();
    expect(screen.getByText('Payment failed (retry available)')).toBeInTheDocument();
    const links = screen.getAllByRole('link').map(a => a.getAttribute('href'));
    expect(links).toEqual(expect.arrayContaining(['/orders/1', '/orders/2', '/orders/3', '/orders/4']));
  });

  it('pages through orders using the Spring page metadata', async () => {
    const pagesRequested: (string | null)[] = [];
    server.use(
      http.get('/api/orders', ({ request }) => {
        const page = new URL(request.url).searchParams.get('page');
        pagesRequested.push(page);
        return HttpResponse.json(
          makePage([makeOrderWire({ order_id: page === '1' ? 11 : 1 })], { number: Number(page), size: 10, totalElements: 12 }),
        );
      }),
    );
    const { user } = renderOrders();

    expect(await screen.findByText('Page 1 of 2')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Previous' })).toBeDisabled();

    await user.click(screen.getByRole('button', { name: 'Next' }));

    expect(await screen.findByText('Page 2 of 2')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();
    expect(pagesRequested).toEqual(['0', '1']);
  });

  it('shows the API error', async () => {
    server.use(
      http.get('/api/orders', () => HttpResponse.json(makeApiError(500, 'INTERNAL', 'Database unavailable'), { status: 500 })),
    );
    renderOrders();

    expect(await screen.findByText('Database unavailable')).toBeInTheDocument();
  });
});
