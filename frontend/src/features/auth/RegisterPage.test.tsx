import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError, makeStudent } from '../../test/factories';
import { siteConfig } from '../../config/siteConfig';
import RegisterPage from './RegisterPage';

type Events = ReturnType<typeof renderWithProviders>['user'];

const renderRegister = () => renderWithProviders(<RegisterPage />, { route: '/register', path: '/register' });

async function fillValidForm(user: Events, overrides: { phone?: string; password?: string } = {}) {
  await user.type(screen.getByLabelText('Full Name'), 'Nimal Perera');
  await user.type(screen.getByLabelText('Email'), 'nimal@example.com');
  await user.type(screen.getByLabelText('Password'), overrides.password ?? 'Secret#123');
  if (overrides.phone) await user.type(screen.getByLabelText(/^Phone/), overrides.phone);
}

const termsCheckbox = () => screen.getByRole('checkbox', { name: /I agree to the Terms of Service and Privacy Policy/ });
const submit = (user: Events) => user.click(screen.getByRole('button', { name: 'Create Account' }));

describe('RegisterPage', () => {
  it('shows required-field errors and does not call the API', async () => {
    const registerSpy = vi.fn();
    server.use(http.post('/api/auth/register', registerSpy));
    const { user } = renderRegister();

    await submit(user);

    expect(await screen.findByText('Full name is required')).toBeInTheDocument();
    expect(screen.getByText('Email is required')).toBeInTheDocument();
    expect(screen.getByText('Password must be at least 8 characters')).toBeInTheDocument();
    expect(screen.getByText('You must accept the Terms of Service and Privacy Policy to register')).toBeInTheDocument();
    expect(registerSpy).not.toHaveBeenCalled();
  });

  it('requires the terms checkbox even when everything else is valid', async () => {
    const registerSpy = vi.fn();
    server.use(http.post('/api/auth/register', registerSpy));
    const { user } = renderRegister();

    await fillValidForm(user);
    await submit(user);

    expect(await screen.findByText('You must accept the Terms of Service and Privacy Policy to register')).toBeInTheDocument();
    expect(termsCheckbox()).toHaveAttribute('aria-invalid', 'true');
    expect(registerSpy).not.toHaveBeenCalled();
  });

  it('links the terms and privacy policy from the checkbox label', () => {
    renderRegister();
    expect(screen.getByRole('link', { name: 'Terms of Service' })).toHaveAttribute('href', '/terms');
    expect(screen.getByRole('link', { name: 'Privacy Policy' })).toHaveAttribute('href', '/privacy');
  });

  it.each([
    ['Secret123', 'no special character'],
    ['secret#123', 'no uppercase letter'],
    ['SECRET#123', 'no lowercase letter'],
    ['Secret#abc', 'no number'],
  ])('rejects the weak password %s (%s)', async password => {
    const { user } = renderRegister();

    await fillValidForm(user, { password });
    await user.click(termsCheckbox());
    await submit(user);

    expect(
      await screen.findByText('Password must contain an uppercase letter, lowercase letter, number, and special character'),
    ).toBeInTheDocument();
  });

  it('rejects a phone number that is not E.164', async () => {
    const { user } = renderRegister();

    await fillValidForm(user, { phone: '0771234567' });
    await user.click(termsCheckbox());
    await submit(user);

    expect(await screen.findByText('Phone must be in E.164 format (e.g. +1234567890)')).toBeInTheDocument();
  });

  it('submits acceptTerms=true with the current terms version, omitting a blank phone', async () => {
    let body: Record<string, unknown> | undefined;
    server.use(
      http.post('/api/auth/register', async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json(makeStudent({ isEmailVerified: false }), { status: 201 });
      }),
    );
    const { user } = renderRegister();

    await fillValidForm(user);
    await user.click(termsCheckbox());
    await submit(user);

    expect(await screen.findByRole('heading', { name: 'Check your email to verify your account' })).toBeInTheDocument();
    expect(body).toEqual({
      fullName: 'Nimal Perera',
      email: 'nimal@example.com',
      password: 'Secret#123',
      acceptTerms: true,
      termsVersion: siteConfig.termsVersion,
    });
    expect(screen.getByText('nimal@example.com')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Proceed to Sign In/ })).toHaveAttribute('href', '/login');
  });

  it('sends a valid E.164 phone number', async () => {
    let body: Record<string, unknown> | undefined;
    server.use(
      http.post('/api/auth/register', async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json(makeStudent(), { status: 201 });
      }),
    );
    const { user } = renderRegister();

    await fillValidForm(user, { phone: '+94771234567' });
    await user.click(termsCheckbox());
    await submit(user);

    await screen.findByRole('heading', { name: 'Check your email to verify your account' });
    expect(body).toMatchObject({ phone: '+94771234567' });
  });

  it('shows the server message for a duplicate email (409) and keeps the form', async () => {
    server.use(
      http.post('/api/auth/register', () =>
        HttpResponse.json(makeApiError(409, 'EMAIL_ALREADY_EXISTS', 'An account with this email already exists'), {
          status: 409,
        }),
      ),
    );
    const { user } = renderRegister();

    await fillValidForm(user);
    await user.click(termsCheckbox());
    await submit(user);

    expect(await screen.findByText('An account with this email already exists')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Create Account' })).toBeEnabled();
  });
});
