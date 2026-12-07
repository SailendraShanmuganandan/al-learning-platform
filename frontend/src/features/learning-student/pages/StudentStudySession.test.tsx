import { act, screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { Route } from 'react-router-dom';
import { server } from '../../../test/server';
import { currentLocation, renderWithProviders } from '../../../test/render';
import { makeApiError, makePage, makeStudent, makeStudySession, makeSubject } from '../../../test/factories';
import StudentStudySessionStartPage from './StudentStudySessionStartPage';
import StudentStudySessionDetailPage from './StudentStudySessionDetailPage';

describe('StudentStudySessionStartPage', () => {
  function renderStart() {
    server.use(
      http.get('/api/subjects', () => HttpResponse.json([makeSubject({ subjectId: 1, name: 'ICT' })])),
      http.get('/api/me/study-sessions', () => HttpResponse.json(makePage([]))),
    );
    return renderWithProviders(<StudentStudySessionStartPage />, {
      user: makeStudent(),
      route: '/learning/study',
      path: '/learning/study',
      routes: <Route path="/learning/study/:sessionId" element={<h1>Session page</h1>} />,
    });
  }

  it('starts a session with the chosen duration, subject and language', async () => {
    let body: unknown;
    server.use(
      http.post('/api/me/study-sessions', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeStudySession({ sessionId: 9 }), { status: 201 });
      }),
    );
    const { user } = renderStart();

    await user.click(await screen.findByRole('button', { name: /30 Minutes/ }));
    await user.selectOptions(await screen.findByLabelText(/Subject|Focus/i), '1');
    await user.selectOptions(screen.getByLabelText(/Language/i), 'SI');
    await user.click(screen.getByRole('button', { name: /Start 30-Minute Session/ }));

    expect(await screen.findByRole('heading', { name: 'Session page' })).toBeInTheDocument();
    expect(currentLocation()).toBe('/learning/study/9');
    expect(body).toEqual({ durationMinutes: 30, subjectId: 1, language: 'SI' });
  });

  it('shows why a session could not start', async () => {
    server.use(
      http.post('/api/me/study-sessions', () =>
        HttpResponse.json(makeApiError(409, 'NOT_ENOUGH_QUESTIONS', 'Not enough', { code: 'NOT_ENOUGH_QUESTIONS' }), {
          status: 409,
        }),
      ),
    );
    const { user } = renderStart();

    await user.click(await screen.findByRole('button', { name: /Start 20-Minute Session/ }));

    expect(await screen.findByText(/there aren't enough questions available/)).toBeInTheDocument();
  });
});

describe('StudentStudySessionDetailPage', () => {
  function renderDetail(session = makeStudySession(), fakeTimers = false) {
    server.use(http.get('/api/me/study-sessions/9', () => HttpResponse.json(session)));
    return renderWithProviders(<StudentStudySessionDetailPage />, {
      user: makeStudent(),
      route: '/learning/study/9',
      path: '/learning/study/:sessionId',
      routes: <Route path="/learning/study" element={<h1>Study start</h1>} />,
      advanceTimers: fakeTimers ? ms => vi.advanceTimersByTime(ms) : undefined,
    });
  }

  it('counts down and announces milestones for screen readers', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true, toFake: ['setInterval', 'clearInterval'] });
    renderDetail(makeStudySession({ remainingSeconds: 301 }), true);

    expect(await screen.findByText('5:01')).toBeInTheDocument();

    await act(() => vi.advanceTimersByTimeAsync(1000));
    expect(screen.getByText('5:00')).toBeInTheDocument();

    await act(() => vi.advanceTimersByTimeAsync(1000));
    expect(screen.getByText('5 minutes remaining in your study session.')).toBeInTheDocument();
  });

  it("switches to Time's up when the clock runs out", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true, toFake: ['setInterval', 'clearInterval'] });
    renderDetail(makeStudySession({ remainingSeconds: 2 }), true);
    await screen.findByText('0:02');

    await act(() => vi.advanceTimersByTimeAsync(3000));

    expect(screen.getAllByText("Time's up").length).toBeGreaterThan(0);
  });

  it('marks a resource item done', async () => {
    const complete = vi.fn(() => new HttpResponse(null, { status: 204 }));
    server.use(http.patch('/api/me/study-sessions/9/items/1/complete', complete));
    const { user } = renderDetail();

    expect(await screen.findByText('0 of 2 items complete')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Mark as done' }));

    expect(await screen.findByText('1 of 2 items complete')).toBeInTheDocument();
    expect(complete).toHaveBeenCalledTimes(1);
  });

  it('links to the question practice attempt', async () => {
    renderDetail();

    expect(await screen.findByRole('link', { name: /Start Question Practice/ })).toHaveAttribute('href', '/attempts/77');
  });

  it('abandons only after confirmation, then returns to the start page', async () => {
    const abandon = vi.fn(() => HttpResponse.json(makeStudySession({ status: 'ABANDONED' })));
    server.use(http.post('/api/me/study-sessions/9/abandon', abandon));
    const { user } = renderDetail();

    await user.click(await screen.findByRole('button', { name: /Abandon session/ }));
    expect(screen.getByRole('heading', { name: 'Abandon Study Session?' })).toBeInTheDocument();
    expect(abandon).not.toHaveBeenCalled();

    await user.click(screen.getByRole('button', { name: 'Yes, Abandon' }));

    expect(await screen.findByRole('heading', { name: 'Study start' })).toBeInTheDocument();
    expect(abandon).toHaveBeenCalledTimes(1);
  });

  it('shows an ended session without actions', async () => {
    renderDetail(makeStudySession({ status: 'ABANDONED', remainingSeconds: 0 }));

    expect(await screen.findByRole('heading', { name: 'This session has ended' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Start Question Practice/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Mark as done' })).not.toBeInTheDocument();
  });
});
