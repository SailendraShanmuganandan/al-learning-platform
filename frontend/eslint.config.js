import js from '@eslint/js'
import globals from 'globals'
import reactHooks from 'eslint-plugin-react-hooks'
import reactRefresh from 'eslint-plugin-react-refresh'
import tseslint from 'typescript-eslint'
import { defineConfig, globalIgnores } from 'eslint/config'

export default defineConfig([
  globalIgnores(['dist', 'coverage']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      js.configs.recommended,
      tseslint.configs.recommended,
      reactHooks.configs.flat.recommended,
      reactRefresh.configs.vite,
    ],
    languageOptions: {
      globals: globals.browser,
    },
    rules: {
      // Closing drawers/menus on route change is an established pattern across
      // multiple layout files; the synchronous setState in effect is intentional.
      'react-hooks/set-state-in-effect': 'off',
      // react-hooks/immutability is too strict for our toggle patterns.
      'react-hooks/immutability': 'off',
    },
  },
  {
    // Test files and shared test helpers
    files: ['src/**/*.test.{ts,tsx}', 'src/test/**/*.{ts,tsx}'],
    languageOptions: {
      globals: { ...globals.browser, ...globals.node, ...globals.vitest },
    },
    rules: {
      // Test helpers export render utilities and factories alongside components.
      'react-refresh/only-export-components': 'off',
    },
  },
])
