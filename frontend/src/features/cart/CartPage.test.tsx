import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError, makeCartItemWire, makeCartWire, makeStudent } from '../../test/factories';
import CartPage from './CartPage';

type CartWire = ReturnType<typeof makeCartWire>;

/** A tiny in-memory cart backend that speaks the real snake_case wire format. */
function serveCart(initial: CartWire) {
  let cart = initial;
  const calls: { method: string; path: string; body?: unknown }[] = [];
  const recompute = (items: CartWire['items']) => makeCartWire(items);
  server.use(
    http.get('/api/cart', () => HttpResponse.json(cart)),
    http.patch('/api/cart/items/:id', async ({ params, request }) => {
      const body = (await request.json()) as { quantity: number };
      calls.push({ method: 'PATCH', path: `/api/cart/items/${params.id}`, body });
      cart = recompute(
        cart.items.map(i =>
          String(i.id) === params.id
            ? { ...i, quantity: body.quantity, line_total: (i.unit_price as number) * body.quantity }
            : i,
        ),
      );
      return HttpResponse.json(cart);
    }),
    http.delete('/api/cart/items/:id', ({ params }) => {
      calls.push({ method: 'DELETE', path: `/api/cart/items/${params.id}` });
      cart = recompute(cart.items.filter(i => String(i.id) !== params.id));
      return new HttpResponse(null, { status: 204 });
    }),
    http.delete('/api/cart/items', () => {
      calls.push({ method: 'DELETE', path: '/api/cart/items' });
      cart = recompute([]);
      return new HttpResponse(null, { status: 204 });
    }),
  );
  return calls;
}

const renderCart = () => renderWithProviders(<CartPage />, { user: makeStudent(), route: '/cart', path: '/cart' });

const note = (o: Record<string, unknown> = {}) =>
  makeCartItemWire({ name: 'Data Representation Notes', type: 'PHYSICAL_NOTE', unit_price: 1200, ...o });
const video = (o: Record<string, unknown> = {}) =>
  makeCartItemWire({ name: 'Networking Video Course', type: 'VIDEO', unit_price: 2500, product_id: 777, ...o });

function itemCard(name: string) {
  // The card is the nearest ancestor that also contains the item's remove button.
  let el: HTMLElement | null = screen.getByText(name);
  while (el && !within(el).queryByRole('button', { name: 'Remove item' })) el = el.parentElement;
  return el!;
}

describe('CartPage', () => {
  it('shows the empty state with a link to the catalog', async () => {
    serveCart(makeCartWire([]));
    renderCart();

    expect(await screen.findByRole('link', { name: /Browse Catalog/ })).toHaveAttribute('href', '/products');
    expect(screen.queryByRole('link', { name: /Proceed to Checkout/ })).not.toBeInTheDocument();
  });

  it('lists items with type badges, line totals and the subtotal', async () => {
    serveCart(makeCartWire([note({ quantity: 2 }), video()]));
    renderCart();

    await screen.findByText('Data Representation Notes');
    const noteCard = itemCard('Data Representation Notes');
    expect(within(noteCard).getByText('Physical Note')).toBeInTheDocument();
    expect(within(noteCard).getByText(/2,400\.00/)).toBeInTheDocument();

    const videoCard = itemCard('Networking Video Course');
    expect(within(videoCard).getByText('Video Course')).toBeInTheDocument();
    // A video is a single licence: no quantity controls.
    expect(within(videoCard).queryByRole('button', { name: 'Increase quantity' })).not.toBeInTheDocument();

    expect(document.getElementById('summary-item-count')).toHaveTextContent('3');
    expect(document.getElementById('summary-subtotal')).toHaveTextContent(/4,900\.00/);
    expect(screen.getByRole('link', { name: /Proceed to Checkout/ })).toHaveAttribute('href', '/checkout');
  });

  it('increments and decrements quantity through the API and updates totals', async () => {
    const item = note({ quantity: 1 });
    const calls = serveCart(makeCartWire([item]));
    const { user } = renderCart();
    await screen.findByText('Data Representation Notes');

    const card = itemCard('Data Representation Notes');
    expect(within(card).getByRole('button', { name: 'Decrease quantity' })).toBeDisabled();

    await user.click(within(card).getByRole('button', { name: 'Increase quantity' }));

    const lineTotal = () => document.getElementById(`line-total-${item.id}`);
    await vi.waitFor(() => expect(lineTotal()).toHaveTextContent(/2,400\.00/));
    expect(calls).toContainEqual({ method: 'PATCH', path: `/api/cart/items/${item.id}`, body: { quantity: 2 } });

    await user.click(within(card).getByRole('button', { name: 'Decrease quantity' }));
    await vi.waitFor(() => expect(lineTotal()).toHaveTextContent(/1,200\.00/));
  });

  it('removes an item', async () => {
    const keep = video();
    const drop = note();
    const calls = serveCart(makeCartWire([drop, keep]));
    const { user } = renderCart();
    await screen.findByText('Data Representation Notes');

    await user.click(within(itemCard('Data Representation Notes')).getByRole('button', { name: 'Remove item' }));

    await vi.waitFor(() => expect(screen.queryByText('Data Representation Notes')).not.toBeInTheDocument());
    expect(screen.getByText('Networking Video Course')).toBeInTheDocument();
    expect(calls).toContainEqual({ method: 'DELETE', path: `/api/cart/items/${drop.id}` });
  });

  it('clears the cart only after confirmation', async () => {
    const calls = serveCart(makeCartWire([note(), video()]));
    const { user } = renderCart();
    await screen.findByText('Data Representation Notes');

    await user.click(screen.getByRole('button', { name: 'Clear cart' }));
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(calls).toHaveLength(0);

    await user.click(screen.getByRole('button', { name: 'Clear cart' }));
    await user.click(screen.getByRole('button', { name: 'Clear all items' }));

    expect(await screen.findByRole('link', { name: /Browse Catalog/ })).toBeInTheDocument();
    expect(calls).toContainEqual({ method: 'DELETE', path: '/api/cart/items' });
  });

  it('flags price changes, unavailable and out-of-stock items', async () => {
    serveCart(
      makeCartWire([
        note({ name: 'Old Price Notes', price_changed: true, current_price: 1500 }),
        note({ name: 'Sold Out Notes', out_of_stock: true }),
        note({ name: 'Low Stock Notes', insufficient_stock: true }),
      ]),
    );
    renderCart();

    expect(await screen.findByText(/Price changed \(Current: .*1,500\.00\)/)).toBeInTheDocument();
    expect(within(itemCard('Sold Out Notes')).getByText('Out of stock')).toBeInTheDocument();
    expect(within(itemCard('Low Stock Notes')).getByText('Insufficient stock')).toBeInTheDocument();
  });

  it('shows the API error when a quantity update is rejected (409 insufficient stock)', async () => {
    serveCart(makeCartWire([note()]));
    server.use(
      http.patch('/api/cart/items/:id', () =>
        HttpResponse.json(makeApiError(409, 'INSUFFICIENT_STOCK', 'Only 1 left in stock'), { status: 409 }),
      ),
    );
    const { user } = renderCart();
    await screen.findByText('Data Representation Notes');

    await user.click(screen.getByRole('button', { name: 'Increase quantity' }));

    expect(await screen.findByText('Only 1 left in stock')).toBeInTheDocument();
  });
});
