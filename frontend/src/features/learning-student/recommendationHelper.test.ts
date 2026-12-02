import { recommendationToRoute } from './recommendationHelper';
import type { RecommendationTarget } from './types';

const rec = (type: string, target: Partial<RecommendationTarget> & Record<string, unknown> = {}) => ({
  type,
  target: { kind: 'CHAPTER', ...target } as RecommendationTarget,
});

describe('recommendationToRoute', () => {
  it.each([
    ['TAKE_DIAGNOSTIC', {}, '/learning/assessments/diagnostic', 'Take Diagnostic Assessment'],
    ['TAKE_OVERALL_QUIZ', {}, '/learning/assessments/overall', 'Take Overall Quiz'],
    ['PRACTICE_MISTAKES', { chapterId: 3, chapterName: 'Networking' }, '/learning/mistakes?chapterId=3', 'Practise Mistakes in Networking'],
    ['PRACTICE_MISTAKES', {}, '/learning/mistakes', 'Practise Mistakes'],
    ['TAKE_CHAPTER_QUIZ', { quizId: 5, chapterName: 'Networking' }, '/quizzes/5', 'Start Quiz: Networking'],
    ['TAKE_CHAPTER_QUIZ', { chapterId: 3 }, '/chapters/3', 'View Chapter Quiz'],
    ['TAKE_CHAPTER_QUIZ', {}, '/subjects', 'Browse Quizzes'],
    ['EXPLORE_CHAPTER', { chapterId: 3, chapterName: 'Networking' }, '/chapters/3', 'Explore Chapter: Networking'],
    ['NEXT_CHAPTER', {}, '/subjects', 'Explore Syllabus'],
    ['REVIEW_RESOURCE', { chapterId: 3 }, '/chapters/3', 'View Chapter Materials'],
    ['REVIEW_RESOURCE', {}, '/products', 'Browse Study Notes & Videos'],
  ])('%s %j → %s', (type, target, path, label) => {
    expect(recommendationToRoute(rec(type, target))).toEqual({ path, label });
  });

  it.each([
    [{ kind: 'CHAPTER', chapterId: 9 }, '/chapters/9'],
    [{ kind: 'SUBJECT', subjectId: 2 }, '/subjects/2'],
    [{ kind: 'SUBJECT_LIST' }, '/subjects'],
    [{ kind: 'SOMETHING_ELSE' }, '/learning'],
  ])('falls back by target kind for unknown types: %j → %s', (target, path) => {
    expect(recommendationToRoute(rec('FUTURE_TYPE', target as never)).path).toBe(path);
  });

  // BUG (found while testing): the backend's RecommendationTarget for resources
  // is { kind: "PRODUCT", productId, productSlug, productType, owned } (see
  // RuleBasedRecommendationStrategy). The helper looks for kind === "VIDEO" and
  // `slug`, so every real resource recommendation links to /products/<numeric id>,
  // which the slug-based product route can't resolve.
  it.fails('links a real backend resource recommendation to the product by slug [bug: field names]', () => {
    const route = recommendationToRoute(
      rec('REVIEW_RESOURCE', { kind: 'PRODUCT', chapterId: 3, productId: 501, productSlug: 'binary-notes', productType: 'PHYSICAL_NOTE', owned: false }),
    );
    expect(route.path).toBe('/products/binary-notes');
  });

  it.fails('sends an owned video recommendation to the player [bug: field names]', () => {
    const route = recommendationToRoute(
      rec('REVIEW_RESOURCE', { kind: 'PRODUCT', productId: 777, productSlug: 'net-video', productType: 'VIDEO', owned: true }),
    );
    expect(route.path).toBe('/my-videos/777');
  });
});
