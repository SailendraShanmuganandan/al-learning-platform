import { screen, waitFor } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../../test/server';
import { renderWithProviders } from '../../../test/render';
import { ChapterPicker } from './ChapterPicker';

const subjects = [{ subjectId: 1, name: 'ICT', status: 'ACTIVE' }];
const chapters = [
  { chapterId: 3, subjectId: 1, name: 'Data Representation', chapterOrder: 1, status: 'ACTIVE' },
  { chapterId: 4, subjectId: 1, name: 'Networking', chapterOrder: 2, status: 'ACTIVE' },
];

describe('ChapterPicker (subject and chapter required)', () => {
  beforeEach(() => {
    server.use(
      http.get('/api/admin/subjects', () => HttpResponse.json(subjects)),
      http.get('/api/admin/subjects/1/chapters', () => HttpResponse.json(chapters)),
    );
  });

  // Regression: with a single subject and no placeholder, "ICT" looked
  // selected but choosing it fired no change, so chapters never unlocked.
  it('lets the only subject be chosen, then a chapter', async () => {
    const onSelectionChange = vi.fn();
    const { user } = renderWithProviders(
      <ChapterPicker allowAllSubjects={false} allowAllChapters={false} syncWithUrl={false} onSelectionChange={onSelectionChange} />,
    );

    const subject = screen.getByLabelText('Subject:');
    await screen.findByRole('option', { name: /ICT/ });
    expect(subject).toHaveValue('');
    expect(screen.getByRole('option', { name: 'Select subject' })).toBeInTheDocument();

    await user.selectOptions(subject, '1');
    expect(onSelectionChange).toHaveBeenLastCalledWith(null, 1);

    const chapter = screen.getByLabelText('Chapter:');
    await waitFor(() => expect(chapter).toBeEnabled());
    await screen.findByRole('option', { name: /Networking/ });
    expect(chapter).toHaveValue('');

    await user.selectOptions(chapter, '3');
    expect(onSelectionChange).toHaveBeenLastCalledWith(3, 1);
  });
});
