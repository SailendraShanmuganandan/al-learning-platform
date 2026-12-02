import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { Route } from 'react-router-dom';
import { server } from '../../../test/server';
import { currentLocation, renderWithProviders } from '../../../test/render';
import { makeApiError, makeAttempt, makeMistake, makePage, makeStudent } from '../../../test/factories';
import StudentMistakesPage from './StudentMistakesPage';

function summary(overrides: Record<string, unknown> = {}) {
  return {
    activeCount: 2,
    practiceableCount: 2,
    masteredCount: 1,
    totalMistakes: 3,
    byChapter: [
      { chapterId: 3, chapterName: 'Data Representation', subjectId: 1, subjectName: 'ICT', activeCount: 2, practiceableCount: 2, masteredCount: 1 },
    ],
    ...overrides,
  };
}

function serveMistakes(opts: { summary?: ReturnType<typeof summary>; list?: unknown[] } = {}) {
  const listRequests: URLSearchParams[] = [];
  server.use(
    http.get('/api/me/mistakes/summary', () => HttpResponse.json(opts.summary ?? summary())),
    http.get('/api/me/mistakes', ({ request }) => {
      listRequests.push(new URL(request.url).searchParams);
      return HttpResponse.json(
        makePage(opts.list ?? [makeMistake({ questionText: 'Convert 1010 to decimal' }), makeMistake({ questionText: 'Define a router' })]),
      );
    }),
  );
  return listRequests;
}

function renderMistakes(route = '/learning/mistakes') {
  return renderWithProviders(<StudentMistakesPage />, {
    user: makeStudent(),
    route,
    path: '/learning/mistakes',
    routes: <Route path="/attempts/:attemptId" element={<h1>Practice attempt</h1>} />,
  });
}

describe('StudentMistakesPage', () => {
  it('lists active mistakes with the practiceable count', async () => {
    const requests = serveMistakes();
    renderMistakes();

    expect(await screen.findByText('Convert 1010 to decimal')).toBeInTheDocument();
    expect(screen.getByText('Define a router')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Practise My Mistakes \(2\)/ })).toBeEnabled();
    expect(requests[0].get('status')).toBe('ACTIVE');
  });

  it('starts a 10-question practice across all chapters and opens the attempt', async () => {
    serveMistakes();
    let body: unknown;
    server.use(
      http.post('/api/me/mistakes/practice', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeAttempt({ attemptId: 88, attemptType: 'MISTAKE_PRACTICE' }), { status: 201 });
      }),
    );
    const { user } = renderMistakes();

    await user.click(await screen.findByRole('button', { name: /Practise My Mistakes/ }));

    expect(await screen.findByRole('heading', { name: 'Practice attempt' })).toBeInTheDocument();
    expect(currentLocation()).toBe('/attempts/88');
    expect(body).toEqual({ chapterId: null, subjectId: null, count: 10 });
  });

  it('practises one chapter from the by-chapter table', async () => {
    serveMistakes();
    let body: unknown;
    server.use(
      http.post('/api/me/mistakes/practice', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeAttempt({ attemptId: 89 }), { status: 201 });
      }),
    );
    const { user } = renderMistakes();

    await screen.findByText('Mistakes by Chapter');
    await user.click(screen.getByRole('button', { name: 'Practise' }));

    await screen.findByRole('heading', { name: 'Practice attempt' });
    expect(body).toMatchObject({ chapterId: 3 });
  });

  it('cannot start practice when nothing is practiceable', async () => {
    serveMistakes({ summary: summary({ activeCount: 0, practiceableCount: 0, byChapter: [] }), list: [] });
    renderMistakes();

    expect(await screen.findByRole('button', { name: /Practise My Mistakes \(0\)/ })).toBeDisabled();
    expect(screen.getByText('No active mistakes')).toBeInTheDocument();
  });

  it('filters to mastered mistakes', async () => {
    const requests = serveMistakes();
    const { user } = renderMistakes();
    await screen.findByText('Convert 1010 to decimal');

    await user.click(screen.getByRole('button', { name: /Mastered \(1\)/ }));

    await vi.waitFor(() => expect(requests.at(-1)?.get('status')).toBe('MASTERED'));
    expect(currentLocation()).toContain('status=MASTERED');
  });

  it('explains when the server has nothing to practise', async () => {
    serveMistakes();
    server.use(
      http.post('/api/me/mistakes/practice', () =>
        HttpResponse.json(makeApiError(409, 'NO_MISTAKES_TO_PRACTICE', 'none', { code: 'NO_MISTAKES_TO_PRACTICE' }), { status: 409 }),
      ),
    );
    const { user } = renderMistakes();

    await user.click(await screen.findByRole('button', { name: /Practise My Mistakes/ }));

    expect(await screen.findByText(/You currently have no active mistakes ready for practice/)).toBeInTheDocument();
  });
});
