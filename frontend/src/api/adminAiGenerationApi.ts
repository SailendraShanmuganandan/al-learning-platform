import { apiFetch } from './authApi';

export type JobStatus = 'PENDING' | 'RUNNING' | 'DONE' | 'FAILED';

export interface QuestionGenerationJobResponse {
  jobId: number;
  chapterId: number;
  documentId: number;
  documentDisplayName: string;
  status: JobStatus;
  requestedCount: number;
  generatedCount: number;
  rejectedCount: number;
  language: string;
  errorMessage: string | null;
  createdBy: number;
  createdAt: string;
  startedAt: string | null;
  completedAt: string | null;
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  size: number;
  number: number;
  first: boolean;
  last: boolean;
}

export interface JobStartJsonPayload {
  documentId: number;
  questionCount?: number;
  language?: string;
}

/**
 * POST /api/admin/chapters/{chapterId}/question-generation-jobs (JSON)
 */
export async function startQuestionGenerationJob(
  chapterId: number,
  payload: JobStartJsonPayload
): Promise<QuestionGenerationJobResponse> {
  return apiFetch<QuestionGenerationJobResponse>(`/api/admin/chapters/${chapterId}/question-generation-jobs`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

/**
 * POST /api/admin/chapters/{chapterId}/question-generation-jobs (multipart/form-data)
 */
export async function startQuestionGenerationJobWithFile(
  chapterId: number,
  file: File,
  displayName?: string,
  isChatbotSource?: boolean,
  questionCount?: number,
  language?: string
): Promise<QuestionGenerationJobResponse> {
  const formData = new FormData();
  formData.append('file', file);
  if (displayName && displayName.trim()) {
    formData.append('displayName', displayName.trim());
  }
  if (isChatbotSource !== undefined) {
    formData.append('isChatbotSource', String(isChatbotSource));
  }
  if (questionCount !== undefined) {
    formData.append('questionCount', String(questionCount));
  }
  if (language && language.trim()) {
    formData.append('language', language.trim().toUpperCase());
  }

  return apiFetch<QuestionGenerationJobResponse>(`/api/admin/chapters/${chapterId}/question-generation-jobs`, {
    method: 'POST',
    body: formData,
  });
}

/**
 * GET /api/admin/question-generation-jobs/{id}
 */
export async function getQuestionGenerationJob(id: number): Promise<QuestionGenerationJobResponse> {
  return apiFetch<QuestionGenerationJobResponse>(`/api/admin/question-generation-jobs/${id}`);
}

/**
 * GET /api/admin/question-generation-jobs?chapterId=&status=&page=&size=
 */
export async function listQuestionGenerationJobs(
  chapterId?: number,
  status?: JobStatus,
  page: number = 0,
  size: number = 20
): Promise<PageResponse<QuestionGenerationJobResponse>> {
  const query = new URLSearchParams();
  if (chapterId) query.set('chapterId', String(chapterId));
  if (status) query.set('status', status);
  query.set('page', String(page));
  query.set('size', String(size));

  return apiFetch<PageResponse<QuestionGenerationJobResponse>>(`/api/admin/question-generation-jobs?${query.toString()}`);
}
