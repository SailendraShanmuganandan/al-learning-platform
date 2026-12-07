import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { makeAdmin, makeApiError, makeOrderItemWire, makeOrderWire } from '../../../test/factories';
import type { FulfillmentStatus } from '../../../api/orderApi';
import AdminOrderDetailPage from './AdminOrderDetailPage';

/** commerce/dto/AdminOrderDetail: the order plus customer and payments. */
function adminOrder(overrides: Record<string, unknown> = {}) {
  return {
    ...makeOrderWire({ payment_status: 'PAID', fulfillment_status: 'PENDING' }),
    customer_name: 'Nimal Perera',
    customer_email: 'nimal@example.com',
    customer_phone: '+94771234567',
    payments: [],
    ...overrides,
  };
}

function serve(order: ReturnType<typeof adminOrder>) {
  const patches: Record<string, unknown>[] = [];
  let current = order;
  server.use(
    http.get('/api/admin/orders/42', () => HttpResponse.json(current)),
    http.patch('/api/admin/orders/42/fulfillment-status', async ({ request }) => {
      const body = (await request.json()) as Record<string, unknown>;
      patches.push(body);
      current = {
        ...current,
        fulfillment_status: body.status as FulfillmentStatus,
        courier_name: (body.courierName as string) ?? current.courier_name,
        tracking_number: (body.trackingNumber as string) ?? current.tracking_number,
      };
      return HttpResponse.json(current);
    }),
  );
  return patches;
}

const renderDetail = () =>
  renderWithProviders(<AdminOrderDetailPage />, { user: makeAdmin(), route: '/admin/orders/42', path: '/admin/orders/:id' });

describe('AdminOrderDetailPage fulfilment', () => {
  it('advances one step at a time, confirming each, without courier fields', async () => {
    const patches = serve(adminOrder());
    const { user } = renderDetail();

    await user.click(await screen.findByRole('button', { name: 'Mark as PROCESSING' }));
    await user.click(screen.getByRole('button', { name: /Confirm & Mark as PROCESSING/ }));

    expect(await screen.findByRole('button', { name: 'Mark as SHIPPED' })).toBeInTheDocument();
    expect(patches[0]).toEqual({ status: 'PROCESSING' });
  });

  it('sends courier name and tracking number when marking as SHIPPED', async () => {
    const patches = serve(adminOrder({ fulfillment_status: 'PROCESSING' }));
    const { user } = renderDetail();

    await user.click(await screen.findByRole('button', { name: 'Mark as SHIPPED' }));
    await user.type(screen.getByPlaceholderText('e.g. PromptX, Pronto, SpeedPost'), 'Pronto Lanka');
    await user.type(screen.getByPlaceholderText('e.g. PX-984210'), 'PL123456789');
    await user.click(screen.getByRole('button', { name: /Confirm & Mark as SHIPPED/ }));

    expect(await screen.findByRole('button', { name: 'Mark as DELIVERED' })).toBeInTheDocument();
    expect(patches[0]).toMatchObject({ status: 'SHIPPED', courierName: 'Pronto Lanka', trackingNumber: 'PL123456789' });
  });

  it('lets an admin ship without tracking details (both are optional on the backend)', async () => {
    const patches = serve(adminOrder({ fulfillment_status: 'PROCESSING' }));
    const { user } = renderDetail();

    await user.click(await screen.findByRole('button', { name: 'Mark as SHIPPED' }));
    await user.click(screen.getByRole('button', { name: /Confirm & Mark as SHIPPED/ }));

    await screen.findByRole('button', { name: 'Mark as DELIVERED' });
    expect(patches[0]).toEqual({ status: 'SHIPPED' });
  });

  it('never sends courier fields on the DELIVERED step (backend rejects them)', async () => {
    const patches = serve(adminOrder({ fulfillment_status: 'SHIPPED', courier_name: 'Pronto Lanka', tracking_number: 'PL1' }));
    const { user } = renderDetail();

    await user.click(await screen.findByRole('button', { name: 'Mark as DELIVERED' }));
    await user.click(screen.getByRole('button', { name: /Confirm & Mark as DELIVERED/ }));

    expect(await screen.findByText(/Fulfillment completed/)).toBeInTheDocument();
    expect(patches[0]).toEqual({ status: 'DELIVERED' });
  });

  it('offers no fulfilment action before payment', async () => {
    serve(adminOrder({ payment_status: 'PENDING' }));
    renderDetail();

    await screen.findAllByText('Nimal Perera');
    expect(screen.queryByRole('button', { name: /^Mark as/ })).not.toBeInTheDocument();
  });

  it('explains that digital-only orders need no fulfilment', async () => {
    serve(
      adminOrder({
        fulfillment_status: 'NOT_REQUIRED',
        items: [makeOrderItemWire({ product_type: 'VIDEO' })],
      }),
    );
    renderDetail();

    expect(await screen.findByText(/only digital items/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Mark as/ })).not.toBeInTheDocument();
  });

  it('shows a rejected transition', async () => {
    serve(adminOrder({ fulfillment_status: 'PROCESSING' }));
    server.use(
      http.patch('/api/admin/orders/42/fulfillment-status', () =>
        HttpResponse.json(makeApiError(409, 'INVALID_TRANSITION', 'Order is not ready to ship'), { status: 409 }),
      ),
    );
    const { user } = renderDetail();

    await user.click(await screen.findByRole('button', { name: 'Mark as SHIPPED' }));
    await user.click(screen.getByRole('button', { name: /Confirm & Mark as SHIPPED/ }));

    expect(await screen.findByText('Order is not ready to ship')).toBeInTheDocument();
  });
});
