# Chapter Source Documents (SRS 3.19, FR-DOC-01 to FR-DOC-06, BR-41)

## 1. Overview
The Chapter Source Documents module enables administrators to upload curriculum material (PDF, DOCX, PPTX) to specific curriculum chapters. The backend:
1. Validates files by **actual content magic bytes** using Apache Tika (rejecting renamed executables, text files, or malicious binaries).
2. Enforces a **20 MB size limit** (`DOCUMENTS_MAX_SIZE_MB`).
3. Stores binary files in storage using **cryptographically random UUID keys** (never derived from the user's filename or path).
4. Extracts clean text using **Apache PDFBox** (for PDF) and **Apache POI** (for DOCX and PPTX).
5. Normalizes text, protects against abuse (decompression bombs, infinite loops, encryption, and timeout limits), and records the extraction status (`EXTRACTED`, `NO_TEXT`, or `FAILED`).
6. Enforces **strict privacy**: students and guests can never list, view, or download documents (FR-DOC-03). Extracted text and storage keys are never exposed in list responses (SEC-05).

---

## 2. Storage Providers
Documents can be stored in either local filesystem storage (development only) or S3-compatible cloud storage (production/staging).

### Configuration Properties & Environment Variables
| Environment Variable | Property Key | Default | Description |
|---|---|---|---|
| `STORAGE_TYPE` | `app.storage.type` | `local` | `local` (dev only) or `s3` (cloud storage) |
| `STORAGE_LOCAL_DIR` | `app.storage.documents-dir` | `./uploads/documents` | Directory where local files are saved |
| `DOCUMENTS_MAX_SIZE_MB` | `app.storage.documents-max-size-mb` | `20` | Max document file size in MB |
| `DOCUMENTS_MAX_EXTRACTED_CHARS` | `app.storage.documents-max-extracted-chars` | `2000000` | Max characters retained per document |
| `DOCUMENTS_EXTRACTION_TIMEOUT_SECONDS` | `app.storage.documents-extraction-timeout-seconds` | `30` | Timeout per extraction in seconds |
| `S3_ENDPOINT` | `s3.endpoint` | *(empty for AWS)* | Custom S3 endpoint URL (for R2, B2, MinIO) |
| `S3_REGION` | `s3.region` | `us-east-1` | S3 region |
| `S3_BUCKET` | `s3.bucket` | *(none)* | S3 bucket name |
| `S3_ACCESS_KEY` | `s3.access-key` | *(none)* | S3 access key / key ID |
| `S3_SECRET_KEY` | `s3.secret-key` | *(none)* | S3 secret access key |

> [!WARNING]
> According to **BR-41**, documents must **never** reside on the application server in production or staging environments. When running under the `staging` Spring profile with `STORAGE_TYPE=local`, the application logs a prominent startup warning.

---

## 3. Configuring S3-Compatible Cloud Storage

### Cloudflare R2
```bash
STORAGE_TYPE=s3
S3_ENDPOINT=https://<account_id>.r2.cloudflarestorage.com
S3_REGION=auto
S3_BUCKET=al-learning-documents
S3_ACCESS_KEY=<r2_access_key_id>
S3_SECRET_KEY=<r2_secret_access_key>
```

### Backblaze B2
```bash
STORAGE_TYPE=s3
S3_ENDPOINT=https://s3.<region>.backblazeb2.com
S3_REGION=<region>
S3_BUCKET=al-learning-documents
S3_ACCESS_KEY=<application_key_id>
S3_SECRET_KEY=<application_key>
```

### Local MinIO (Testing / Dev)
```bash
STORAGE_TYPE=s3
S3_ENDPOINT=http://localhost:9000
S3_REGION=us-east-1
S3_BUCKET=al-learning-documents
S3_ACCESS_KEY=minioadmin
S3_SECRET_KEY=minioadmin
```

---

## 4. REST API Endpoints (Admin Only)

All endpoints require the `ADMIN` role (`ROLE_ADMIN`). Anonymous requests return 401; student requests return 403.

### 1. `POST /api/admin/chapters/{chapterId}/documents`
Uploads a document for a chapter and extracts its text.
- **Content-Type**: `multipart/form-data`
- **Parameters**:
  - `file`: The binary document (`.pdf`, `.docx`, `.pptx`).
  - `displayName` (optional): Human-readable name. Defaults to the original filename.
  - `isChatbotSource` (optional, default `false`): If `true`, enables chatbot grounding once extraction succeeds.
- **Response** (`201 Created`):
```json
{
  "id": 1,
  "chapterId": 10,
  "displayName": "Unit 2 Notes",
  "originalFileName": "unit2_physics.pdf",
  "contentType": "application/pdf",
  "sizeBytes": 2048500,
  "extractionStatus": "EXTRACTED",
  "extractionMessage": null,
  "isChatbotSource": true,
  "status": "ACTIVE",
  "uploadedBy": 1,
  "createdAt": "2026-11-21T10:00:00Z",
  "updatedAt": "2026-11-21T10:00:00Z"
}
```
*Note: Even if extraction results in `NO_TEXT` or `FAILED`, the document record and binary are preserved with status so the admin can review the extraction message.*

### 2. `GET /api/admin/chapters/{chapterId}/documents`
Lists documents for a chapter.
- **Parameters**: `includeRemoved` (optional, default `false`).
- **Response** (`200 OK`): List of `ChapterDocumentResponse` objects.
- **Privacy Enforcement**: Responses **never** include `extractedText` or `storageKey`.

### 3. `PATCH /api/admin/documents/{id}`
Modifies document metadata, chatbot designation, or soft-removes the document.
- **Request Body**:
```json
{
  "displayName": "Updated Document Name",
  "isChatbotSource": true,
  "status": "REMOVED"
}
```
- **Rules**:
  - `isChatbotSource` can only be set to `true` when status is `ACTIVE` and `extractionStatus` is `EXTRACTED` (otherwise `400 Bad Request`).
  - Setting `status = REMOVED` soft-removes the document and automatically disables `isChatbotSource`.
  - Once removed, a document cannot be un-removed or edited (`400 Bad Request`).

---

## 5. Service Methods for Future AI Features
The `ChapterDocumentService` exposes dedicated, protected methods to be called internally by upcoming features (AI Question Generation, Mistake Explanations, Study Advice, and Chatbot):

```java
// 1. Retrieve all active documents with successfully extracted text for a chapter:
List<ChapterDocument> findUsableForGeneration(Long chapterId);

// 2. Retrieve extracted text for a specific document (fails if not ACTIVE + EXTRACTED):
String getExtractedText(Long documentId);

// 3. Retrieve all grounded chatbot knowledge documents for a chapter:
List<ChapterDocument> findChatbotSources(Long chapterId);
```
These methods ensure that corrupted, unextracted, or soft-removed documents can never be fed into prompt generators or AI models.
