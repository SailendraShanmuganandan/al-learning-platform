import { render, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { currentLocation, renderWithProviders } from '../../../test/render';
import { makeAdmin, makeAdminQuestion, makeApiError, makePage, makeSubject } from '../../../test/factories';
import { BulkResultDialog } from '../components/BulkResultDialog';
import AdminQuestionBankPage from './AdminQuestionBankPage';

function serveBank(pages: ReturnType<typeof makeAdminQuestion>[][], totalElements?: number) {
  const requests: URLSearchParams[] = [];
  server.use(
    http.get('/api/admin/subjects', () => HttpResponse.json([makeSubject()])),
    http.get('/api/admin/subjects/1/chapters', () => HttpResponse.json([])),
    http.get('/api/admin/questions', ({ request }) => {
      const params = new URL(request.url).searchParams;
      // AdminLayout's badge count query (size=1) isn't part of this page.
      if (params.get('size') === '1') return HttpResponse.json(makePage([]));
      requests.push(params);
      const page = Number(params.get('page') ?? 0);
      return HttpResponse.json(
        makePage(pages[page] ?? [], { number: page, size: 20, totalElements: totalElements ?? pages.flat().length }),
      );
    }),
  );
  return requests;
}

function renderBank(route = '/admin/question-bank') {
  return renderWithProviders(<AdminQuestionBankPage />, { user: makeAdmin(), route, path: '/admin/question-bank' });
}

const row = (text: string) => screen.getByText(text).closest('tr')!;

describe('AdminQuestionBankPage', () => {
  it('lists questions from the Spring page', async () => {
    serveBank([[makeAdminQuestion({ questionText: 'What is a router?' }), makeAdminQuestion({ questionText: 'Define RAM' })]]);
    renderBank();

    expect(await screen.findByText('What is a router?')).toBeInTheDocument();
    expect(screen.getByText('Define RAM')).toBeInTheDocument();
  });

  it('passes filters to the API through the URL', async () => {
    const requests = serveBank([[makeAdminQuestion({ questionText: 'What is a router?' })]]);
    const { user } = renderBank();
    await screen.findByText('What is a router?');

    await user.selectOptions(screen.getByDisplayValue('All Statuses'), 'PENDING');
    await user.selectOptions(screen.getByDisplayValue('All Difficulties'), 'HARD');
    await user.selectOptions(screen.getByDisplayValue('All Languages'), 'SI');

    await vi.waitFor(() => {
      const last = requests.at(-1)!;
      expect(last.get('status')).toBe('PENDING');
      expect(last.get('difficulty')).toBe('HARD');
      expect(last.get('language')).toBe('SI');
      expect(last.get('page')).toBe('0');
    });
    expect(currentLocation()).toContain('status=PENDING');
  });

  it('searches question text', async () => {
    const requests = serveBank([[makeAdminQuestion({ questionText: 'What is a router?' })]]);
    const { user } = renderBank();
    await screen.findByText('What is a router?');

    await user.type(screen.getByPlaceholderText('Search question text or explanation…'), 'router{Enter}');

    await vi.waitFor(() => expect(requests.at(-1)!.get('search')).toBe('router'));
  });

  it('pages through results using totalPages / number from the backend', async () => {
    const first = Array.from({ length: 20 }, (_, i) => makeAdminQuestion({ questionText: `Page one question ${i}` }));
    const second = [makeAdminQuestion({ questionText: 'Page two question' })];
    const requests = serveBank([first, second], 21);
    const { user } = renderBank();

    await screen.findByText('Page one question 0');
    const summary = screen.getByText(/Showing page/).closest('span')!;
    expect(summary).toHaveTextContent('Showing page 1 of 2 (21 questions)');
    // The pager buttons are icon-only (no accessible name), so find them next to the summary.
    const [prev, next] = within(summary.parentElement!).getAllByRole('button');
    expect(prev).toBeDisabled();

    await user.click(next);

    expect(await screen.findByText('Page two question')).toBeInTheDocument();
    expect(requests.at(-1)!.get('page')).toBe('1');
  });

  it('shows an error when questions cannot be loaded', async () => {
    serveBank([]);
    server.use(
      http.get('/api/admin/questions', ({ request }) =>
        new URL(request.url).searchParams.get('size') === '1'
          ? HttpResponse.json(makePage([]))
          : HttpResponse.json(makeApiError(500, 'INTERNAL', 'Question service unavailable'), { status: 500 }),
      ),
    );
    renderBank();

    expect(await screen.findByText('Question service unavailable')).toBeInTheDocument();
  });

  it('bulk-approves selected questions and reports skipped ones', async () => {
    const a = makeAdminQuestion({ questionId: 501, questionText: 'Has a topic' });
    const b = makeAdminQuestion({ questionId: 502, questionText: 'No topic yet', topicId: null, topicName: null });
    serveBank([[a, b]]);
    let body: unknown;
    server.use(
      http.post('/api/admin/questions/bulk-status', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({ updatedIds: [501], skipped: [{ id: 502, reason: 'TOPIC_REQUIRED' }] });
      }),
    );
    const { user } = renderBank();
    await screen.findByText('Has a topic');

    await user.click(within(row('Has a topic')).getByRole('checkbox'));
    await user.click(within(row('No topic yet')).getByRole('checkbox'));
    expect(screen.getByText(/questions selected/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Approve Selected/ }));

    const dialog = (await screen.findByRole('heading', { name: 'Bulk Status Result' })).closest('div.bg-card') as HTMLElement;
    expect(body).toEqual({ questionIds: [501, 502], targetStatus: 'APPROVED' });
    expect(within(dialog).getByText('Updated Successfully').previousElementSibling).toHaveTextContent('1');
    expect(within(dialog).getByText('#502')).toBeInTheDocument();
    expect(within(dialog).getByText('TOPIC_REQUIRED')).toBeInTheDocument();
  });

  it('selects every question on the page with the header checkbox', async () => {
    serveBank([[makeAdminQuestion({ questionText: 'Q one' }), makeAdminQuestion({ questionText: 'Q two' })]]);
    const { user } = renderBank();
    await screen.findByText('Q one');

    const [selectAll, ...rows] = screen.getAllByRole('checkbox');
    await user.click(selectAll);

    for (const box of rows) expect(box).toBeChecked();
    expect(screen.getByText(/questions selected/)).toBeInTheDocument();
  });
});

describe('BulkResultDialog', () => {
  it('renders nothing when closed', () => {
    const { container } = render(
      <BulkResultDialog isOpen={false} result={{ updatedIds: [1], skipped: [] }} onClose={() => {}} />,
    );
    expect(container).toBeEmptyDOMElement();
  });

  it('shows counts and hides the breakdown when nothing was skipped', () => {
    render(<BulkResultDialog isOpen result={{ updatedIds: [1, 2, 3], skipped: [] }} onClose={() => {}} />);

    expect(screen.getByText('Updated Successfully').previousElementSibling).toHaveTextContent('3');
    expect(screen.getByText('Skipped').previousElementSibling).toHaveTextContent('0');
    expect(screen.queryByText('Skipped Questions Breakdown')).not.toBeInTheDocument();
  });

  it('lists each skipped id with its reason', () => {
    render(
      <BulkResultDialog
        isOpen
        result={{ updatedIds: [], skipped: [{ id: 7, reason: 'ALREADY_ARCHIVED' }, { id: 8, reason: 'TOPIC_REQUIRED' }] }}
        onClose={() => {}}
      />,
    );

    const table = screen.getByRole('table');
    expect(within(table).getAllByRole('row')).toHaveLength(3);
    expect(within(table).getByText('ALREADY_ARCHIVED')).toBeInTheDocument();
  });
});
