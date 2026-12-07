import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError, makeOrderWire, makeStudent } from '../../test/factories';
import OrderConfirmationPage from './OrderConfirmationPage';

function renderConfirmation(orderId = '42') {
  return renderWithProviders(<OrderConfirmationPage />, {
    user: makeStudent(),
    route: `/orders/${orderId}/confirmation`,
    path: '/orders/:orderId/confirmation',
  });
}

describe('OrderConfirmationPage', () => {
  it('confirms the order and shows how long the reservation lasts', async () => {
    server.use(http.get('/api/orders/:id', () => HttpResponse.json(makeOrderWire({ order_id: 42 }))));
    renderConfirmation();

    expect(screen.getByText('Loading order details...')).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'Order #42 Placed!' })).toBeInTheDocument();
    expect(await screen.findByText(/remaining to complete payment/)).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Pay with PayHere' })).toBeInTheDocument();
  });

  it('starts the PayHere redirect from the confirmation page', async () => {
    server.use(
      http.get('/api/orders/:id', () => HttpResponse.json(makeOrderWire({ order_id: 42 }))),
      http.post('/api/payments/create', () =>
        HttpResponse.json({ checkoutUrl: 'https://sandbox.payhere.lk/pay/checkout', fields: { order_id: '42' } }),
      ),
    );
    const { user } = renderConfirmation();

    await user.click(await screen.findByRole('button', { name: /Pay/ }));

    await vi.waitFor(() => expect(HTMLFormElement.prototype.submit).toHaveBeenCalledTimes(1));
  });

  it('says the window has closed for an order already past its expiry', async () => {
    server.use(
      http.get('/api/orders/:id', () =>
        HttpResponse.json(makeOrderWire({ expires_at: new Date(Date.now() - 60_000).toISOString() })),
      ),
    );
    renderConfirmation();

    expect((await screen.findAllByText(/Expired — payment window closed/)).length).toBeGreaterThan(0);
  });

  it('shows Order Not Found for a bad link', async () => {
    renderConfirmation('0');

    expect(await screen.findByRole('heading', { name: 'Order Not Found' })).toBeInTheDocument();
    expect(screen.getByText('Invalid order link.')).toBeInTheDocument();
  });

  it('shows the API error when the order cannot be loaded', async () => {
    server.use(
      http.get('/api/orders/:id', () => HttpResponse.json(makeApiError(404, 'NOT_FOUND', 'Order not found'), { status: 404 })),
    );
    renderConfirmation();

    expect(await screen.findByText('Order not found')).toBeInTheDocument();
  });
});
