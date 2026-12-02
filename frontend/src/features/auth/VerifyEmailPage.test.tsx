import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError } from '../../test/factories';
import VerifyEmailPage from './VerifyEmailPage';

const renderVerify = (route: string) => renderWithProviders(<VerifyEmailPage />, { route, path: '/verify-email' });

describe('VerifyEmailPage', () => {
  it('verifies the token once and shows success', async () => {
    const verify = vi.fn(({ request }: { request: Request }) => {
      expect(new URL(request.url).searchParams.get('token')).toBe('tok-123');
      return HttpResponse.json({ message: 'Email verified successfully.' });
    });
    server.use(http.get('/api/auth/verify-email', verify));

    renderVerify('/verify-email?token=tok-123');

    expect(screen.getByText('Verifying your email...')).toBeInTheDocument();
    expect(await screen.findByText('Email Verified!')).toBeInTheDocument();
    expect(screen.getByText('Email verified successfully.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Proceed to Login/ })).toHaveAttribute('href', '/login');
    expect(verify).toHaveBeenCalledTimes(1);
  });

  it('shows the backend reason for an expired or used link', async () => {
    server.use(
      http.get('/api/auth/verify-email', () =>
        HttpResponse.json(makeApiError(400, 'BAD_REQUEST', 'Verification link has expired.'), { status: 400 }),
      ),
    );

    renderVerify('/verify-email?token=old');

    expect(await screen.findByText('Verification Failed')).toBeInTheDocument();
    expect(screen.getByText('Verification link has expired.')).toBeInTheDocument();
  });

  it('explains a link with no token without calling the API', async () => {
    renderVerify('/verify-email');

    expect(await screen.findByText('Verification Failed')).toBeInTheDocument();
    expect(screen.getByText(/No verification token was provided/)).toBeInTheDocument();
  });
});
