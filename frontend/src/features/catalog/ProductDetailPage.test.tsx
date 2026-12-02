import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { Route } from 'react-router-dom';
import { server } from '../../test/server';
import { currentLocation, renderWithProviders } from '../../test/render';
import {
  makeApiError,
  makeCartItemWire,
  makeCartWire,
  makeMyVideo,
  makePublicProduct,
  makeStudent,
} from '../../test/factories';
import ProductDetailPage from './ProductDetailPage';

const noteProduct = makePublicProduct();
const videoProduct = makePublicProduct({ id: 777, type: 'VIDEO' });

function renderProduct(slug: string, user: ReturnType<typeof makeStudent> | null = makeStudent()) {
  return renderWithProviders(<ProductDetailPage />, {
    user,
    route: `/products/${slug}`,
    path: '/products/:slug',
    routes: <Route path="/login" element={<p>login page</p>} />,
  });
}

function serveProduct(product: ReturnType<typeof makePublicProduct>) {
  server.use(http.get(`/api/products/${product.slug}`, () => HttpResponse.json(product)));
}

describe('ProductDetailPage purchase flow', () => {
  it('sends a guest to login with a return URL instead of adding to cart', async () => {
    serveProduct(noteProduct);
    const { user } = renderProduct(noteProduct.slug, null);

    await user.click(await screen.findByRole('button', { name: /Add to Cart/ }));

    expect(await screen.findByText('login page')).toBeInTheDocument();
    expect(currentLocation()).toBe(`/login?returnUrl=/products/${noteProduct.slug}`);
  });

  it('adds the chosen quantity of a printed note to the cart', async () => {
    serveProduct(noteProduct);
    let body: unknown;
    server.use(
      http.post('/api/cart/items', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeCartWire([makeCartItemWire({ quantity: 2 })]));
      }),
    );
    const { user } = renderProduct(noteProduct.slug);

    await user.click(await screen.findByRole('button', { name: 'Increase quantity' }));
    await user.click(screen.getByRole('button', { name: /Add to Cart/ }));

    expect(await screen.findByRole('link', { name: /View Cart/ })).toHaveAttribute('href', '/cart');
    expect(body).toEqual({ productId: noteProduct.id, quantity: 2 });
  });

  it('disables purchase of an out-of-stock note', async () => {
    serveProduct(makePublicProduct({ inStock: false }));
    renderProduct(noteProduct.slug);

    expect(await screen.findByRole('button', { name: /Out of Stock/ })).toBeDisabled();
  });

  it('adds a video with quantity 1 and no quantity controls', async () => {
    serveProduct(videoProduct);
    server.use(http.get('/api/my/videos', () => HttpResponse.json([])));
    let body: unknown;
    server.use(
      http.post('/api/cart/items', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeCartWire([makeCartItemWire({ type: 'VIDEO' })]));
      }),
    );
    const { user } = renderProduct(videoProduct.slug);

    await user.click(await screen.findByRole('button', { name: /Add to Cart/ }));

    expect(screen.queryByRole('button', { name: 'Increase quantity' })).not.toBeInTheDocument();
    await vi.waitFor(() => expect(body).toEqual({ productId: 777, quantity: 1 }));
  });

  it('offers "Watch now" instead of buying a video the student already owns', async () => {
    serveProduct(videoProduct);
    server.use(http.get('/api/my/videos', () => HttpResponse.json([makeMyVideo({ productId: 777 })])));
    renderProduct(videoProduct.slug);

    expect(await screen.findByRole('link', { name: /Watch now/ })).toHaveAttribute('href', '/my-videos/777');
    expect(screen.getByText('You own this video course')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Add to Cart/ })).not.toBeInTheDocument();
  });

  it('explains when the video is already in the cart (409 ALREADY_IN_CART)', async () => {
    serveProduct(videoProduct);
    server.use(
      http.get('/api/my/videos', () => HttpResponse.json([])),
      http.post('/api/cart/items', () =>
        HttpResponse.json(makeApiError(409, 'ALREADY_IN_CART', 'Already in cart', { code: 'ALREADY_IN_CART' }), { status: 409 }),
      ),
    );
    const { user } = renderProduct(videoProduct.slug);

    await user.click(await screen.findByRole('button', { name: /Add to Cart/ }));

    expect(await screen.findByText('This video course is already in your shopping cart.')).toBeInTheDocument();
  });

  it('shows a not-found state for an unknown slug', async () => {
    server.use(
      http.get('/api/products/missing', () =>
        HttpResponse.json(makeApiError(404, 'NOT_FOUND', 'Product not found'), { status: 404 }),
      ),
    );
    renderProduct('missing');

    expect(await screen.findByText(/not found/i)).toBeInTheDocument();
  });
});
