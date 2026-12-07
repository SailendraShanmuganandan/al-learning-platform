import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { server } from './server';
import { unhandledRequests } from './handlers';
import { resetIds } from './factories';

// ---------------------------------------------------------------------------
// Browser APIs jsdom doesn't implement
// ---------------------------------------------------------------------------

class ResizeObserverStub {
  observe() {}
  unobserve() {}
  disconnect() {}
}

beforeEach(() => {
  vi.stubGlobal('ResizeObserver', ResizeObserverStub);
  vi.stubGlobal('scrollTo', vi.fn());
  window.alert = vi.fn();
  window.confirm = vi.fn(() => true);
  // PayHere redirect builds a <form> and submits it; jsdom has no navigation.
  HTMLFormElement.prototype.submit = vi.fn();
  if (!window.matchMedia) {
    window.matchMedia = vi.fn().mockImplementation((query: string) => ({
      matches: false,
      media: query,
      onchange: null,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    }));
  }
  Element.prototype.scrollIntoView = vi.fn();
});

// ---------------------------------------------------------------------------
// MSW lifecycle
// ---------------------------------------------------------------------------

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));

afterEach(() => {
  cleanup();
  server.resetHandlers();
  sessionStorage.clear();
  localStorage.clear();
  vi.useRealTimers();
  resetIds();

  if (unhandledRequests.length > 0) {
    const list = unhandledRequests.splice(0).join('\n  ');
    throw new Error(`Unmocked API request(s); add an MSW handler:\n  ${list}`);
  }
});

afterAll(() => server.close());
