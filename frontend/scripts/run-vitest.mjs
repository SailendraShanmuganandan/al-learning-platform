// Starts Vitest from the canonical path of this package.
//
// Why: on Windows a shell can report the working directory with a lower-case
// drive letter (d:\...), while Vite resolves files to the real path (D:\...).
// Node then loads `vitest` twice, from file:///d:/ and file:///D:/, so test
// files and setup files get different `expect`/module instances (jest-dom
// matchers "disappear", MSW handlers don't apply). Running from the real path
// avoids that. On Linux/macOS this is a no-op apart from the extra process.
import { spawnSync } from 'node:child_process';
import { realpathSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const packageDir = realpathSync.native(join(dirname(fileURLToPath(import.meta.url)), '..'));
const vitestBin = join(packageDir, 'node_modules', 'vitest', 'vitest.mjs');

const result = spawnSync(process.execPath, [vitestBin, ...process.argv.slice(2)], {
  cwd: packageDir,
  stdio: 'inherit',
});

process.exit(result.status ?? 1);
