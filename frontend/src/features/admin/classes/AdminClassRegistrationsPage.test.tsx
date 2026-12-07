import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { makeAdmin, makeApiError, makePage } from '../../../test/factories';
import AdminClassRegistrationsPage from './AdminClassRegistrationsPage';

function registration(overrides: Record<string, unknown> = {}) {
  return {
    registrationId: 21,
    studentId: 7,
    studentName: 'Nimal Perera',
    studentEmail: 'nimal@example.com',
    studentPhone: '+94771234567',
    classId: 2,
    className: 'Saturday Theory Class',
    status: 'PENDING',
    registeredAt: '2026-11-25T09:00:00Z',
    updatedAt: '2026-11-25T09:00:00Z',
    ...overrides,
  };
}

function serve(regs: ReturnType<typeof registration>[]) {
  const requests: URLSearchParams[] = [];
  const patches: unknown[] = [];
  let current = regs;
  server.use(
    http.get('/api/admin/classes', () => HttpResponse.json([])),
    http.get('/api/admin/class-registrations', ({ request }) => {
      requests.push(new URL(request.url).searchParams);
      return HttpResponse.json(makePage(current));
    }),
    http.patch('/api/admin/class-registrations/:id/status', async ({ params, request }) => {
      const body = (await request.json()) as { status: string };
      patches.push({ id: Number(params.id), ...body });
      current = current.map(r => (String(r.registrationId) === params.id ? { ...r, status: body.status } : r));
      return HttpResponse.json(current.find(r => String(r.registrationId) === params.id));
    }),
  );
  return { requests, patches };
}

const renderPage = () => renderWithProviders(<AdminClassRegistrationsPage />, { user: makeAdmin() });
const row = (name: string) => screen.getByText(name).closest('tr')!;

describe('AdminClassRegistrationsPage', () => {
  it('lists registrations with confirm/reject actions for pending ones', async () => {
    serve([registration()]);
    renderPage();

    await screen.findByText('Nimal Perera');
    const r = row('Nimal Perera');
    expect(within(r).getByText('Saturday Theory Class')).toBeInTheDocument();
    expect(within(r).getByRole('button', { name: 'Confirm' })).toBeInTheDocument();
    expect(within(r).getByRole('button', { name: 'Reject' })).toBeInTheDocument();
  });

  it('confirms a registration after the admin confirms the dialog', async () => {
    const { patches } = serve([registration()]);
    const { user } = renderPage();

    await screen.findByText('Nimal Perera');
    await user.click(within(row('Nimal Perera')).getByRole('button', { name: 'Confirm' }));
    await user.click(screen.getByRole('button', { name: /Confirm Registration/ }));

    await vi.waitFor(() => expect(patches).toEqual([{ id: 21, status: 'CONFIRMED' }]));
  });

  it('only allows cancelling a confirmed registration', async () => {
    serve([registration({ status: 'CONFIRMED' })]);
    renderPage();

    await screen.findByText('Nimal Perera');
    const r = row('Nimal Perera');
    expect(within(r).queryByRole('button', { name: 'Confirm' })).not.toBeInTheDocument();
    expect(within(r).getByRole('button', { name: 'Cancel' })).toBeInTheDocument();
  });

  it('filters by status', async () => {
    const { requests } = serve([registration()]);
    const { user } = renderPage();
    await screen.findByText('Nimal Perera');

    await user.selectOptions(screen.getByDisplayValue('All Statuses'), 'PENDING');

    await vi.waitFor(() => expect(requests.at(-1)!.get('status')).toBe('PENDING'));
  });

  it('shows the API error when the list fails', async () => {
    serve([]);
    server.use(
      http.get('/api/admin/class-registrations', () =>
        HttpResponse.json(makeApiError(500, 'INTERNAL', 'Registrations unavailable'), { status: 500 }),
      ),
    );
    renderPage();

    expect(await screen.findByText('Registrations unavailable')).toBeInTheDocument();
  });
});
