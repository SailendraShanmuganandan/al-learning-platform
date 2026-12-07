import { setupServer } from 'msw/node';
import { defaultHandlers } from './handlers';

type TestServer = ReturnType<typeof setupServer>;

// One server per worker, even if this module is evaluated twice. On Windows,
// Vitest can load the same file under two cache keys when the drive letter's
// case differs (d:/ vs D:/), which would otherwise give setup.ts and the test
// files different, unconnected server instances.
const globalForMsw = globalThis as typeof globalThis & { __mswServer?: TestServer };

export const server: TestServer = (globalForMsw.__mswServer ??= setupServer(...defaultHandlers));
