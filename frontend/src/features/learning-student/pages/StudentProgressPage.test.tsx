import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { makeApiError, makeStudent } from '../../../test/factories';
import StudentProgressPage from './StudentProgressPage';

const summary = {
  totalChapters: 3,
  participatingChapters: 2,
  assessedChapters: 2,
  weakCount: 1,
  developingCount: 0,
  strongCount: 1,
  notEnoughDataCount: 1,
  coveragePercent: 67,
  averagePercent: 61,
};

function chapter(overrides: Record<string, unknown>) {
  return {
    chapterId: 3,
    chapterName: 'Data Representation',
    chapterOrder: 1,
    state: 'STRONG',
    level: 'STRONG',
    answerCount: 25,
    accuracy: 0.88,
    percent: 88,
    trend: 'IMPROVING',
    quizAvailable: true,
    quizId: 5,
    ...overrides,
  };
}

/** learning/dto/SyllabusProgressResponse */
const progress = {
  overall: summary,
  subjects: [
    {
      subjectId: 1,
      subjectName: 'ICT',
      summary,
      chapters: [
        chapter({}),
        chapter({ chapterId: 4, chapterName: 'Networking', chapterOrder: 2, state: 'WEAK', level: 'WEAK', percent: 34, accuracy: 0.34, trend: 'DECLINING', quizId: 6 }),
        chapter({ chapterId: 5, chapterName: 'Databases', chapterOrder: 3, state: 'INSUFFICIENT_DATA', level: 'INSUFFICIENT_DATA', answerCount: 2, percent: null, accuracy: null, trend: null }),
      ],
    },
  ],
};

function row(chapterName: string) {
  let el: HTMLElement | null = screen.getByRole('link', { name: chapterName });
  while (el && !within(el).queryByText(/questions answered/)) el = el.parentElement;
  while (el && within(el).queryAllByTitle(/Strong|Developing|Needs Practice|Not enough data yet|No quiz yet/).length === 0) el = el.parentElement;
  return el!;
}

describe('StudentProgressPage (syllabus progress map)', () => {
  it('shows each chapter with its level badge', async () => {
    server.use(http.get('/api/me/progress', () => HttpResponse.json(progress)));
    renderWithProviders(<StudentProgressPage />, { user: makeStudent() });

    await screen.findByRole('heading', { name: 'ICT' });
    expect(within(row('Data Representation')).getByText('Strong')).toBeInTheDocument();
    expect(within(row('Data Representation')).getByText('88%')).toBeInTheDocument();
    expect(within(row('Networking')).getByText('Needs Practice')).toBeInTheDocument();
  });

  it('shows the neutral "Not enough data yet" state rather than a weak score for new chapters', async () => {
    server.use(http.get('/api/me/progress', () => HttpResponse.json(progress)));
    renderWithProviders(<StudentProgressPage />, { user: makeStudent() });

    await screen.findByRole('heading', { name: 'ICT' });
    const databases = row('Databases');
    expect(within(databases).getByText('Not enough data yet')).toBeInTheDocument();
    expect(within(databases).queryByText('Needs Practice')).not.toBeInTheDocument();
    expect(within(databases).queryByText(/%$/)).not.toBeInTheDocument();
  });

  it('offers a practice shortcut only for weak chapters with a quiz', async () => {
    server.use(http.get('/api/me/progress', () => HttpResponse.json(progress)));
    renderWithProviders(<StudentProgressPage />, { user: makeStudent() });

    await screen.findByRole('heading', { name: 'ICT' });
    expect(within(row('Networking')).getByRole('link', { name: /Practise/ })).toHaveAttribute('href', '/quizzes/6');
    expect(within(row('Data Representation')).queryByRole('link', { name: /Practise/ })).not.toBeInTheDocument();
  });

  it('shows an error when progress cannot be loaded', async () => {
    server.use(
      http.get('/api/me/progress', () => HttpResponse.json(makeApiError(500, 'INTERNAL', 'Progress service down'), { status: 500 })),
    );
    renderWithProviders(<StudentProgressPage />, { user: makeStudent() });

    expect(await screen.findByText('Progress service down')).toBeInTheDocument();
  });
});
