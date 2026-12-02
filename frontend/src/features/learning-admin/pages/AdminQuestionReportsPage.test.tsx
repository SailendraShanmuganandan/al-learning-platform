import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { makeAdmin, makeApiError, makePage, makeSubject } from '../../../test/factories';
import AdminQuestionReportsPage from './AdminQuestionReportsPage';

/** learning/dto/QuestionReportAdminResponse (reporter is a nested object on the wire). */
function report(overrides: Record<string, unknown> = {}) {
  return {
    reportId: 61,
    questionId: 300,
    questionText: 'Which layer routes packets?',
    questionStatus: 'APPROVED',
    chapterId: 3,
    chapterName: 'Networking',
    reason: 'WRONG_ANSWER',
    comment: 'The key says transport layer',
    status: 'OPEN',
    reporter: { userId: 7, fullName: 'Nimal Perera' },
    createdAt: '2026-11-20T10:00:00Z',
    resolvedBy: null,
    resolvedAt: null,
    ...overrides,
  };
}

function serveReports(content: unknown[]) {
  const requests: URLSearchParams[] = [];
  server.use(
    http.get('/api/admin/subjects', () => HttpResponse.json([makeSubject()])),
    http.get('/api/admin/subjects/1/chapters', () => HttpResponse.json([])),
    http.get('/api/admin/question-reports', ({ request }) => {
      const params = new URL(request.url).searchParams;
      if (params.get('size') === '1') return HttpResponse.json(makePage([]));
      requests.push(params);
      return HttpResponse.json(makePage(content));
    }),
  );
  return requests;
}

const renderReports = (route = '/admin/question-reports') =>
  renderWithProviders(<AdminQuestionReportsPage />, { user: makeAdmin(), route, path: '/admin/question-reports' });

describe('AdminQuestionReportsPage', () => {
  it('lists open reports by default with question, reason and comment', async () => {
    const requests = serveReports([report()]);
    renderReports();

    expect(await screen.findByText('Which layer routes packets?')).toBeInTheDocument();
    expect(screen.getByText(/The key says transport layer/)).toBeInTheDocument();
    expect(requests[0].get('status')).toBe('OPEN');
  });

  // BUG (found while testing): the page renders rep.reporterName, but the backend
  // sends reporter: { userId, fullName }, so the reporter column is always blank.
  it.fails('shows who reported the question [bug: reads reporterName]', async () => {
    serveReports([report()]);
    renderReports();

    expect(await screen.findByText('Nimal Perera')).toBeInTheDocument();
  });

  it('shows an empty state', async () => {
    serveReports([]);
    renderReports();

    expect(await screen.findByText('No reports found')).toBeInTheDocument();
  });

  it('filters by status', async () => {
    const requests = serveReports([report()]);
    const { user } = renderReports();
    await screen.findByText('Which layer routes packets?');

    await user.selectOptions(screen.getByDisplayValue('Open (Default)'), 'RESOLVED');

    await vi.waitFor(() => expect(requests.at(-1)!.get('status')).toBe('RESOLVED'));
  });

  it.each([
    ['Resolve', 'RESOLVED'],
    ['Dismiss', 'DISMISSED'],
  ])('%s a report after confirming', async (action, status) => {
    serveReports([report()]);
    let body: unknown;
    server.use(
      http.patch('/api/admin/question-reports/61/status', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(report({ status }));
      }),
    );
    const { user } = renderReports();

    await user.click(await screen.findByRole('button', { name: action }));
    expect(screen.getByText(`${action} Report #61?`)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: `Yes, mark as ${status}` }));

    await vi.waitFor(() => expect(body).toEqual({ status }));
  });

  it('shows the API error', async () => {
    serveReports([]);
    server.use(
      http.get('/api/admin/question-reports', ({ request }) =>
        new URL(request.url).searchParams.get('size') === '1'
          ? HttpResponse.json(makePage([]))
          : HttpResponse.json(makeApiError(500, 'INTERNAL', 'Reports unavailable'), { status: 500 }),
      ),
    );
    renderReports();

    expect(await screen.findByText('Reports unavailable')).toBeInTheDocument();
  });

  it('does not offer resolve/dismiss for a closed report', async () => {
    serveReports([report({ status: 'RESOLVED' })]);
    renderReports('/admin/question-reports?status=RESOLVED');

    const row = (await screen.findByText('Which layer routes packets?')).closest('tr')!;
    expect(within(row).queryByRole('button', { name: 'Resolve' })).not.toBeInTheDocument();
  });
});
