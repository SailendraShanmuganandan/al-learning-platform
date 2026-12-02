import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { Route } from 'react-router-dom';
import { server } from '../../../test/server';
import { currentLocation, renderWithProviders } from '../../../test/render';
import {
  makeApiError,
  makeAttempt,
  makeCompletedAttempt,
  makeQuestion,
  makeResultQuestion,
  makeStudent,
} from '../../../test/factories';
import StudentQuizAttemptPage from './StudentQuizAttemptPage';

const q1 = makeQuestion({ questionId: 1, order: 1, text: 'What is 1010 in decimal?' });
const q2 = makeQuestion({ questionId: 2, order: 2, text: 'Which layer routes packets?' });

function renderAttempt(attemptId = '77') {
  return renderWithProviders(<StudentQuizAttemptPage />, {
    user: makeStudent(),
    route: `/attempts/${attemptId}`,
    path: '/attempts/:attemptId',
    routes: <Route path="/attempts/:attemptId" element={<StudentQuizAttemptPage />} />,
  });
}

describe('StudentQuizAttemptPage', () => {
  it('runs an in-progress attempt, submits it and shows the graded result', async () => {
    let submitted: unknown;
    server.use(
      http.get('/api/quiz-attempts/77', () => HttpResponse.json(makeAttempt({ questions: [q1, q2] }))),
      http.get('/api/ai/status', () => HttpResponse.json({ available: true, provider: 'mock', studentFeaturesEnabled: false })),
      http.post('/api/quiz-attempts/77/submit', async ({ request }) => {
        submitted = await request.json();
        return HttpResponse.json(
          makeCompletedAttempt([
            makeResultQuestion({ ...q1, isCorrect: true }),
            makeResultQuestion({ ...q2, isCorrect: false }),
          ]),
        );
      }),
    );
    const { user } = renderAttempt();

    expect(await screen.findByText('What is 1010 in decimal?')).toBeInTheDocument();
    expect(screen.queryByText(/Show explanation/)).not.toBeInTheDocument();

    await user.click(screen.getAllByRole('radio')[0]);
    await user.click(screen.getByRole('button', { name: /Next/ }));
    await user.click(screen.getAllByRole('radio')[1]);
    await user.click(screen.getByRole('button', { name: /Review & Submit/ }));
    await user.click(screen.getByRole('button', { name: /Submit & View Results/ }));

    expect(await screen.findByText('1 Correct')).toBeInTheDocument();
    expect(submitted).toEqual({
      answers: [
        { questionId: 1, selectedOptionId: 11 },
        { questionId: 2, selectedOptionId: 22 },
      ],
    });
  });

  it('shows results straight away for a completed attempt, with next-step actions', async () => {
    server.use(
      http.get('/api/quiz-attempts/77', () =>
        HttpResponse.json(makeCompletedAttempt([makeResultQuestion({ ...q1, isCorrect: true })])),
      ),
    );
    renderAttempt();

    expect(await screen.findByText('1 Correct')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Practise my mistakes/ })).toHaveAttribute('href', '/learning/mistakes');
    expect(screen.getByRole('link', { name: /Back to chapter/ })).toHaveAttribute('href', '/chapters/3');
  });

  it('starts another sample set from the results', async () => {
    server.use(
      http.get('/api/quiz-attempts/77', () =>
        HttpResponse.json(makeCompletedAttempt([makeResultQuestion({ ...q1, isCorrect: true })])),
      ),
      http.post('/api/quizzes/5/attempts', () => HttpResponse.json(makeAttempt({ attemptId: 78 }), { status: 201 })),
      http.get('/api/quiz-attempts/78', () => HttpResponse.json(makeAttempt({ attemptId: 78, questions: [q2] }))),
    );
    const { user } = renderAttempt();

    await user.click(await screen.findByRole('button', { name: /Try another sample set/ }));

    expect(await screen.findByText('Which layer routes packets?')).toBeInTheDocument();
    expect(currentLocation()).toBe('/attempts/78');
  });

  it("shows an error for someone else's attempt (403)", async () => {
    server.use(
      http.get('/api/quiz-attempts/77', () =>
        HttpResponse.json(makeApiError(403, 'FORBIDDEN', 'You cannot view this attempt'), { status: 403 }),
      ),
    );
    renderAttempt();

    expect(await screen.findByRole('button', { name: 'Go to Learning Center' })).toBeInTheDocument();
  });

  // BUG (TESTING_PLAN.md §7.3): a non-numeric id returns early from the effect
  // without clearing `loading`, so the spinner never stops.
  it.fails('handles a malformed attempt id instead of spinning forever [bug: loading never cleared]', async () => {
    renderAttempt('not-a-number');

    expect(await screen.findByRole('button', { name: 'Go to Learning Center' }, { timeout: 1500 })).toBeInTheDocument();
  });
});
