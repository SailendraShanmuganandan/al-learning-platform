import { act, render, screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../test/server';
import { loginAs } from '../test/render';
import { makeAdmin, makeCartItemWire, makeCartWire, makeStudent } from '../test/factories';
import { AuthProvider } from './AuthContext';
import { CartProvider, useCart } from './CartContext';

let api: ReturnType<typeof useCart>;

function Probe() {
  api = useCart();
  return <p>items: {api.itemCount}</p>;
}

const renderCart = () =>
  render(
    <AuthProvider>
      <CartProvider>
        <Probe />
      </CartProvider>
    </AuthProvider>,
  );

describe('CartContext', () => {
  it('loads the cart for a signed-in student', async () => {
    loginAs(makeStudent());
    server.use(http.get('/api/cart', () => HttpResponse.json(makeCartWire([makeCartItemWire({ quantity: 3 })]))));
    renderCart();

    expect(await screen.findByText('items: 3')).toBeInTheDocument();
  });

  it('never loads a cart for guests or admins', async () => {
    const cartCall = vi.fn(() => HttpResponse.json(makeCartWire()));
    server.use(http.get('/api/cart', cartCall));

    renderCart();
    expect(await screen.findByText('items: 0')).toBeInTheDocument();

    loginAs(makeAdmin());
    renderCart();
    await vi.waitFor(() => expect(screen.getAllByText('items: 0')).toHaveLength(2));
    expect(cartCall).not.toHaveBeenCalled();
  });

  it('adds, updates and removes items', async () => {
    loginAs(makeStudent());
    let cart = makeCartWire();
    server.use(
      http.get('/api/cart', () => HttpResponse.json(cart)),
      http.post('/api/cart/items', () => {
        cart = makeCartWire([makeCartItemWire({ id: 9, quantity: 1 })]);
        return HttpResponse.json(cart);
      }),
      http.patch('/api/cart/items/9', () => {
        cart = makeCartWire([makeCartItemWire({ id: 9, quantity: 4 })]);
        return HttpResponse.json(cart);
      }),
      http.delete('/api/cart/items/9', () => {
        cart = makeCartWire();
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderCart();
    await screen.findByText('items: 0');

    await act(() => api.addItem(501, 1));
    expect(screen.getByText('items: 1')).toBeInTheDocument();

    await act(() => api.updateQuantity(9, 4));
    expect(screen.getByText('items: 4')).toBeInTheDocument();

    await act(() => api.removeItem(9));
    expect(screen.getByText('items: 0')).toBeInTheDocument();
  });

  it('propagates API errors to the caller', async () => {
    loginAs(makeStudent());
    server.use(
      http.post('/api/cart/items', () =>
        HttpResponse.json({ status: 409, error: 'OUT_OF_STOCK', message: 'Out of stock' }, { status: 409 }),
      ),
    );
    renderCart();
    await screen.findByText('items: 0');

    await expect(api.addItem(501, 1)).rejects.toMatchObject({ error: 'OUT_OF_STOCK' });
  });
});
