import { render, screen } from '@testing-library/react';
import { LevelBadge } from './LevelBadge';

describe('LevelBadge', () => {
  it.each([
    ['STRONG', 'Strong'],
    ['DEVELOPING', 'Developing'],
    ['WEAK', 'Needs Practice'],
    ['NO_QUESTIONS', 'No quiz yet'],
    ['INSUFFICIENT_DATA', 'Not enough data yet'],
    ['NOT_ENOUGH_DATA', 'Not enough data yet'],
    ['strong', 'Strong'],
  ])('labels %s as "%s"', (level, text) => {
    render(<LevelBadge level={level} />);
    expect(screen.getByText(text)).toBeInTheDocument();
  });

  it.each([null, undefined, 'SOMETHING_NEW'])('treats %s as not enough data', level => {
    render(<LevelBadge level={level} />);
    expect(screen.getByText('Not enough data yet')).toBeInTheDocument();
  });

  it('never presents insufficient data like a weak result', () => {
    const { container: insufficient } = render(<LevelBadge level="INSUFFICIENT_DATA" />);
    const { container: weak } = render(<LevelBadge level="WEAK" />);

    const neutral = insufficient.firstElementChild!.className;
    const warning = weak.firstElementChild!.className;
    expect(neutral).not.toMatch(/amber/);
    expect(neutral).toMatch(/zinc/);
    expect(warning).toMatch(/amber/);
    expect(screen.queryAllByText('Needs Practice')).toHaveLength(1);
  });
});
