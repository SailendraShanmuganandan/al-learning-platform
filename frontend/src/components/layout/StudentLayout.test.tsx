import { act, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { Route } from 'react-router-dom';
import { server } from '../../test/server';
import { currentLocation, renderWithProviders } from '../../test/render';
import { makeApiError, makeCartItemWire, makeCartWire, makeStudent } from '../../test/factories';
import StudentLayout from './StudentLayout';

function renderLayout(user = makeStudent()) {
  return renderWithProviders(<StudentLayout />, {
    user,
    route: '/dashboard',
    path: '/',
    routes: (
      <>
        <Route element={<StudentLayout />}>
          <Route path="/dashboard" element={<p>dashboard content</p>} />
        </Route>
        <Route path="/login" element={<p>login page</p>} />
      </>
    ),
  });
}

const banner = () => screen.findByText('Your email is not verified.');

describe('StudentLayout', () => {
  it('shows no verification banner for a verified student', async () => {
    renderLayout(makeStudent({ isEmailVerified: true }));

    await screen.findByText('dashboard content');
    expect(screen.queryByText('Your email is not verified.')).not.toBeInTheDocument();
  });

  it('shows the verification banner and resends the link for an unverified student', async () => {
    const resend = vi.fn(() => HttpResponse.json({ message: 'Verification email sent.' }));
    server.use(http.post('/api/auth/resend-verification', resend));
    const { user } = renderLayout(makeStudent({ isEmailVerified: false }));

    await banner();
    await user.click(screen.getByRole('button', { name: 'Resend verification link' }));

    expect(await screen.findByText('Verification email sent.')).toBeInTheDocument();
    expect(resend).toHaveBeenCalledTimes(1);
  });

  it('tells the student when resending fails', async () => {
    server.use(
      http.post('/api/auth/resend-verification', () =>
        HttpResponse.json(makeApiError(429, 'TOO_MANY_REQUESTS', 'Slow down'), { status: 429 }),
      ),
    );
    const { user } = renderLayout(makeStudent({ isEmailVerified: false }));

    await banner();
    await user.click(screen.getByRole('button', { name: 'Resend verification link' }));

    expect(await screen.findByText('Failed to send verification email. Please try again.')).toBeInTheDocument();
  });

  it('explains a blocked action when any API call reports EMAIL_NOT_VERIFIED', async () => {
    renderLayout(makeStudent({ isEmailVerified: false }));
    await banner();

    act(() => {
      window.dispatchEvent(
        new CustomEvent('al:email-not-verified', { detail: { message: 'Verify your email to start assessments.' } }),
      );
    });

    expect(await screen.findByRole('heading', { name: 'Email Verification Required' })).toBeInTheDocument();
    expect(screen.getByText('Verify your email to start assessments.')).toBeInTheDocument();
  });

  it('shows the cart count from the cart', async () => {
    server.use(http.get('/api/cart', () => HttpResponse.json(makeCartWire([makeCartItemWire({ quantity: 3 })]))));
    renderLayout();

    const cartLink = await screen.findByRole('link', { name: 'Shopping Cart' });
    expect(await within(cartLink).findByText('3')).toBeInTheDocument();
  });

  it('signs out from the user menu: clears the session and goes to /login', async () => {
    const { user } = renderLayout();
    await screen.findByText('dashboard content');

    const menuButton = screen.getAllByRole('button').find(b => b.getAttribute('aria-haspopup') === 'true')!;
    await user.click(menuButton);
    await user.click(screen.getByRole('menuitem', { name: /Sign out/ }));

    expect(await screen.findByText('login page')).toBeInTheDocument();
    expect(currentLocation()).toBe('/login');
    expect(sessionStorage.getItem('al_session_token')).toBeNull();
  });
});
