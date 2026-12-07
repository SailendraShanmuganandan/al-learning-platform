import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { Route } from 'react-router-dom';
import { server } from '../../../test/server';
import { currentLocation, renderWithProviders } from '../../../test/render';
import { makeAttempt, makeStudent } from '../../../test/factories';
import StudentChapterQuizStartPage from './StudentChapterQuizStartPage';

/** learning/dto/QuizAvailabilityResponse */
function availability(overrides: Record<string, unknown> = {}) {
  return {
    exists: true,
    quizId: 5,
    chapterId: 3,
    chapterName: 'Data Representation',
    title: 'Data Representation Quiz',
    status: 'PUBLISHED',
    available: true,
    unavailableReason: null,
    minEligibleQuestions: 5,
    questionsPerAttempt: 10,
    languages: [{ language: 'EN', eligibleCount: 20 }],
    defaultLanguage: 'EN',
    ...overrides,
  };
}

function renderStart(user: ReturnType<typeof makeStudent> | null = makeStudent()) {
  return renderWithProviders(<StudentChapterQuizStartPage />, {
    user,
    route: '/quizzes/5',
    path: '/quizzes/:quizId',
    routes: (
      <>
        <Route path="/attempts/:attemptId" element={<h1>Attempt page</h1>} />
        <Route path="/login" element={<h1>Login page</h1>} />
      </>
    ),
  });
}

describe('StudentChapterQuizStartPage', () => {
  it('starts a new attempt and opens it', async () => {
    let body: unknown;
    server.use(
      http.get('/api/quizzes/5', () => HttpResponse.json(availability())),
      http.post('/api/quizzes/5/attempts', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(makeAttempt({ attemptId: 90 }), { status: 201 });
      }),
    );
    const { user } = renderStart();

    await user.click(await screen.findByRole('button', { name: /Start Quiz/ }));

    expect(await screen.findByRole('heading', { name: 'Attempt page' })).toBeInTheDocument();
    expect(currentLocation()).toBe('/attempts/90');
    expect(body).toEqual({ language: 'EN' });
  });

  it('tells the student when an in-progress attempt is resumed', async () => {
    server.use(
      http.get('/api/quizzes/5', () => HttpResponse.json(availability())),
      http.post('/api/quizzes/5/attempts', () => HttpResponse.json(makeAttempt({ attemptId: 91, resumed: true }))),
    );
    const { user } = renderStart();

    await user.click(await screen.findByRole('button', { name: /Start Quiz/ }));

    expect(await screen.findByText(/Resumed existing in-progress attempt/)).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'Attempt page' }, { timeout: 3000 })).toBeInTheDocument();
  });

  it('sends a guest to login and back to this quiz', async () => {
    server.use(http.get('/api/quizzes/5', () => HttpResponse.json(availability())));
    const { user } = renderStart(null);

    await user.click(await screen.findByRole('button', { name: /Start Quiz/ }));

    expect(await screen.findByRole('heading', { name: 'Login page' })).toBeInTheDocument();
    expect(currentLocation()).toBe('/login?returnUrl=/quizzes/5');
  });

  it('explains a quiz that does not have enough approved questions yet', async () => {
    server.use(
      http.get('/api/quizzes/5', () =>
        HttpResponse.json(availability({ available: false, unavailableReason: 'NOT_ENOUGH_QUESTIONS', minEligibleQuestions: 5 })),
      ),
    );
    renderStart();

    expect(await screen.findByText('This quiz needs at least 5 approved questions before it can be attempted.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Start Quiz/ })).toBeDisabled();
  });
});
