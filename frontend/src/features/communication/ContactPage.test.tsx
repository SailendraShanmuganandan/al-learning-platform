import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError, makeStudent } from '../../test/factories';
import ContactPage from './ContactPage';

type Events = ReturnType<typeof renderWithProviders>['user'];

async function fill(user: Events, { name = 'Kamala Silva', email = 'kamala@example.com', phone = '', message = 'Do you deliver printed notes to Jaffna?' } = {}) {
  if (name) await user.type(screen.getByLabelText(/Your Name/), name);
  if (email) await user.type(screen.getByLabelText(/Email Address/), email);
  if (phone) await user.type(screen.getByLabelText(/Phone Number/), phone);
  if (message) await user.type(screen.getByLabelText(/Your Message/), message);
}

const send = (user: Events) => user.click(screen.getByRole('button', { name: /Send Message/ }));

describe('ContactPage', () => {
  it('validates name, phone and message length before sending', async () => {
    const contact = vi.fn();
    server.use(http.post('/api/contact', contact));
    const { user } = renderWithProviders(<ContactPage />);

    await fill(user, { name: 'K', phone: '0771234567', message: 'Too short' });
    await send(user);

    expect(await screen.findByText('Name must be at least 2 characters')).toBeInTheDocument();
    expect(screen.getByText('Phone must be in E.164 format (e.g. +911234567890) or left empty')).toBeInTheDocument();
    expect(screen.getByText('Message must be at least 10 characters')).toBeInTheDocument();
    expect(contact).not.toHaveBeenCalled();
  });

  it('does not send with a malformed email', async () => {
    // The <form> has no noValidate, so the browser's own type="email" check
    // blocks submission before the zod message would show.
    const contact = vi.fn();
    server.use(http.post('/api/contact', contact));
    const { user } = renderWithProviders(<ContactPage />);

    await fill(user, { email: 'not-an-email' });
    await send(user);

    expect(screen.getByLabelText(/Email Address/)).toBeInvalid();
    expect(contact).not.toHaveBeenCalled();
  });

  it('sends the message and confirms receipt', async () => {
    let body: Record<string, unknown> | undefined;
    server.use(
      http.post('/api/contact', async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json({ message: 'Received' }, { status: 201 });
      }),
    );
    const { user } = renderWithProviders(<ContactPage />);

    await fill(user);
    await send(user);

    expect(await screen.findByText(/We have received your inquiry/)).toBeInTheDocument();
    expect(body).toMatchObject({ name: 'Kamala Silva', email: 'kamala@example.com', message: 'Do you deliver printed notes to Jaffna?' });
    expect(body).not.toHaveProperty('phone');
  });

  it('explains the rate limit (429) without losing the form', async () => {
    server.use(
      http.post('/api/contact', () => HttpResponse.json(makeApiError(429, 'TOO_MANY_REQUESTS', 'Rate limit exceeded'), { status: 429 })),
    );
    const { user } = renderWithProviders(<ContactPage />);

    await fill(user);
    await send(user);

    expect(await screen.findByText(/You have submitted too many messages recently/)).toBeInTheDocument();
    expect(screen.getByLabelText(/Your Message/)).toHaveValue('Do you deliver printed notes to Jaffna?');
  });

  it('shows the server message for other errors', async () => {
    server.use(
      http.post('/api/contact', () => HttpResponse.json(makeApiError(500, 'INTERNAL', 'Mail queue unavailable'), { status: 500 })),
    );
    const { user } = renderWithProviders(<ContactPage />);

    await fill(user);
    await send(user);

    expect(await screen.findByText('Mail queue unavailable')).toBeInTheDocument();
  });

  it('pre-fills name and email for a signed-in student', async () => {
    renderWithProviders(<ContactPage />, { user: makeStudent({ fullName: 'Nimal Perera', email: 'nimal@example.com' }) });

    expect(await screen.findByDisplayValue('Nimal Perera')).toBeInTheDocument();
    expect(screen.getByLabelText(/Email Address/)).toHaveValue('nimal@example.com');
  });
});
