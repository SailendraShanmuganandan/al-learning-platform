import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { makeAdmin, makePage } from '../../../test/factories';
import AdminContactMessagesPage from './AdminContactMessagesPage';

const listItem = {
  id: 5,
  name: 'Kamala Silva',
  email: 'kamala@example.com',
  phone: null,
  messageExcerpt: 'Do you deliver to Jaffna?',
  status: 'UNREAD',
  createdAt: '2026-11-29T10:00:00Z',
};
const detail = { ...listItem, message: 'Do you deliver to Jaffna? I need notes by Friday.', updatedAt: listItem.createdAt };

function serve() {
  const statusPatches: unknown[] = [];
  let current = detail;
  server.use(
    http.get('/api/admin/contact-messages', () => HttpResponse.json(makePage([{ ...listItem, status: current.status }]))),
    http.get('/api/admin/contact-messages/5', () => HttpResponse.json(current)),
    http.patch('/api/admin/contact-messages/5/status', async ({ request }) => {
      const body = (await request.json()) as { status: string };
      statusPatches.push(body);
      current = { ...current, status: body.status };
      return HttpResponse.json(current);
    }),
  );
  return statusPatches;
}

describe('AdminContactMessagesPage', () => {
  it('opens a message and marks an unread one as read', async () => {
    const patches = serve();
    const { user } = renderWithProviders(<AdminContactMessagesPage />, { user: makeAdmin() });

    await user.click(await screen.findByText('Kamala Silva'));

    expect(await screen.findByText('Do you deliver to Jaffna? I need notes by Friday.')).toBeInTheDocument();
    await vi.waitFor(() => expect(patches).toEqual([{ status: 'READ' }]));
  });

  it('marks a message as responded', async () => {
    const patches = serve();
    const { user } = renderWithProviders(<AdminContactMessagesPage />, { user: makeAdmin() });

    await user.click(await screen.findByText('Kamala Silva'));
    await user.click(await screen.findByRole('button', { name: /Mark as Responded/ }));

    await vi.waitFor(() => expect(patches).toContainEqual({ status: 'RESPONDED' }));
  });

  it('shows an empty state', async () => {
    server.use(http.get('/api/admin/contact-messages', () => HttpResponse.json(makePage([]))));
    renderWithProviders(<AdminContactMessagesPage />, { user: makeAdmin() });

    expect(await screen.findByText('No contact messages found.')).toBeInTheDocument();
  });
});
