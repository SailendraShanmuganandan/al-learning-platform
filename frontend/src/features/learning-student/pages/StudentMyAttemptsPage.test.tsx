import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { makeStudent } from '../../../test/factories';
import StudentMyAttemptsPage from './StudentMyAttemptsPage';

/** Real wire shape: { attempts: Page<...>, summary: MyAttemptsSummary }. */
function attemptsWire(content: object[]) {
  return {
    attempts: { content, totalElements: content.length, totalPages: content.length ? 1 : 0, size: 10, number: 0 },
    summary: {
      attemptCount: content.length,
      bestPercentage: content.length ? 80 : null,
      latestPercentage: content.length ? 80 : null,
      averagePercentage: content.length ? 65 : null,
    },
  };
}

const completedAttempt = {
  attemptId: 21,
  score: 8,
  totalMarks: 10,
  percentage: 80,
  startedAt: '2026-12-10T10:00:00Z',
  completedAt: '2026-12-10T10:12:00Z',
};

describe('StudentMyAttemptsPage', () => {
  it('lists attempts across all quizzes when opened from the sidebar (no quiz id)', async () => {
    server.use(
      http.get('/api/me/quiz-attempts', () =>
        HttpResponse.json(
          attemptsWire([{ ...completedAttempt, quizId: 5, chapterId: 3, chapterName: 'Networking', subjectName: 'ICT' }]),
        ),
      ),
    );
    renderWithProviders(<StudentMyAttemptsPage />, { route: '/my-quizzes', user: makeStudent() });

    expect(await screen.findByText('ICT · Networking')).toBeInTheDocument();
    expect(screen.getByText('8 / 10 marks')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /View Results/ })).toHaveAttribute('href', '/attempts/21');
    expect(screen.queryByText('Unfinished')).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Take Quiz Again/ })).not.toBeInTheDocument();
  });

  it('shows an empty state instead of loading forever when there are no attempts', async () => {
    server.use(http.get('/api/me/quiz-attempts', () => HttpResponse.json(attemptsWire([]))));
    renderWithProviders(<StudentMyAttemptsPage />, { route: '/my-quizzes', user: makeStudent() });

    expect(await screen.findByText('No quiz attempts yet')).toBeInTheDocument();
    expect(screen.queryByText(/Loading your attempts history/)).not.toBeInTheDocument();
  });

  it('shows one quiz’s attempts and summary stats', async () => {
    server.use(http.get('/api/quizzes/5/my-attempts', () => HttpResponse.json(attemptsWire([completedAttempt]))));
    renderWithProviders(<StudentMyAttemptsPage />, {
      route: '/quizzes/5/my-attempts',
      path: '/quizzes/:quizId/my-attempts',
      user: makeStudent(),
    });

    expect(await screen.findByText('Attempt #21')).toBeInTheDocument();
    expect(screen.getByText('65%')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Take Quiz Again/ })).toHaveAttribute('href', '/quizzes/5');
  });

  it('shows an error for an invalid quiz id', async () => {
    renderWithProviders(<StudentMyAttemptsPage />, {
      route: '/quizzes/abc/my-attempts',
      path: '/quizzes/:quizId/my-attempts',
      user: makeStudent(),
    });

    expect(await screen.findByText('This quiz link is not valid.')).toBeInTheDocument();
  });
});
