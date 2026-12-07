import { Component, type ReactNode } from 'react';
import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { Route } from 'react-router-dom';
import { server } from '../../../test/server';
import { currentLocation, renderWithProviders } from '../../../test/render';
import { makeApiError, makeStudent } from '../../../test/factories';
import StudentDiagnosticPage from './StudentDiagnosticPage';
import StudentOverallQuizPage from './StudentOverallQuizPage';

/** Real wire shape: AssessmentController returns List<SubjectAvailableChaptersDto>. */
const availableChaptersWire = [
  {
    subjectId: 1,
    subjectName: 'ICT',
    chapters: [
      { chapterId: 3, name: 'Data Representation', chapterOrder: 1, eligibleCount: 12 },
      { chapterId: 4, name: 'Networking', chapterOrder: 2, eligibleCount: 8 },
    ],
  },
];

const runnerRoute = <Route path="/assessments/:assessmentId" element={<h1>Assessment runner</h1>} />;

describe('StudentOverallQuizPage', () => {
  it('starts an all-subjects overall quiz and opens the runner', async () => {
    let body: unknown;
    server.use(
      http.post('/api/diagnostic-assessments', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({ assessmentId: 12 }, { status: 201 });
      }),
    );
    const { user } = renderWithProviders(<StudentOverallQuizPage />, { user: makeStudent(), routes: runnerRoute });

    await user.click(await screen.findByRole('button', { name: /Start Overall Quiz/ }));

    expect(await screen.findByRole('heading', { name: 'Assessment runner' })).toBeInTheDocument();
    expect(currentLocation()).toBe('/assessments/12');
    expect(body).toEqual({ assessmentType: 'OVERALL_QUIZ', scopeType: 'ALL_SUBJECTS', language: 'EN' });
  });

  it('requires a verified email', async () => {
    renderWithProviders(<StudentOverallQuizPage />, { user: makeStudent({ isEmailVerified: false }) });

    expect(await screen.findByText(/You must verify your email before starting official assessments/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Start Overall Quiz/ })).toBeDisabled();
  });

  it('explains when there are not enough questions yet', async () => {
    server.use(
      http.post('/api/diagnostic-assessments', () =>
        HttpResponse.json(makeApiError(409, 'NOT_ENOUGH_QUESTIONS', 'x', { code: 'NOT_ENOUGH_QUESTIONS' }), { status: 409 }),
      ),
    );
    const { user } = renderWithProviders(<StudentOverallQuizPage />, { user: makeStudent() });

    await user.click(await screen.findByRole('button', { name: /Start Overall Quiz/ }));

    expect(await screen.findByText(/there aren't enough questions available/)).toBeInTheDocument();
  });
});

/**
 * Contains a render crash so a known-bug test fails on its assertion instead of
 * leaking an uncaught exception into the run (which would fail CI).
 */
class CrashBoundary extends Component<{ children: ReactNode }, { crashed: boolean }> {
  state = { crashed: false };
  static getDerivedStateFromError() {
    return { crashed: true };
  }
  render() {
    return this.state.crashed ? <p>page crashed</p> : this.props.children;
  }
}

const diagnosticPage = (
  <CrashBoundary>
    <StudentDiagnosticPage />
  </CrashBoundary>
);

describe('StudentDiagnosticPage', () => {
  beforeEach(() => {
    // React logs errors caught by a boundary; keep the output readable.
    vi.spyOn(console, 'error').mockImplementation(() => {});
  });

  // Same bug as below: with the real response shape the page throws while
  // rendering ("Cannot read properties of undefined (reading 'reduce')"), so
  // not even "Skip for now" is reachable.
  it.fails('lets a student skip and remembers the choice [bug: page crashes on real response]', async () => {
    server.use(http.get('/api/assessments/available-chapters', () => HttpResponse.json(availableChaptersWire)));
    const { user } = renderWithProviders(diagnosticPage, {
      user: makeStudent({ userId: 7 }),
      routes: <Route path="/learning" element={<h1>Learning center</h1>} />,
    });

    await user.click(await screen.findByRole('button', { name: 'Skip for now' }));

    expect(await screen.findByRole('heading', { name: 'Learning center' })).toBeInTheDocument();
    expect(localStorage.getItem('al_onboarding_skipped_7')).toBe('true');
  });

  // BUG (found while testing): the backend returns
  // List<SubjectAvailableChaptersDto> ([{ subjectId, subjectName, chapters: [...] }]),
  // but the page reads `res.chapters` from a single object. With real data the
  // chapter list never loads and the diagnostic can't be started.
  it.fails('loads the real available-chapters response and starts a diagnostic [bug: response shape]', async () => {
    let body: unknown;
    server.use(
      http.get('/api/assessments/available-chapters', () => HttpResponse.json(availableChaptersWire)),
      http.post('/api/diagnostic-assessments', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({ assessmentId: 13 }, { status: 201 });
      }),
    );
    const { user } = renderWithProviders(diagnosticPage, { user: makeStudent(), routes: runnerRoute });

    await user.click(await screen.findByRole('button', { name: /Begin Assessment/ }, { timeout: 2000 }));

    expect(await screen.findByRole('heading', { name: 'Assessment runner' })).toBeInTheDocument();
    expect(body).toMatchObject({ assessmentType: 'INITIAL_DIAGNOSTIC', scopeType: 'ALL_SUBJECTS' });
  });
});
