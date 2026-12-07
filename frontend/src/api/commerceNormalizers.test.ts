import { http, HttpResponse } from 'msw';
import { server } from '../test/server';
import { makeCartItemWire, makeCartWire, makeOrderWire, makePage } from '../test/factories';
import { getCart } from './cartApi';
import { getMyOrders, getOrder, normalizeOrder } from './orderApi';

describe('cart normalisation', () => {
  it('maps the snake_case wire format to the app shape', async () => {
    const item = makeCartItemWire({ id: 5, product_id: 501, quantity: 2, unit_price: 1200, price_changed: true, current_price: 1300 });
    server.use(http.get('/api/cart', () => HttpResponse.json(makeCartWire([item]))));

    await expect(getCart()).resolves.toEqual({
      cartId: 99,
      itemCount: 2,
      subtotal: 2400,
      items: [
        expect.objectContaining({
          id: 5,
          productId: 501,
          quantity: 2,
          unitPrice: 1200,
          lineTotal: 2400,
          currentPrice: 1300,
          priceChanged: true,
          outOfStock: false,
        }),
      ],
    });
  });

  it('parses BigDecimal values sent as strings', async () => {
    server.use(
      http.get('/api/cart', () =>
        HttpResponse.json({ cart_id: 1, item_count: 1, subtotal: '1200.50', items: [{ ...makeCartItemWire(), unit_price: '1200.50', line_total: '1200.50' }] }),
      ),
    );

    const cart = await getCart();
    expect(cart.subtotal).toBe(1200.5);
    expect(cart.items[0].unitPrice).toBe(1200.5);
  });

  it('returns an empty cart for an empty body', async () => {
    server.use(http.get('/api/cart', () => new HttpResponse(null, { status: 204 })));

    await expect(getCart()).resolves.toEqual({ cartId: null, items: [], itemCount: 0, subtotal: 0 });
  });
});

describe('order normalisation', () => {
  it('maps the snake_case wire format', () => {
    const snake = makeOrderWire({ courier_name: 'Pronto', tracking_number: 'PL1', latest_payment_status: 'FAILED' });

    expect(normalizeOrder(snake)).toMatchObject({
      orderId: 42,
      userId: 7,
      paymentStatus: 'PENDING',
      deliveryFee: 350,
      totalAmount: 1550,
      shipAddressLine1: '12 Galle Road',
      courierName: 'Pronto',
      trackingNumber: 'PL1',
      latestPaymentStatus: 'FAILED',
      items: [expect.objectContaining({ productName: 'Data Representation Notes', unitPrice: 1200, quantity: 1 })],
    });
  });

  it('prefers camelCase values when both spellings are present', () => {
    const order = normalizeOrder({
      ...makeOrderWire(),
      orderId: 43,
      deliveryFee: 0,
      paymentStatus: 'PAID',
      courierName: 'Camel Courier',
    });

    expect(order).toMatchObject({ orderId: 43, deliveryFee: 0, paymentStatus: 'PAID', courierName: 'Camel Courier' });
  });

  it('fetches one order and a page of orders', async () => {
    server.use(
      http.get('/api/orders/42', () => HttpResponse.json(makeOrderWire())),
      http.get('/api/orders', ({ request }) => {
        const url = new URL(request.url);
        expect(url.searchParams.get('page')).toBe('2');
        expect(url.searchParams.get('size')).toBe('5');
        return HttpResponse.json(makePage([makeOrderWire()], { number: 2, size: 5, totalElements: 11 }));
      }),
    );

    await expect(getOrder(42)).resolves.toMatchObject({ orderId: 42, totalAmount: 1550 });
    await expect(getMyOrders(2, 5)).resolves.toMatchObject({ number: 2, totalPages: 3, totalElements: 11 });
  });
});
