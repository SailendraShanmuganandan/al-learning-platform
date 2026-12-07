import { screen } from '@testing-library/react';
import { renderWithProviders } from '../../../test/render';
import type { RecommendationResponse } from '../types';
import { RecommendationCard } from './RecommendationCard';

const recommendation = {
  type: 'TAKE_CHAPTER_QUIZ',
  title: 'Test yourself on Networking',
  reason: 'You have not attempted this chapter yet.',
  reasonCode: 'NOT_ATTEMPTED',
  target: { kind: 'QUIZ', chapterId: 4, chapterName: 'Networking', quizId: 6 },
  alternatives: [
    { type: 'PRACTICE_MISTAKES', title: 'Fix 4 mistakes', reason: 'Mistakes are ready.', target: { kind: 'MISTAKES', chapterId: 3 } },
    { type: 'TAKE_OVERALL_QUIZ', title: 'Overall quiz', reason: 'Check coverage.', target: { kind: 'SUBJECT_LIST' } },
  ],
} as unknown as RecommendationResponse;

describe('RecommendationCard', () => {
  it('shows the recommendation with a primary action link', () => {
    renderWithProviders(<RecommendationCard recommendation={recommendation} />);

    expect(screen.getByRole('heading', { name: 'Test yourself on Networking' })).toBeInTheDocument();
    expect(screen.getByText('You have not attempted this chapter yet.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Start Quiz: Networking/ })).toHaveAttribute('href', '/quizzes/6');
  });

  it('lists alternatives as links', () => {
    renderWithProviders(<RecommendationCard recommendation={recommendation} />);

    expect(screen.getByRole('link', { name: /Fix 4 mistakes/ })).toHaveAttribute('href', '/learning/mistakes?chapterId=3');
    expect(screen.getByRole('link', { name: /Overall quiz/ })).toHaveAttribute('href', '/learning/assessments/overall');
  });

  it('has no alternatives section when there are none', () => {
    renderWithProviders(<RecommendationCard recommendation={{ ...recommendation, alternatives: [] }} />);

    expect(screen.queryByText('Or explore other options:')).not.toBeInTheDocument();
  });
});
