import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeAdmin, makeChapter, makePage, makeProductDetail, makeProductSummary, makeSubject } from '../../test/factories';
import AdminChaptersPage from './chapters/AdminChaptersPage';
import AdminProductsPage from './products/AdminProductsPage';

/**
 * Regression: the edit forms used to load numeric values (chapterOrder,
 * pageCount, stockQuantity) into fields validated as strings, so saving an
 * edit without retyping them failed with "expected string, received number".
 */
describe('admin edit forms keep numeric fields valid', () => {
  it('saves a chapter rename without retyping its order', async () => {
    const patches: unknown[] = [];
    server.use(
      http.get('/api/admin/subjects', () => HttpResponse.json([makeSubject()])),
      http.get('/api/admin/subjects/1/chapters', () => HttpResponse.json([makeChapter({ chapterId: 3, chapterOrder: 3 })])),
      http.patch('/api/admin/chapters/3', async ({ request }) => {
        patches.push(await request.json());
        return HttpResponse.json(makeChapter({ chapterId: 3, name: 'Number Systems', chapterOrder: 3 }));
      }),
    );
    const { user } = renderWithProviders(<AdminChaptersPage />, {
      user: makeAdmin(),
      route: '/admin/subjects/1/chapters',
      path: '/admin/subjects/:subjectId/chapters',
    });

    await user.click(await screen.findByTitle('Edit Chapter'));
    expect(screen.getByDisplayValue('3')).toBeInTheDocument();
    const name = screen.getByDisplayValue('Data Representation');
    await user.clear(name);
    await user.type(name, 'Number Systems');
    await user.click(screen.getByRole('button', { name: /Save Changes/ }));

    await vi.waitFor(() => expect(patches).toHaveLength(1));
    expect(patches[0]).toMatchObject({ name: 'Number Systems', chapterOrder: 3 });
    expect(screen.queryByText(/expected string, received number/)).not.toBeInTheDocument();
  });

  it('saves a product edit without retyping page count or stock', async () => {
    const patches: unknown[] = [];
    const summary = makeProductSummary({ productId: 501, name: 'Binary Notes' });
    server.use(
      http.get('/api/admin/chapters', () => HttpResponse.json([])),
      http.get('/api/admin/subjects', () => HttpResponse.json([])),
      http.get('/api/admin/products', () => HttpResponse.json(makePage([summary]))),
      http.get('/api/admin/products/501', () =>
        HttpResponse.json(makeProductDetail({ productId: 501, name: 'Binary Notes', pageCount: 40, stockQuantity: 25, chapterIds: [] })),
      ),
      http.patch('/api/admin/products/501', async ({ request }) => {
        patches.push(await request.json());
        return HttpResponse.json(makeProductDetail({ productId: 501, name: 'Binary Notes v2' }));
      }),
    );
    const { user } = renderWithProviders(<AdminProductsPage />, { user: makeAdmin() });

    await user.click(await screen.findByTitle('Edit product'));
    const name = await screen.findByDisplayValue('Binary Notes');
    expect(screen.getByDisplayValue('40')).toBeInTheDocument();
    await user.clear(name);
    await user.type(name, 'Binary Notes v2');
    await user.click(screen.getByRole('button', { name: /Save Changes/ }));

    await vi.waitFor(() => expect(patches).toHaveLength(1));
    expect(patches[0]).toMatchObject({ name: 'Binary Notes v2', pageCount: 40, stockQuantity: 25 });
  });
});
