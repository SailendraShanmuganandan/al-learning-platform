import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderWithProviders } from '../../test/render';
import { makeApiError, makeMyVideo, makeMyVideoDetail, makeStudent } from '../../test/factories';
import MyVideosPage from './MyVideosPage';
import MyVideoPlayerPage from './MyVideoPlayerPage';

describe('MyVideosPage', () => {
  it('shows an empty state when nothing has been purchased', async () => {
    server.use(http.get('/api/my/videos', () => HttpResponse.json([])));
    renderWithProviders(<MyVideosPage />, { user: makeStudent() });

    expect(await screen.findByRole('heading', { name: 'No videos yet' })).toBeInTheDocument();
  });

  it('lists purchased videos with a link to the player', async () => {
    server.use(http.get('/api/my/videos', () => HttpResponse.json([makeMyVideo()])));
    renderWithProviders(<MyVideosPage />, { user: makeStudent() });

    expect(await screen.findByText('Networking Video Course')).toBeInTheDocument();
    const hrefs = screen.getAllByRole('link').map(a => a.getAttribute('href'));
    expect(hrefs).toContain('/my-videos/777');
  });
});

describe('MyVideoPlayerPage', () => {
  const renderPlayer = () =>
    renderWithProviders(<MyVideoPlayerPage />, { user: makeStudent(), route: '/my-videos/777', path: '/my-videos/:productId' });

  it('plays an owned video from the signed embed URL', async () => {
    server.use(http.get('/api/my/videos/777', () => HttpResponse.json(makeMyVideoDetail())));
    const { container } = renderPlayer();

    await vi.waitFor(() => expect(container.querySelector('iframe')).not.toBeNull());
    expect(container.querySelector('iframe')!.getAttribute('src')).toContain('token=signed');
  });

  it("tells the student they haven't purchased the video (403)", async () => {
    server.use(
      http.get('/api/my/videos/777', () =>
        HttpResponse.json(makeApiError(403, 'VIDEO_NOT_OWNED', 'Not owned'), { status: 403 }),
      ),
    );
    const { container } = renderPlayer();

    expect(await screen.findByRole('heading', { name: "You haven't purchased this video" })).toBeInTheDocument();
    expect(container.querySelector('iframe')).toBeNull();
  });

  it('explains playback is unavailable when the video provider is not configured (503)', async () => {
    server.use(
      http.get('/api/my/videos/777', () =>
        HttpResponse.json(makeApiError(503, 'VIDEO_PLAYBACK_NOT_CONFIGURED', 'Not configured'), { status: 503 }),
      ),
    );
    renderPlayer();

    expect(await screen.findByText('Playback Unavailable')).toBeInTheDocument();
  });
});
