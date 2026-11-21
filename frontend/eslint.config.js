import js from '@eslint/js'
import globals from 'globals'
import reactHooks from 'eslint-plugin-react-hooks'
import reactRefresh from 'eslint-plugin-react-refresh'
import tseslint from 'typescript-eslint'
import { defineConfig, globalIgnores } from 'eslint/config'

export default defineConfig([
  globalIgnores(['dist']),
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
])
