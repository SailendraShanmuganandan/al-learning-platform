import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { makeAdmin, makeApiError } from '../../../test/factories';
import AdminDashboardPage from './AdminDashboardPage';

/** admin/dto/DashboardSummaryResponse */
const summary = {
  users: { totalStudents: 128, newStudentsLast30Days: 14, unverifiedStudents: 9 },
  sales: {
    revenueToday: 3500,
    revenueLast7Days: 21000,
    revenueLast30Days: 84250,
    revenueAllTime: 410000,
    paidOrdersCount: 61,
    awaitingPaymentCount: 4,
  },
  pendingActions: {
    ordersAwaitingFulfillment: 6,
    paymentsNeedingReview: 1,
    pendingClassRegistrations: 3,
    unreadContactMessages: 2,
    pendingQuestions: 11,
    openQuestionReports: 5,
    failedGenerationJobs: 0,
  },
  catalog: { publishedNotes: 12, publishedVideos: 7, draftProducts: 2, lowStockCount: 0, lowStockItems: [] },
  classes: { activeClasses: 3, pendingRegistrations: 3, confirmedRegistrations: 40 },
  communication: { publishedAnnouncements: 5, draftAnnouncements: 1 },
  recent: { orders: [], classRegistrations: [], contactMessages: [] },
  sectionErrors: {},
  generatedAt: '2026-11-30T08:00:00Z',
};

function serveDashboard(summaryResponse: () => Response) {
  server.use(
    http.get('/api/admin/dashboard/summary', summaryResponse),
    http.get('/api/admin/dashboard/revenue', () => HttpResponse.json({ entries: [], totalRevenue: 0, totalPaidOrders: 0 })),
    http.get('/api/admin/dashboard/top-products', () => HttpResponse.json([])),
  );
}

function card(label: string) {
  let el: HTMLElement | null = screen.getByText(label);
  // Climb to the card that holds both the label and its figure.
  for (let i = 0; i < 3 && el?.parentElement; i++) el = el.parentElement;
  return el!;
}

describe('AdminDashboardPage', () => {
  it('shows the headline student and revenue figures', async () => {
    serveDashboard(() => HttpResponse.json(summary));
    renderWithProviders(<AdminDashboardPage />, { user: makeAdmin() });

    await vi.waitFor(() => expect(card('Total Students')).toHaveTextContent('128'));
    expect(card('Revenue (30 Days)')).toHaveTextContent(/84,250/);
    expect(screen.getByText(/Awaiting payment:/)).toHaveTextContent('Awaiting payment: 4');
  });

  it('links each pending action to a pre-filtered admin list', async () => {
    serveDashboard(() => HttpResponse.json(summary));
    renderWithProviders(<AdminDashboardPage />, { user: makeAdmin() });

    const fulfil = (await screen.findByText('Awaiting Fulfillment')).closest('a')!;
    expect(fulfil).toHaveAttribute('href', '/admin/orders?paymentStatus=PAID&fulfillmentStatus=PENDING');
    await vi.waitFor(() => expect(fulfil).toHaveTextContent('6'));
    expect(screen.getAllByRole('link').map(a => a.getAttribute('href'))).toContain('/admin/payments?needsReview=true');
  });

  it('shows an error banner when the summary fails, without crashing the page', async () => {
    serveDashboard(() => HttpResponse.json(makeApiError(500, 'INTERNAL', 'Summary unavailable'), { status: 500 }));
    renderWithProviders(<AdminDashboardPage />, { user: makeAdmin() });

    expect(await screen.findByText('Summary unavailable')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Admin Dashboard' })).toBeInTheDocument();
  });
});
