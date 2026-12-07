import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { makeAiStatus, makeApiError, makeCompletedAttempt, makeResultQuestion, makeStudent } from '../../../test/factories';
import type { QuizAttemptResponse } from '../types';
import { ResultView } from './ResultView';

const right = makeResultQuestion({ questionId: 1, order: 1, text: 'What is 1010 in decimal?', isCorrect: true });
const wrong = makeResultQuestion({ questionId: 2, order: 2, text: 'Which layer routes packets?', isCorrect: false });
const result = makeCompletedAttempt([right, wrong]) as unknown as QuizAttemptResponse;

function aiStatus(studentFeaturesEnabled: boolean) {
  server.use(http.get('/api/ai/status', () => HttpResponse.json(makeAiStatus(studentFeaturesEnabled))));
}

function renderResult(r: QuizAttemptResponse = result) {
  return renderWithProviders(<ResultView result={r} title="Quiz Results" subtitle="Attempt #77 · Completed" />, {
    user: makeStudent(),
  });
}

/** The card that contains a question's text. */
function card(text: string) {
  let el: HTMLElement | null = screen.getByText(text);
  while (el && !within(el).queryByRole('button', { name: /Report question|Reported/ })) el = el.parentElement;
  return el!;
}

describe('ResultView', () => {
  it('summarises correct and incorrect answers', async () => {
    aiStatus(false);
    renderResult();

    expect(screen.getByText('1 Correct')).toBeInTheDocument();
    expect(screen.getByText('1 Incorrect')).toBeInTheDocument();
    expect(within(card('What is 1010 in decimal?')).getByText('Correct')).toBeInTheDocument();
    expect(within(card('Which layer routes packets?')).getByText('Incorrect')).toBeInTheDocument();
    expect(within(card('Which layer routes packets?')).getByText('Correct answer')).toBeInTheDocument();
  });

  it('can show only the incorrect questions', async () => {
    aiStatus(false);
    const { user } = renderResult();

    await user.click(screen.getByRole('button', { name: /Incorrect Only \(1\)/ }));

    expect(screen.queryByText('What is 1010 in decimal?')).not.toBeInTheDocument();
    expect(screen.getByText('Which layer routes packets?')).toBeInTheDocument();
  });

  it('opens explanations for wrong answers and collapses them for right ones', async () => {
    aiStatus(false);
    const { user } = renderResult();

    expect(within(card('Which layer routes packets?')).getByText(wrong.explanation)).toBeInTheDocument();
    const rightCard = card('What is 1010 in decimal?');
    expect(within(rightCard).queryByText(right.explanation)).not.toBeInTheDocument();

    await user.click(within(rightCard).getByRole('button', { name: /Show explanation/ }));
    expect(within(rightCard).getByText(right.explanation)).toBeInTheDocument();

    await user.click(within(rightCard).getByRole('button', { name: /Hide/ }));
    expect(within(rightCard).queryByText(right.explanation)).not.toBeInTheDocument();
  });

  describe('AI "Explain my mistake"', () => {
    it('is hidden when student AI features are disabled', async () => {
      const status = vi.fn(() => HttpResponse.json(makeAiStatus(false)));
      server.use(http.get('/api/ai/status', status));
      renderResult();

      await vi.waitFor(() => expect(status).toHaveBeenCalled());
      expect(screen.queryByRole('button', { name: /Explain My Mistake/ })).not.toBeInTheDocument();
    });

    it('is hidden when the AI status call fails', async () => {
      server.use(http.get('/api/ai/status', () => new HttpResponse(null, { status: 500 })));
      renderResult();

      await screen.findByText('1 Correct');
      expect(screen.queryByRole('button', { name: /Explain My Mistake/ })).not.toBeInTheDocument();
    });

    it('appears only on incorrect answers when enabled, and fetches an explanation', async () => {
      aiStatus(true);
      let body: unknown;
      server.use(
        http.post('/api/questions/2/mistake-explanation', async ({ request }) => {
          body = await request.json();
          return HttpResponse.json({ explanation: 'Routers work at the network layer.', cached: false, aiGenerated: true });
        }),
      );
      const { user } = renderResult();

      const wrongCard = card('Which layer routes packets?');
      const button = await within(wrongCard).findByRole('button', { name: /Explain My Mistake/ });
      expect(within(card('What is 1010 in decimal?')).queryByRole('button', { name: /Explain My Mistake/ })).not.toBeInTheDocument();

      await user.click(button);

      expect(await screen.findByText('Routers work at the network layer.')).toBeInTheDocument();
      expect(body).toMatchObject({ selectedOptionId: wrong.selectedOptionId });
    });

    it('explains the daily AI limit (429)', async () => {
      aiStatus(true);
      server.use(
        http.post('/api/questions/2/mistake-explanation', () =>
          HttpResponse.json(makeApiError(429, 'AI_RATE_LIMITED', 'You have used today\'s 20 explanations.'), { status: 429 }),
        ),
      );
      const { user } = renderResult();

      await user.click(await screen.findByRole('button', { name: /Explain My Mistake/ }));

      expect(await screen.findByText("You have used today's 20 explanations.")).toBeInTheDocument();
    });

    it('falls back gracefully when the AI service is unavailable (503)', async () => {
      aiStatus(true);
      server.use(
        http.post('/api/questions/2/mistake-explanation', () =>
          HttpResponse.json(makeApiError(503, 'AI_UNAVAILABLE', 'down'), { status: 503 }),
        ),
      );
      const { user } = renderResult();

      await user.click(await screen.findByRole('button', { name: /Explain My Mistake/ }));

      expect(await screen.findByText(/AI explanation service is temporarily unavailable/)).toBeInTheDocument();
    });
  });

  describe('reporting a question', () => {
    it('submits a report with reason and comment, then marks it reported', async () => {
      aiStatus(false);
      let body: unknown;
      server.use(
        http.post('/api/questions/2/reports', async ({ request }) => {
          body = await request.json();
          return HttpResponse.json({ reportId: 1, status: 'OPEN' }, { status: 201 });
        }),
      );
      const { user } = renderResult();
      const wrongCard = card('Which layer routes packets?');

      await user.click(within(wrongCard).getByRole('button', { name: /Report question/ }));
      expect(screen.getByText('Report Question #2')).toBeInTheDocument();
      await user.selectOptions(screen.getByLabelText(/Reason for report/), 'UNCLEAR');
      await user.type(screen.getByLabelText(/Additional Details/), '  Option B and C look identical  ');
      await user.click(screen.getByRole('button', { name: 'Submit Report' }));

      expect(await screen.findByRole('heading', { name: 'Thank you for reporting' })).toBeInTheDocument();
      expect(body).toEqual({ reason: 'UNCLEAR', comment: 'Option B and C look identical' });
      expect(within(wrongCard).getByRole('button', { name: /Reported/ })).toBeDisabled();
    });

    it('omits an empty comment', async () => {
      aiStatus(false);
      let body: unknown;
      server.use(
        http.post('/api/questions/2/reports', async ({ request }) => {
          body = await request.json();
          return HttpResponse.json({ reportId: 1, status: 'OPEN' }, { status: 201 });
        }),
      );
      const { user } = renderResult();

      await user.click(within(card('Which layer routes packets?')).getByRole('button', { name: /Report question/ }));
      await user.click(screen.getByRole('button', { name: 'Submit Report' }));

      await screen.findByRole('heading', { name: 'Thank you for reporting' });
      expect(body).toEqual({ reason: 'WRONG_ANSWER' });
    });

    it('shows a friendly message for a duplicate report', async () => {
      aiStatus(false);
      server.use(
        http.post('/api/questions/2/reports', () =>
          HttpResponse.json(makeApiError(409, 'ALREADY_REPORTED', 'dup', { code: 'ALREADY_REPORTED' }), { status: 409 }),
        ),
      );
      const { user } = renderResult();

      await user.click(within(card('Which layer routes packets?')).getByRole('button', { name: /Report question/ }));
      await user.click(screen.getByRole('button', { name: 'Submit Report' }));

      expect(await screen.findByText(/You have already submitted a report for this question/)).toBeInTheDocument();
    });

    it('starts disabled for questions the student already reported', async () => {
      aiStatus(false);
      renderResult(makeCompletedAttempt([{ ...wrong, reportedByMe: true }]) as unknown as QuizAttemptResponse);

      expect(screen.getByRole('button', { name: /Reported/ })).toBeDisabled();
    });
  });
});
