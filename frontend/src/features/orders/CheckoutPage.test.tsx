import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { Route } from 'react-router-dom';
import { server } from '../../test/server';
import { currentLocation, renderWithProviders } from '../../test/render';
import {
  makeAddress,
  makeApiError,
  makeCartItemWire,
  makeCartWire,
  makeOrderWire,
  makeStudent,
} from '../../test/factories';
import CheckoutPage from './CheckoutPage';

const note = makeCartItemWire({ name: 'Data Representation Notes', type: 'PHYSICAL_NOTE', unit_price: 1200 });
const video = makeCartItemWire({ name: 'Networking Video Course', type: 'VIDEO', unit_price: 2500, product_id: 777 });

/** Backend default: app.delivery.flat-fee=350.00 (application.properties). */
const BACKEND_FLAT_FEE = 350;

function serveCheckout(items: ReturnType<typeof makeCartItemWire>[], addresses = [makeAddress()]) {
  server.use(
    http.get('/api/cart', () => HttpResponse.json(makeCartWire(items))),
    http.get('/api/addresses', () => HttpResponse.json(addresses)),
  );
}

const renderCheckout = () =>
  renderWithProviders(<CheckoutPage />, {
    user: makeStudent(),
    route: '/checkout',
    path: '/checkout',
    routes: <Route path="/orders/:orderId/confirmation" element={<h1>Order confirmation</h1>} />,
  });

function summaryRow(label: string) {
  return screen.getByText(label).parentElement!;
}

describe('CheckoutPage', () => {
  it('shows a loading state, then the order summary', async () => {
    serveCheckout([note]);
    renderCheckout();

    expect(screen.getByText('Preparing your checkout...')).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'Shipping Address' })).toBeInTheDocument();
    expect(within(summaryRow('Items Subtotal')).getByText(/1,200\.00/)).toBeInTheDocument();
  });

  it('charges no delivery for a digital-only order and needs no address', async () => {
    serveCheckout([video], []);
    renderCheckout();

    expect(await screen.findByText('Digital-Only Order')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Shipping Address' })).not.toBeInTheDocument();
    expect(within(summaryRow('Delivery Fee')).getByText('Free')).toBeInTheDocument();
    expect(within(summaryRow('Total Amount')).getByText(/2,500\.00/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Place Order/ })).toBeEnabled();
  });

  it('adds a delivery fee when the cart has a printed note', async () => {
    serveCheckout([note, video]);
    renderCheckout();

    await screen.findByRole('heading', { name: 'Shipping Address' });
    expect(within(summaryRow('Delivery Fee')).queryByText('Free')).not.toBeInTheDocument();
  });

  // BUG (TESTING_PLAN.md §7.1): CheckoutPage hardcodes 150; the backend charges
  // app.delivery.flat-fee (default 350.00), so the total shown before payment
  // is lower than the order the student is actually billed for.
  it.fails('shows the same delivery fee the backend charges [bug: hardcoded 150]', async () => {
    serveCheckout([note]);
    renderCheckout();

    await screen.findByRole('heading', { name: 'Shipping Address' });
    expect(within(summaryRow('Delivery Fee')).getByText(/350\.00/)).toBeInTheDocument();
    expect(within(summaryRow('Total Amount')).getByText(new RegExp(`${(1200 + BACKEND_FLAT_FEE).toLocaleString('en-US')}\\.00`))).toBeInTheDocument();
  });

  it('blocks a physical order when the student has no saved address', async () => {
    serveCheckout([note], []);
    renderCheckout();

    expect(await screen.findByText(/You have not saved any delivery addresses yet/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Add a New Address/ })).toHaveAttribute('href', '/addresses');
    expect(screen.getByRole('button', { name: /Place Order/ })).toBeDisabled();
  });

  it('pre-selects the default address and sends it with the order', async () => {
    let body: unknown;
    serveCheckout([note], [
      makeAddress({ addressId: 30, recipientName: 'Office', isDefault: false }),
      makeAddress({ addressId: 31, recipientName: 'Home', isDefault: true }),
    ]);
    server.use(
      http.post('/api/orders', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeOrderWire({ order_id: 42 }), { status: 201 });
      }),
    );
    const { user } = renderCheckout();
    await screen.findByText('Home');

    await user.click(screen.getByRole('button', { name: /Place Order/ }));

    expect(await screen.findByRole('heading', { name: 'Order confirmation' })).toBeInTheDocument();
    expect(currentLocation()).toBe('/orders/42/confirmation');
    expect(body).toEqual({ addressId: 31 });
  });

  it('uses the address the student picks', async () => {
    let body: unknown;
    serveCheckout([note], [
      makeAddress({ addressId: 30, recipientName: 'Office', isDefault: false }),
      makeAddress({ addressId: 31, recipientName: 'Home', isDefault: true }),
    ]);
    server.use(
      http.post('/api/orders', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeOrderWire({ order_id: 43 }), { status: 201 });
      }),
    );
    const { user } = renderCheckout();

    await user.click(await screen.findByText('Office'));
    await user.click(screen.getByRole('button', { name: /Place Order/ }));

    await screen.findByRole('heading', { name: 'Order confirmation' });
    expect(body).toEqual({ addressId: 30 });
  });

  it('sends addressId null for a digital-only order', async () => {
    let body: unknown;
    serveCheckout([video], []);
    server.use(
      http.post('/api/orders', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeOrderWire({ order_id: 44, delivery_fee: 0 }), { status: 201 });
      }),
    );
    const { user } = renderCheckout();

    await user.click(await screen.findByRole('button', { name: /Place Order/ }));

    await screen.findByRole('heading', { name: 'Order confirmation' });
    expect(body).toEqual({ addressId: null });
  });

  it.each([
    ['PRICE_CHANGED', 'Price Updated in Cart'],
    ['VIDEO_ALREADY_OWNED', 'Video Already Purchased'],
    ['INSUFFICIENT_STOCK', 'Stock Unavailable'],
    ['EMPTY_CART', 'Empty Cart'],
    ['SOMETHING_NEW', 'Unable to Place Order'],
  ])('explains a %s rejection', async (code, title) => {
    serveCheckout([note]);
    server.use(
      http.post('/api/orders', () =>
        HttpResponse.json(makeApiError(409, code, `Server says ${code}`, { code }), { status: 409 }),
      ),
    );
    const { user } = renderCheckout();

    await user.click(await screen.findByRole('button', { name: /Place Order/ }));

    expect(await screen.findByText(title)).toBeInTheDocument();
    expect(screen.getByText(`Server says ${code}`)).toBeInTheDocument();
    expect(currentLocation()).toBe('/checkout');
  });

  it('links back to the cart after a price change', async () => {
    serveCheckout([note]);
    server.use(
      http.post('/api/orders', () =>
        HttpResponse.json(makeApiError(409, 'PRICE_CHANGED', 'Price changed', { code: 'PRICE_CHANGED' }), { status: 409 }),
      ),
    );
    const { user } = renderCheckout();

    await user.click(await screen.findByRole('button', { name: /Place Order/ }));

    expect(await screen.findByRole('link', { name: /Return to Cart to Review/ })).toHaveAttribute('href', '/cart');
  });

  // BUG (found while testing): OrderException puts details at the top level of
  // the error body (GlobalExceptionHandler: body.putAll(ex.getDetails())), but
  // CheckoutPage reads them from err.data, so the pending-order link never renders.
  it.fails('links to the existing pending order for VIDEO_PENDING_ORDER [bug: reads err.data]', async () => {
    serveCheckout([video], []);
    server.use(
      http.post('/api/orders', () =>
        HttpResponse.json(
          makeApiError(409, 'VIDEO_PENDING_ORDER', 'Video is in a pending order', {
            code: 'VIDEO_PENDING_ORDER',
            productName: 'Networking Video Course',
            productId: 777,
            pendingOrderId: 41,
          }),
          { status: 409 },
        ),
      ),
    );
    const { user } = renderCheckout();

    await user.click(await screen.findByRole('button', { name: /Place Order/ }));

    expect(await screen.findByRole('link', { name: /View Pending Order #41/ })).toHaveAttribute('href', '/orders/41');
  });

  it('offers to resend verification when checkout requires a verified email', async () => {
    const resend = vi.fn(() => HttpResponse.json({ message: 'Verification email sent.' }));
    serveCheckout([video], []);
    server.use(
      http.post('/api/orders', () =>
        HttpResponse.json(makeApiError(403, 'EMAIL_NOT_VERIFIED', 'Verify your email', { code: 'EMAIL_NOT_VERIFIED' }), {
          status: 403,
        }),
      ),
      http.post('/api/auth/resend-verification', resend),
    );
    const { user } = renderCheckout();

    await user.click(await screen.findByRole('button', { name: /Place Order/ }));
    await user.click(await screen.findByRole('button', { name: 'Resend Verification Email' }));

    expect(await screen.findByText('Verification email sent.')).toBeInTheDocument();
    expect(resend).toHaveBeenCalledTimes(1);
  });

  it('shows an empty-cart message instead of the form', async () => {
    serveCheckout([]);
    renderCheckout();

    expect(await screen.findByText(/Add revision notes or video lessons from our catalog/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Place Order/ })).not.toBeInTheDocument();
  });
});
