import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeAdmin, makeApiError, makePage, makeProductSummary } from '../../test/factories';
import AdminProductsPage from './products/AdminProductsPage';
import AdminAnnouncementsPage from './communication/AdminAnnouncementsPage';

describe('AdminProductsPage', () => {
  beforeEach(() => {
    server.use(
      http.get('/api/admin/chapters', () => HttpResponse.json([])),
      http.get('/api/admin/subjects', () => HttpResponse.json([])),
    );
  });

  it('lists products from the admin catalog', async () => {
    server.use(
      http.get('/api/admin/products', () =>
        HttpResponse.json(
          makePage([
            makeProductSummary({ name: 'Binary Notes', productType: 'PHYSICAL_NOTE' }),
            makeProductSummary({ name: 'Networking Video', productType: 'VIDEO', stockQuantity: null }),
          ]),
        ),
      ),
    );
    renderWithProviders(<AdminProductsPage />, { user: makeAdmin() });

    expect(await screen.findByText('Binary Notes')).toBeInTheDocument();
    expect(screen.getByText('Networking Video')).toBeInTheDocument();
  });

  it('shows an empty state', async () => {
    server.use(http.get('/api/admin/products', () => HttpResponse.json(makePage([]))));
    renderWithProviders(<AdminProductsPage />, { user: makeAdmin() });

    expect(await screen.findByRole('heading', { name: 'No products found' })).toBeInTheDocument();
  });

  it('shows the API error', async () => {
    server.use(
      http.get('/api/admin/products', () => HttpResponse.json(makeApiError(500, 'INTERNAL', 'Catalog unavailable'), { status: 500 })),
    );
    renderWithProviders(<AdminProductsPage />, { user: makeAdmin() });

    expect(await screen.findByText('Catalog unavailable')).toBeInTheDocument();
  });
});

describe('AdminAnnouncementsPage', () => {
  const announcement = {
    id: 3,
    title: 'Exam timetable released',
    content: 'See the PDF.',
    status: 'PUBLISHED',
    createdBy: 1,
    createdByName: 'Admin User',
    publishedAt: '2026-11-28T08:00:00Z',
    createdAt: '2026-11-27T08:00:00Z',
    updatedAt: '2026-11-28T08:00:00Z',
  };

  it('lists announcements', async () => {
    server.use(http.get('/api/admin/announcements', () => HttpResponse.json(makePage([announcement]))));
    renderWithProviders(<AdminAnnouncementsPage />, { user: makeAdmin() });

    expect(await screen.findByText('Exam timetable released')).toBeInTheDocument();
  });

  it('shows an empty state', async () => {
    server.use(http.get('/api/admin/announcements', () => HttpResponse.json(makePage([]))));
    renderWithProviders(<AdminAnnouncementsPage />, { user: makeAdmin() });

    expect(await screen.findByText('No announcements found.')).toBeInTheDocument();
  });
});
