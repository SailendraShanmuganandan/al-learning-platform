import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { makeAdmin, makeAdminOption, makeAdminQuestion, makeApiError, makeChapter, makeTopic } from '../../../test/factories';
import AdminQuestionFormPage from './AdminQuestionFormPage';

type Events = ReturnType<typeof renderWithProviders>['user'];

function serveFormData() {
  server.use(
    http.get('/api/admin/chapters', () => HttpResponse.json([makeChapter({ chapterId: 3, name: 'Data Representation' })])),
    http.get('/api/admin/chapters/3/topics', () => HttpResponse.json([makeTopic({ topicId: 11, name: 'Binary' })])),
  );
}

function renderCreate() {
  serveFormData();
  return renderWithProviders(<AdminQuestionFormPage />, {
    user: makeAdmin(),
    route: '/admin/question-bank/new?chapterId=3',
    path: '/admin/question-bank/new',
  });
}

function renderEdit(question: ReturnType<typeof makeAdminQuestion>) {
  serveFormData();
  server.use(http.get(`/api/admin/questions/${question.questionId}`, () => HttpResponse.json(question)));
  return renderWithProviders(<AdminQuestionFormPage />, {
    user: makeAdmin(),
    route: `/admin/question-bank/${question.questionId}?chapterId=3`,
    path: '/admin/question-bank/:id',
  });
}

const optionInput = (letter: string) => screen.getByPlaceholderText(`Option ${letter} text…`);
const optionInputs = () => screen.queryAllByPlaceholderText(/^Option [A-F] text…$/);

async function fillQuestion(user: Events, options = ['8', '10', '12', '2']) {
  await user.type(await screen.findByPlaceholderText('Enter the question text…'), 'What is 1010 in decimal?');
  for (const [i, text] of options.entries()) {
    await user.type(optionInput(String.fromCharCode(65 + i)), text);
  }
}

async function chooseTopic(user: Events, name: string) {
  const option = await screen.findByRole('option', { name });
  await user.selectOptions(option.closest('select')!, option);
}

/** Captures POST /api/admin/chapters/3/questions bodies. */
function captureCreate() {
  const bodies: Record<string, unknown>[] = [];
  server.use(
    http.post('/api/admin/chapters/3/questions', async ({ request }) => {
      const body = (await request.json()) as Record<string, unknown>;
      bodies.push(body);
      return HttpResponse.json(makeAdminQuestion({ questionId: 900, status: body.saveMode }), { status: 201 });
    }),
  );
  return bodies;
}

describe('AdminQuestionFormPage — create', () => {
  it('requires question text and every option text', async () => {
    const bodies = captureCreate();
    const { user } = renderCreate();

    await user.click(await screen.findByRole('button', { name: /Save as Pending/ }));

    expect(await screen.findByText('Question text is required')).toBeInTheDocument();
    expect(screen.getAllByText('Option text is required')).toHaveLength(4);
    expect(bodies).toHaveLength(0);
  });

  it('rejects duplicate option text, ignoring case and spaces', async () => {
    const bodies = captureCreate();
    const { user } = renderCreate();

    await fillQuestion(user, ['Binary', ' binary ', '12', '2']);
    await user.click(screen.getByRole('button', { name: /Save as Pending/ }));

    expect(await screen.findByText('Options must have distinct text (no duplicate options)')).toBeInTheDocument();
    expect(bodies).toHaveLength(0);
  });

  it('keeps exactly one correct option: marking another moves the mark', async () => {
    const bodies = captureCreate();
    const { user } = renderCreate();
    await fillQuestion(user);

    const markButtons = screen.getAllByTitle(/Correct option|Mark as correct option/);
    expect(screen.getAllByTitle('Correct option')).toHaveLength(1);
    await user.click(markButtons[1]);
    expect(screen.getAllByTitle('Correct option')).toHaveLength(1);

    await user.click(screen.getByRole('button', { name: /Save as Pending/ }));

    await vi.waitFor(() => expect(bodies).toHaveLength(1));
    const options = bodies[0].options as { isCorrect: boolean }[];
    expect(options.map(o => o.isCorrect)).toEqual([false, true, false, false]);
  });

  it('flags a question with no correct option after the correct one is removed', async () => {
    const bodies = captureCreate();
    const { user } = renderCreate();
    await fillQuestion(user);

    // Option A is correct by default; remove it.
    await user.click(screen.getAllByTitle('Remove option')[0]);
    await user.click(screen.getByRole('button', { name: /Save as Pending/ }));

    expect(await screen.findByText('Exactly one option must be marked as correct')).toBeInTheDocument();
    expect(bodies).toHaveLength(0);
  });

  it('allows between 2 and 6 options', async () => {
    const { user } = renderCreate();
    await screen.findByPlaceholderText('Enter the question text…');
    expect(optionInputs()).toHaveLength(4);

    await user.click(screen.getByRole('button', { name: /Add Option/ }));
    await user.click(screen.getByRole('button', { name: /Add Option/ }));
    expect(optionInputs()).toHaveLength(6);
    expect(screen.queryByRole('button', { name: /Add Option/ })).not.toBeInTheDocument();

    for (let i = 0; i < 4; i++) await user.click(screen.getAllByTitle('Remove option')[0]);
    expect(optionInputs()).toHaveLength(2);
    expect(screen.queryByTitle('Remove option')).not.toBeInTheDocument();
  });

  it('requires a topic to approve, and does not call the API without one', async () => {
    const bodies = captureCreate();
    const { user } = renderCreate();
    await fillQuestion(user);

    await user.click(screen.getByRole('button', { name: /Save & Approve/ }));

    expect(await screen.findByText('A topic is required when saving or approving a question.')).toBeInTheDocument();
    expect(bodies).toHaveLength(0);
  });

  it('saves as pending without a topic, sending the exact backend payload', async () => {
    const bodies = captureCreate();
    const { user } = renderCreate();
    await fillQuestion(user);

    await user.click(screen.getByRole('button', { name: /Save as Pending/ }));

    expect(await screen.findByText(/Question #900 saved as PENDING/)).toBeInTheDocument();
    expect(bodies[0]).toEqual({
      topicId: null,
      questionText: 'What is 1010 in decimal?',
      difficulty: 'MEDIUM',
      language: 'EN',
      explanation: null,
      saveMode: 'PENDING',
      options: [
        { optionText: '8', optionOrder: 1, isCorrect: true },
        { optionText: '10', optionOrder: 2, isCorrect: false },
        { optionText: '12', optionOrder: 3, isCorrect: false },
        { optionText: '2', optionOrder: 4, isCorrect: false },
      ],
    });
  });

  it('approves with a topic and resets for the next question', async () => {
    const bodies = captureCreate();
    const { user } = renderCreate();
    await fillQuestion(user);
    await chooseTopic(user, 'Binary');

    await user.click(screen.getByRole('button', { name: /Save & Approve/ }));

    expect(await screen.findByText(/Question #900 saved as APPROVED/)).toBeInTheDocument();
    expect(bodies[0]).toMatchObject({ topicId: 11, saveMode: 'APPROVED' });
    expect(screen.getByPlaceholderText('Enter the question text…')).toHaveValue('');
    expect(screen.getAllByRole('button', { name: /Done \(1 added\)/ }).length).toBeGreaterThan(0);
  });

  it('shows backend field errors next to the form', async () => {
    server.use(
      http.post('/api/admin/chapters/3/questions', () =>
        HttpResponse.json(makeApiError(400, 'VALIDATION_FAILED', 'Validation failed', { fields: { questionText: 'Question already exists in this chapter' } }), {
          status: 400,
        }),
      ),
    );
    const { user } = renderCreate();
    await fillQuestion(user);

    await user.click(screen.getByRole('button', { name: /Save as Pending/ }));

    expect(await screen.findByText(/Question already exists in this chapter|Validation failed/)).toBeInTheDocument();
  });
});

describe('AdminQuestionFormPage — edit', () => {
  const unanswered = makeAdminQuestion({
    questionId: 300,
    status: 'APPROVED',
    answerCount: 0,
    options: [1, 2, 3, 4].map(n => makeAdminOption(n, n === 2, 300)),
  });

  // BUG (TESTING_PLAN.md §7.2): the form maps option.text, but the backend
  // QuestionOptionResponse sends option.optionText, so every option box loads empty.
  it.fails('loads the existing option text into the editor [bug: reads option.text]', async () => {
    renderEdit(unanswered);

    await screen.findByDisplayValue(unanswered.questionText);
    expect(optionInput('A')).toHaveValue('Choice 1');
    expect(optionInput('B')).toHaveValue('Choice 2');
  });

  it('loads the question text and the correct option', async () => {
    renderEdit(unanswered);

    expect(await screen.findByDisplayValue(unanswered.questionText)).toBeInTheDocument();
    const marks = screen.getAllByTitle(/Correct option|Mark as correct option/);
    expect(marks[1]).toHaveAttribute('title', 'Correct option');
  });

  it('updates with PUT, keeping option ids and sending optionOrder from 1', async () => {
    let body: Record<string, unknown> | undefined;
    server.use(
      http.put('/api/admin/questions/300', async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json(unanswered);
      }),
    );
    const { user } = renderEdit(unanswered);
    await screen.findByDisplayValue(unanswered.questionText);
    // Retype the options (they load blank; see the it.fails above).
    for (const [i, letter] of ['A', 'B', 'C', 'D'].entries()) {
      await user.clear(optionInput(letter));
      await user.type(optionInput(letter), `Choice ${i + 1}`);
    }

    await user.click(screen.getByRole('button', { name: /Save Changes/ }));

    expect(await screen.findByText('Question updated successfully.')).toBeInTheDocument();
    expect(body).toMatchObject({
      topicId: 11,
      questionText: unanswered.questionText,
      options: [
        { optionId: 3001, optionText: 'Choice 1', optionOrder: 1, isCorrect: false },
        { optionId: 3002, optionText: 'Choice 2', optionOrder: 2, isCorrect: true },
        { optionId: 3003, optionText: 'Choice 3', optionOrder: 3, isCorrect: false },
        { optionId: 3004, optionText: 'Choice 4', optionOrder: 4, isCorrect: false },
      ],
    });
    expect(body).not.toHaveProperty('saveMode');
  });

  it('locks options of a question students have answered and offers archive-and-replace', async () => {
    renderEdit(makeAdminQuestion({ questionId: 301, answerCount: 42, status: 'APPROVED' }));

    expect(await screen.findByText(/already has/)).toBeInTheDocument();
    const banner = screen.getByText(/already has/);
    expect(within(banner).getByText('42')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Add Option/ })).not.toBeInTheDocument();
    expect(screen.queryByTitle('Remove option')).not.toBeInTheDocument();
    for (const mark of screen.getAllByTitle(/Correct option|Mark as correct option/)) expect(mark).toBeDisabled();
    expect(screen.getByRole('button', { name: /Archive/ })).toBeInTheDocument();
  });

  it('shows an error when the question cannot be loaded', async () => {
    serveFormData();
    server.use(
      http.get('/api/admin/questions/404', () => HttpResponse.json(makeApiError(404, 'NOT_FOUND', 'Question not found'), { status: 404 })),
    );
    renderWithProviders(<AdminQuestionFormPage />, {
      user: makeAdmin(),
      route: '/admin/question-bank/404?chapterId=3',
      path: '/admin/question-bank/:id',
    });

    expect(await screen.findByText('Question not found')).toBeInTheDocument();
  });
});
