import { act, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError, makeOrderItemWire, makeOrderWire, makeStudent } from '../../test/factories';
import OrderDetailPage from './OrderDetailPage';

type OrderWire = ReturnType<typeof makeOrderWire>;

function serveOrder(...responses: OrderWire[]) {
  const calls = { count: 0 };
  server.use(
    http.get('/api/orders/:id', () => {
      const res = responses[Math.min(calls.count, responses.length - 1)];
      calls.count += 1;
      return HttpResponse.json(res);
    }),
  );
  return calls;
}

function renderOrder(search = '', advanceTimers?: (ms: number) => unknown) {
  return renderWithProviders(<OrderDetailPage />, {
    user: makeStudent(),
    route: `/orders/42${search}`,
    path: '/orders/:orderId',
    advanceTimers,
  });
}

/** Fake timers that still let real time pass, so MSW and findBy keep working. */
function useClock() {
  vi.useFakeTimers({ shouldAdvanceTime: true, toFake: ['setInterval', 'clearInterval', 'Date'] });
  return {
    advance: (ms: number) => act(() => vi.advanceTimersByTimeAsync(ms)),
  };
}

describe('OrderDetailPage', () => {
  it('shows "Awaiting payment" and a Pay Now button for a pending order', async () => {
    serveOrder(makeOrderWire());
    renderOrder();

    expect(await screen.findByText('Awaiting payment')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Pay Now/ })).toBeEnabled();
    expect(await screen.findByText(/\d+m \d{2}s remaining/)).toBeInTheDocument();
  });

  it('shows Paid and no payment button for a paid order', async () => {
    serveOrder(makeOrderWire({ payment_status: 'PAID', fulfillment_status: 'PROCESSING' }));
    renderOrder();

    expect(await screen.findByText('Paid')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Pay Now/ })).not.toBeInTheDocument();
  });

  it('offers a retry after a failed payment attempt', async () => {
    serveOrder(makeOrderWire({ latest_payment_status: 'FAILED' }));
    renderOrder();

    expect(await screen.findByText('Payment failed (retry available)')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Pay Now/ })).toBeEnabled();
  });

  it('shows an expired order as closed with no way to pay', async () => {
    serveOrder(makeOrderWire({ payment_status: 'EXPIRED' }));
    renderOrder();

    expect((await screen.findAllByText('Expired — payment window closed')).length).toBeGreaterThan(0);
    expect(screen.queryByRole('button', { name: /Pay Now/ })).not.toBeInTheDocument();
  });

  it('counts down and closes the payment window when the reservation expires', async () => {
    const clock = useClock();
    serveOrder(makeOrderWire({ expires_at: new Date(Date.now() + 65_000).toISOString() }));
    renderOrder('', ms => vi.advanceTimersByTime(ms));

    expect(await screen.findByText(/1m 0[45]s remaining/)).toBeInTheDocument();

    await clock.advance(66_000);

    expect((await screen.findAllByText('Expired — payment window closed')).length).toBeGreaterThan(0);
    expect(screen.queryByText('Awaiting payment')).not.toBeInTheDocument();
  });

  it('redirects to PayHere by posting the signed fields from the backend', async () => {
    serveOrder(makeOrderWire());
    let body: unknown;
    server.use(
      http.post('/api/payments/create', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({
          checkoutUrl: 'https://sandbox.payhere.lk/pay/checkout',
          checkout_url: 'https://sandbox.payhere.lk/pay/checkout',
          fields: { merchant_id: '1210000', order_id: '42', amount: '1550.00', hash: 'ABC123' },
        });
      }),
    );
    const { user } = renderOrder();

    await user.click(await screen.findByRole('button', { name: /Pay Now/ }));

    await vi.waitFor(() => expect(HTMLFormElement.prototype.submit).toHaveBeenCalledTimes(1));
    expect(body).toEqual({ orderId: 42 });
    const form = document.querySelector('form[action="https://sandbox.payhere.lk/pay/checkout"]') as HTMLFormElement;
    expect(form).not.toBeNull();
    expect(form.method).toBe('post');
    const fields = Object.fromEntries(Array.from(form.querySelectorAll('input')).map(i => [i.name, i.value]));
    expect(fields).toEqual({ merchant_id: '1210000', order_id: '42', amount: '1550.00', hash: 'ABC123' });
  });

  it('shows the error and re-enables Pay Now when creating the payment fails', async () => {
    serveOrder(makeOrderWire());
    server.use(
      http.post('/api/payments/create', () =>
        HttpResponse.json(makeApiError(409, 'ORDER_EXPIRED', 'This order has expired.'), { status: 409 }),
      ),
    );
    const { user } = renderOrder();

    await user.click(await screen.findByRole('button', { name: /Pay Now/ }));

    expect(await screen.findByText('This order has expired.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Pay Now/ })).toBeEnabled();
    expect(HTMLFormElement.prototype.submit).not.toHaveBeenCalled();
  });

  describe('returning from PayHere (?payment=return)', () => {
    it('confirms immediately when the webhook already marked the order paid', async () => {
      serveOrder(makeOrderWire({ payment_status: 'PAID' }));
      renderOrder('?payment=return');

      expect(await screen.findByText('Payment confirmed')).toBeInTheDocument();
      expect(screen.queryByText('Verifying payment with PayHere...')).not.toBeInTheDocument();
    });

    it('polls until the webhook confirms the payment', async () => {
      const clock = useClock();
      const calls = serveOrder(makeOrderWire(), makeOrderWire(), makeOrderWire({ payment_status: 'PAID' }));
      renderOrder('?payment=return', ms => vi.advanceTimersByTime(ms));

      expect(await screen.findByText('Verifying payment with PayHere...')).toBeInTheDocument();

      await clock.advance(2000);
      await clock.advance(2000);

      expect(await screen.findByText('Payment confirmed')).toBeInTheDocument();
      expect(screen.getByText('Paid')).toBeInTheDocument();
      expect(calls.count).toBe(3);
    });

    it('stops after 30 seconds and warns the student not to pay twice when no webhook arrives', async () => {
      const clock = useClock();
      const calls = serveOrder(makeOrderWire());
      renderOrder('?payment=return', ms => vi.advanceTimersByTime(ms));
      await screen.findByText('Verifying payment with PayHere...');

      for (let i = 0; i < 15; i++) await clock.advance(2000);

      expect(await screen.findByText('Payment status pending')).toBeInTheDocument();
      expect(screen.getByText(/do NOT pay again/)).toBeInTheDocument();
      expect(screen.queryByText('Verifying payment with PayHere...')).not.toBeInTheDocument();
      // 1 initial load + 15 polls, then it stops.
      expect(calls.count).toBe(16);
      await clock.advance(10_000);
      expect(calls.count).toBe(16);
    });
  });

  it('acknowledges a cancelled PayHere payment (?payment=cancelled)', async () => {
    serveOrder(makeOrderWire());
    renderOrder('?payment=cancelled');

    expect(await screen.findByText('Payment cancelled')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Pay Now/ })).toBeEnabled();
  });

  it('shows courier and tracking number once shipped', async () => {
    serveOrder(
      makeOrderWire({
        payment_status: 'PAID',
        fulfillment_status: 'SHIPPED',
        courier_name: 'Pronto Lanka',
        tracking_number: 'PL123456789',
      }),
    );
    renderOrder();

    const section = (await screen.findByText('Courier Tracking Information')).closest('div')!.parentElement!;
    expect(within(section).getByText('Pronto Lanka')).toBeInTheDocument();
    expect(within(section).getByText('PL123456789')).toBeInTheDocument();
  });

  it('hides the tracking section when there is nothing to show', async () => {
    serveOrder(makeOrderWire({ payment_status: 'PAID', fulfillment_status: 'PROCESSING' }));
    renderOrder();

    await screen.findByText('Paid');
    expect(screen.queryByText('Courier Tracking Information')).not.toBeInTheDocument();
  });

  it('unlocks video access for a paid order containing a video', async () => {
    serveOrder(
      makeOrderWire({
        payment_status: 'PAID',
        fulfillment_status: 'NOT_REQUIRED',
        delivery_fee: 0,
        items: [makeOrderItemWire({ product_type: 'VIDEO', product_name: 'Networking Video Course' })],
      }),
    );
    renderOrder();

    expect(await screen.findByText('Video Course Access Unlocked')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Go to My Videos/ })).toHaveAttribute('href', '/my-videos');
  });

  it('does not unlock video access before payment', async () => {
    serveOrder(makeOrderWire({ items: [makeOrderItemWire({ product_type: 'VIDEO' })] }));
    renderOrder();

    await screen.findByText('Awaiting payment');
    expect(screen.queryByText('Video Course Access Unlocked')).not.toBeInTheDocument();
  });

  it("shows 'Order Not Found' for someone else's or a missing order", async () => {
    server.use(
      http.get('/api/orders/:id', () =>
        HttpResponse.json(makeApiError(404, 'NOT_FOUND', 'Order not found'), { status: 404 }),
      ),
    );
    renderOrder();

    expect(await screen.findByRole('heading', { name: 'Order Not Found' })).toBeInTheDocument();
    expect(screen.getByText('Order not found')).toBeInTheDocument();
  });

  it('rejects a non-numeric order id without calling the API', async () => {
    renderWithProviders(<OrderDetailPage />, { user: makeStudent(), route: '/orders/abc', path: '/orders/:orderId' });

    expect(await screen.findByText('Invalid order ID.')).toBeInTheDocument();
  });
});
