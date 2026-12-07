import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { makeQuestion } from '../../../test/factories';
import type { QuizAttemptQuestionDto } from '../types';
import { QuestionRunner } from './QuestionRunner';

const questions = [
  makeQuestion({ questionId: 1, order: 1, text: 'What is 1010 in decimal?' }),
  makeQuestion({ questionId: 2, order: 2, text: 'Which layer routes packets?' }),
] as QuizAttemptQuestionDto[];
const STORAGE_KEY = 'al_attempt_draft_7_CHAPTER_QUIZ_77';

function renderRunner(onSubmit = vi.fn().mockResolvedValue(undefined)) {
  const user = userEvent.setup();
  render(<QuestionRunner questions={questions} onSubmit={onSubmit} storageKey={STORAGE_KEY} title="Chapter Quiz" />);
  return { user, onSubmit };
}

const option = (n: number) => screen.getByRole('radio', { name: new RegExp(`Option ${n}$`) });

describe('QuestionRunner', () => {
  it('shows one question at a time with selectable options and no answers or explanations', () => {
    renderRunner();

    expect(screen.getByText('What is 1010 in decimal?')).toBeInTheDocument();
    expect(screen.queryByText('Which layer routes packets?')).not.toBeInTheDocument();
    expect(screen.getAllByRole('radio')).toHaveLength(4);
    expect(screen.queryByText(/explanation/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/correct answer/i)).not.toBeInTheDocument();
  });

  it('selects an answer and saves the draft locally', async () => {
    const { user } = renderRunner();

    await user.click(option(2));

    expect(option(2)).toBeChecked();
    expect(JSON.parse(localStorage.getItem(STORAGE_KEY)!)).toEqual({ 1: 12 });
  });

  it('restores a saved draft (e.g. after a refresh)', () => {
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ 1: 13 }));
    renderRunner();

    expect(option(3)).toBeChecked();
  });

  it('moves between questions and to the review screen', async () => {
    const { user } = renderRunner();

    await user.click(screen.getByRole('button', { name: /Next/ }));
    expect(screen.getByText('Which layer routes packets?')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Previous/ }));
    expect(screen.getByText('What is 1010 in decimal?')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Go to Question 2 (Unanswered)' }));
    await user.click(screen.getByRole('button', { name: /Review & Submit/ }));
    expect(screen.getByRole('heading', { name: 'Review Your Answers' })).toBeInTheDocument();
  });

  it('will not submit until every question is answered', async () => {
    const { user, onSubmit } = renderRunner();

    await user.click(option(1));
    await user.click(screen.getByRole('button', { name: /Next/ }));
    await user.click(screen.getByRole('button', { name: /Review & Submit/ }));

    expect(screen.getByText('1 / 2 Answered')).toBeInTheDocument();
    expect(screen.getByText('Please answer all 2 questions before submitting.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Submit & View Results/ })).toBeDisabled();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('submits every answer and clears the draft', async () => {
    const { user, onSubmit } = renderRunner();

    await user.click(option(1));
    await user.click(screen.getByRole('button', { name: /Next/ }));
    await user.click(option(4));
    await user.click(screen.getByRole('button', { name: /Review & Submit/ }));
    await user.click(screen.getByRole('button', { name: /Submit & View Results/ }));

    expect(onSubmit).toHaveBeenCalledWith([
      { questionId: 1, selectedOptionId: 11 },
      { questionId: 2, selectedOptionId: 24 },
    ]);
    expect(localStorage.getItem(STORAGE_KEY)).toBeNull();
  });

  it('lets the student change an answer from the review screen', async () => {
    const { user } = renderRunner();

    await user.click(option(1));
    await user.click(screen.getByRole('button', { name: /Next/ }));
    await user.click(option(4));
    await user.click(screen.getByRole('button', { name: /Review & Submit/ }));
    expect(screen.getByText('Answered: Option 1')).toBeInTheDocument();

    await user.click(screen.getAllByRole('button', { name: 'Change' })[0]);
    await user.click(option(3));
    await user.click(screen.getByRole('button', { name: /Next/ }));
    await user.click(screen.getByRole('button', { name: /Review & Submit/ }));

    expect(screen.getByText('Answered: Option 3')).toBeInTheDocument();
  });

  it('jumps to the first unanswered question when the server reports one', async () => {
    const onSubmit = vi.fn().mockRejectedValue({ code: 'UNANSWERED_QUESTIONS', unansweredQuestionIds: [2], status: 400 });
    const { user } = renderRunner(onSubmit);

    await user.click(option(1));
    await user.click(screen.getByRole('button', { name: /Next/ }));
    await user.click(option(4));
    await user.click(screen.getByRole('button', { name: /Review & Submit/ }));
    await user.click(screen.getByRole('button', { name: /Submit & View Results/ }));

    expect(await screen.findByText('Please answer this required question before submitting.')).toBeInTheDocument();
    expect(screen.getByText('Which layer routes packets?')).toBeInTheDocument();
  });

  it('shows a retryable error when submission fails', async () => {
    const onSubmit = vi.fn().mockRejectedValue({ status: 503, message: 'Grading service unavailable' });
    const { user } = renderRunner(onSubmit);

    await user.click(option(1));
    await user.click(screen.getByRole('button', { name: /Next/ }));
    await user.click(option(1));
    await user.click(screen.getByRole('button', { name: /Review & Submit/ }));
    await user.click(screen.getByRole('button', { name: /Submit & View Results/ }));

    expect(await screen.findByText('Grading service unavailable')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Submit & View Results/ })).toBeEnabled();
    expect(localStorage.getItem(STORAGE_KEY)).not.toBeNull();
  });
});
