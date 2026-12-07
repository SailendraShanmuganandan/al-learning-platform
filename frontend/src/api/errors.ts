/**
 * The error body thrown by apiFetch/handleResponse: the JSON produced by the
 * backend's GlobalExceptionHandler (timestamp/status/error/message, plus `code`
 * and any detail keys for domain errors such as checkout conflicts).
 */
export interface ApiErrorBody {
  timestamp?: string;
  status?: number;
  error?: string;
  code?: string;
  message?: string;
  fields?: Record<string, string>;
  [detail: string]: unknown;
}

/**
 * Narrows a caught value to the backend error shape. Anything thrown by the
 * API layer is an object; Error instances also fit (they carry `message`).
 * Non-objects yield an empty view so property reads are always safe.
 */
export function asApiError(err: unknown): ApiErrorBody {
  return typeof err === 'object' && err !== null ? (err as ApiErrorBody) : {};
}

/**
 * `err.message` when it is a non-empty string, otherwise `fallback` — the
 * `err.message || 'fallback'` pattern used across the commerce pages.
 */
export function apiErrorMessage(err: unknown, fallback: string): string {
  const message = asApiError(err).message;
  return typeof message === 'string' && message ? message : fallback;
}
