import { apiFetch } from './authApi';

export type ExtractionStatus = 'PENDING' | 'EXTRACTED' | 'NO_TEXT' | 'FAILED';
export type DocumentStatus = 'ACTIVE' | 'REMOVED';

export interface ChapterDocumentResponse {
  id: number;
  chapterId: number;
  displayName: string;
  originalFileName: string;
  contentType: string;
  sizeBytes: number;
  extractionStatus: ExtractionStatus;
  extractionMessage: string | null;
  isChatbotSource: boolean;
  status: DocumentStatus;
  uploadedBy: number;
  createdAt: string;
  updatedAt: string;
}

export interface ChapterDocumentUpdateRequest {
  displayName?: string;
  isChatbotSource?: boolean;
  status?: DocumentStatus;
}

/**
 * POST /api/admin/chapters/{chapterId}/documents
 * Uploads a curriculum document (PDF, DOCX, PPTX) for extraction.
 */
export async function uploadChapterDocument(
  chapterId: number,
  file: File,
  displayName?: string,
  isChatbotSource?: boolean
): Promise<ChapterDocumentResponse> {
  const formData = new FormData();
  formData.append('file', file);
  if (displayName && displayName.trim()) {
    formData.append('displayName', displayName.trim());
  }
  if (isChatbotSource !== undefined) {
    formData.append('isChatbotSource', String(isChatbotSource));
  }

  return apiFetch<ChapterDocumentResponse>(`/api/admin/chapters/${chapterId}/documents`, {
    method: 'POST',
    body: formData,
  });
}

/**
 * GET /api/admin/chapters/{chapterId}/documents
 * Lists documents for a chapter.
 */
export async function listChapterDocuments(
  chapterId: number,
  includeRemoved: boolean = false
): Promise<ChapterDocumentResponse[]> {
  const qs = includeRemoved ? '?includeRemoved=true' : '';
  return apiFetch<ChapterDocumentResponse[]>(`/api/admin/chapters/${chapterId}/documents${qs}`);
}

/**
 * PATCH /api/admin/documents/{id}
 * Renames, updates chatbot source flag, or marks document as REMOVED.
 */
export async function updateChapterDocument(
  id: number,
  payload: ChapterDocumentUpdateRequest
): Promise<ChapterDocumentResponse> {
  return apiFetch<ChapterDocumentResponse>(`/api/admin/documents/${id}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  });
}
