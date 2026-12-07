import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError, makeChapter, makePublicProduct, makeSubject } from '../../test/factories';
import SubjectsPage from './SubjectsPage';
import SubjectDetailPage from './SubjectDetailPage';
import ChapterDetailPage from './ChapterDetailPage';

describe('SubjectsPage', () => {
  it('lists subjects with links to their chapters', async () => {
    server.use(http.get('/api/subjects', () => HttpResponse.json([makeSubject({ subjectId: 1, name: 'ICT' })])));
    renderWithProviders(<SubjectsPage />);

    const link = (await screen.findAllByRole('link')).find(a => a.getAttribute('href') === '/subjects/1');
    expect(link).toBeDefined();
    expect(screen.getByText('ICT')).toBeInTheDocument();
  });
});

describe('SubjectDetailPage', () => {
  const renderSubject = (id = '1') => renderWithProviders(<SubjectDetailPage />, { route: `/subjects/${id}`, path: '/subjects/:id' });

  it('lists chapters in order with links', async () => {
    server.use(
      http.get('/api/subjects/1', () => HttpResponse.json(makeSubject())),
      http.get('/api/subjects/1/chapters', () =>
        HttpResponse.json([
          makeChapter({ chapterId: 3, name: 'Data Representation', chapterOrder: 1 }),
          makeChapter({ chapterId: 4, name: 'Networking', chapterOrder: 2 }),
        ]),
      ),
    );
    renderSubject();

    expect(await screen.findByText('Networking')).toBeInTheDocument();
    const hrefs = screen.getAllByRole('link').map(a => a.getAttribute('href'));
    expect(hrefs).toEqual(expect.arrayContaining(['/chapters/3', '/chapters/4']));
  });

  it('shows Subject Not Found for an unknown subject', async () => {
    server.use(
      http.get('/api/subjects/99', () => HttpResponse.json(makeApiError(404, 'NOT_FOUND', 'Subject not found'), { status: 404 })),
      http.get('/api/subjects/99/chapters', () => HttpResponse.json([])),
    );
    renderSubject('99');

    expect(await screen.findByRole('heading', { name: 'Subject Not Found' })).toBeInTheDocument();
  });
});

describe('ChapterDetailPage', () => {
  it('shows chapter study materials and the chapter quiz card', async () => {
    server.use(
      http.get('/api/chapters/3', () => HttpResponse.json(makeChapter())),
      http.get('/api/subjects/1', () => HttpResponse.json(makeSubject())),
      http.get('/api/chapters/3/products', () => HttpResponse.json([makePublicProduct()])),
      http.get('/api/chapters/3/quiz', () =>
        HttpResponse.json({ exists: true, quizId: 5, chapterId: 3, chapterName: 'Data Representation', available: true, unavailableReason: null, languages: [{ language: 'EN', eligibleCount: 20 }] }),
      ),
    );
    renderWithProviders(<ChapterDetailPage />, { route: '/chapters/3', path: '/chapters/:id' });

    expect(await screen.findByText('Data Representation Notes')).toBeInTheDocument();
    const hrefs = screen.getAllByRole('link').map(a => a.getAttribute('href'));
    expect(hrefs).toContain('/products/data-representation-notes');
  });

  it('shows Chapter Not Found for an unknown chapter', async () => {
    server.use(
      http.get('/api/chapters/99', () => HttpResponse.json(makeApiError(404, 'NOT_FOUND', 'Chapter not found'), { status: 404 })),
      http.get('/api/chapters/99/products', () => HttpResponse.json([])),
      http.get('/api/chapters/99/quiz', () => HttpResponse.json(makeApiError(404, 'NOT_FOUND', 'x'), { status: 404 })),
    );
    renderWithProviders(<ChapterDetailPage />, { route: '/chapters/99', path: '/chapters/:id' });

    expect(await screen.findByRole('heading', { name: 'Chapter Not Found' })).toBeInTheDocument();
  });
});
