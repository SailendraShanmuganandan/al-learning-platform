import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeStudent } from '../../test/factories';
import DashboardPage from './DashboardPage';

const advice = {
  adviceText: 'Focus on binary conversions this week.',
  recommendedItems: [],
  generatedAt: '2026-11-30T08:00:00Z',
};

describe('DashboardPage', () => {
  it('greets the student by first name', async () => {
    server.use(http.get('/api/me/study-advice', () => new HttpResponse(null, { status: 204 })));
    renderWithProviders(<DashboardPage />, { user: makeStudent({ fullName: 'Nimal Perera' }) });

    expect(await screen.findByRole('heading', { name: 'Welcome back, Nimal!' })).toBeInTheDocument();
  });

  it('shows the AI study advice card when the backend returns advice (student AI features on)', async () => {
    server.use(http.get('/api/me/study-advice', () => HttpResponse.json(advice)));
    renderWithProviders(<DashboardPage />, { user: makeStudent() });

    expect(await screen.findByText('Focus on binary conversions this week.')).toBeInTheDocument();
  });

  it('hides the advice card when student AI features are off (204 No Content)', async () => {
    const adviceCall = vi.fn(() => new HttpResponse(null, { status: 204 }));
    server.use(http.get('/api/me/study-advice', adviceCall));
    renderWithProviders(<DashboardPage />, { user: makeStudent() });

    await screen.findByRole('heading', { name: /Welcome back/ });
    await vi.waitFor(() => expect(adviceCall).toHaveBeenCalled());
    expect(screen.queryByText(advice.adviceText)).not.toBeInTheDocument();
  });

  it('hides the advice card when the advice call fails', async () => {
    server.use(http.get('/api/me/study-advice', () => new HttpResponse(null, { status: 503 })));
    renderWithProviders(<DashboardPage />, { user: makeStudent() });

    await screen.findByRole('heading', { name: /Welcome back/ });
    expect(screen.queryByText(advice.adviceText)).not.toBeInTheDocument();
  });

  it('does not request advice for an unverified student', async () => {
    const adviceCall = vi.fn(() => HttpResponse.json(advice));
    server.use(http.get('/api/me/study-advice', adviceCall));
    renderWithProviders(<DashboardPage />, { user: makeStudent({ isEmailVerified: false }) });

    await screen.findByRole('heading', { name: /Welcome back/ });
    expect(adviceCall).not.toHaveBeenCalled();
  });
});
