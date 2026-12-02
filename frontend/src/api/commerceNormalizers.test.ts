import { http, HttpResponse } from 'msw';
import { server } from '../test/server';
import { makeCartItemWire, makeCartWire, makeOrderItemWire, makeOrderWire, makePage } from '../test/factories';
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
  it('maps snake_case and camelCase identically', () => {
    const snake = makeOrderWire({ courier_name: 'Pronto', tracking_number: 'PL1', latest_payment_status: 'FAILED' });
    const camel = {
      orderId: 42,
      userId: 7,
      paymentStatus: 'PENDING',
      fulfillmentStatus: 'PENDING',
      subtotal: 1200,
      deliveryFee: 350,
      totalAmount: 1550,
      expiresAt: snake.expires_at,
      createdAt: snake.created_at,
      updatedAt: snake.updated_at,
      shipRecipientName: 'Nimal Perera',
      shipPhone: '+94771234567',
      shipAddressLine1: '12 Galle Road',
      shipAddressLine2: null,
      shipCity: 'Colombo',
      shipDistrict: 'Colombo',
      shipPostalCode: '00300',
      latestPaymentStatus: 'FAILED',
      trackingNote: null,
      courierName: 'Pronto',
      trackingNumber: 'PL1',
      items: snake.items.map((i: ReturnType<typeof makeOrderItemWire>) => ({
        orderItemId: i.order_item_id,
        productId: i.product_id,
        productName: i.product_name,
        productType: i.product_type,
        quantity: i.quantity,
        unitPrice: i.unit_price,
        subtotal: i.subtotal,
      })),
    };

    expect(normalizeOrder(snake)).toEqual(normalizeOrder(camel));
    expect(normalizeOrder(snake)).toMatchObject({ orderId: 42, deliveryFee: 350, courierName: 'Pronto', latestPaymentStatus: 'FAILED' });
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
