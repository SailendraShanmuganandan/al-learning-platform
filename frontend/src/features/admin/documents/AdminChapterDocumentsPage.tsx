import { useState, useEffect, useRef, type FormEvent } from 'react';
import { PageHeader } from '../../../components/layout/PageHeader';
import { ChapterPicker } from '../../learning-admin/components/ChapterPicker';
import {
  listChapterDocuments,
  uploadChapterDocument,
  updateChapterDocument,
  type ChapterDocumentResponse,
  type ExtractionStatus,
} from '../../../api/adminChapterDocumentApi';
import {
  FileText,
  UploadCloud,
  CheckCircle2,
  AlertTriangle,
  XCircle,
  Clock,
  Trash2,
  Edit2,
  Bot,
  RefreshCw,
  ShieldAlert,
  Info,
  Check,
  X,
  BookOpen,
} from 'lucide-react';

const MAX_FILE_SIZE_BYTES = 20 * 1024 * 1024; // 20 MB

export default function AdminChapterDocumentsPage() {
  const [selectedSubjectId, setSelectedSubjectId] = useState<number | null>(null);
  const [selectedChapterId, setSelectedChapterId] = useState<number | null>(null);

  // Document list state
  const [documents, setDocuments] = useState<ChapterDocumentResponse[]>([]);
  const [loading, setLoading] = useState(false);
  const [listError, setListError] = useState<string | null>(null);
  const [includeRemoved, setIncludeRemoved] = useState(false);

  // Upload state
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [displayName, setDisplayName] = useState('');
  const [isChatbotSource, setIsChatbotSource] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState<string | null>(null);
  const [uploadSuccess, setUploadSuccess] = useState<string | null>(null);
  const [isDragging, setIsDragging] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);

  // Rename modal state
  const [renameTarget, setRenameTarget] = useState<ChapterDocumentResponse | null>(null);
  const [newDisplayName, setNewDisplayName] = useState('');
  const [renaming, setRenaming] = useState(false);
  const [renameError, setRenameError] = useState<string | null>(null);

  // Remove confirmation modal state
  const [removeTarget, setRemoveTarget] = useState<ChapterDocumentResponse | null>(null);
  const [removing, setRemoving] = useState(false);
  const [removeError, setRemoveError] = useState<string | null>(null);

  // Toggle chatbot updating ID
  const [togglingChatbotId, setTogglingChatbotId] = useState<number | null>(null);

  // Load documents when chapter selection or includeRemoved changes
  useEffect(() => {
    if (!selectedChapterId) {
      setDocuments([]);
      setListError(null);
      return;
    }
    loadDocuments(selectedChapterId, includeRemoved);
  }, [selectedChapterId, includeRemoved]);

  async function loadDocuments(chapterId: number, withRemoved: boolean) {
    setLoading(true);
    setListError(null);
    try {
      const data = await listChapterDocuments(chapterId, withRemoved);
      setDocuments(data);
    } catch (err) {
      setListError(err instanceof Error ? err.message : 'Failed to load chapter documents');
      setDocuments([]);
    } finally {
      setLoading(false);
    }
  }

  function handleSelectionChange(chapterId: number | null, subjectId: number | null) {
    setSelectedChapterId(chapterId);
    setSelectedSubjectId(subjectId);
    setUploadError(null);
    setUploadSuccess(null);
  }

  // File selection & validation
  function handleFileSelected(file: File | null) {
    setUploadError(null);
    setUploadSuccess(null);

    if (!file) {
      setSelectedFile(null);
      return;
    }

    if (file.size > MAX_FILE_SIZE_BYTES) {
      setUploadError(`File "${file.name}" exceeds the maximum allowed size of 20 MB (${(file.size / (1024 * 1024)).toFixed(1)} MB).`);
      setSelectedFile(null);
      if (fileInputRef.current) fileInputRef.current.value = '';
      return;
    }

    const lower = file.name.toLowerCase();
    if (!lower.endsWith('.pdf') && !lower.endsWith('.docx') && !lower.endsWith('.pptx')) {
      setUploadError(`File "${file.name}" has an unsupported format. Only PDF, DOCX, and PPTX documents are accepted.`);
      setSelectedFile(null);
      if (fileInputRef.current) fileInputRef.current.value = '';
      return;
    }

    setSelectedFile(file);
    if (!displayName.trim()) {
      // Pre-fill display name without extension
      const baseName = file.name.replace(/\.[^/.]+$/, '');
      setDisplayName(baseName);
    }
  }

  async function handleUploadSubmit(e: FormEvent) {
    e.preventDefault();
    if (!selectedChapterId) {
      setUploadError('Please select a curriculum chapter first.');
      return;
    }
    if (!selectedFile) {
      setUploadError('Please select a PDF, DOCX, or PPTX file to upload.');
      return;
    }

    setUploading(true);
    setUploadError(null);
    setUploadSuccess(null);

    try {
      const uploaded = await uploadChapterDocument(
        selectedChapterId,
        selectedFile,
        displayName.trim() || undefined,
        isChatbotSource
      );

      setUploadSuccess(`"${uploaded.displayName}" uploaded successfully. Extraction status: ${uploaded.extractionStatus}.`);
      setSelectedFile(null);
      setDisplayName('');
      setIsChatbotSource(false);
      if (fileInputRef.current) fileInputRef.current.value = '';

      // Reload document list
      loadDocuments(selectedChapterId, includeRemoved);
    } catch (err) {
      setUploadError(err instanceof Error ? err.message : 'Upload failed. Please check the file and try again.');
    } finally {
      setUploading(false);
    }
  }

  // Chatbot toggle handler
  async function handleToggleChatbot(doc: ChapterDocumentResponse) {
    if (doc.status === 'REMOVED' || doc.extractionStatus !== 'EXTRACTED') {
      return;
    }

    setTogglingChatbotId(doc.id);
    try {
      const updated = await updateChapterDocument(doc.id, {
        isChatbotSource: !doc.isChatbotSource,
      });
      setDocuments(prev => prev.map(d => (d.id === updated.id ? updated : d)));
    } catch (err) {
      alert(err instanceof Error ? err.message : 'Failed to update chatbot source designation');
    } finally {
      setTogglingChatbotId(null);
    }
  }

  // Rename handlers
  function openRenameModal(doc: ChapterDocumentResponse) {
    setRenameTarget(doc);
    setNewDisplayName(doc.displayName);
    setRenameError(null);
  }

  async function handleRenameSubmit(e: FormEvent) {
    e.preventDefault();
    if (!renameTarget || !newDisplayName.trim()) return;

    setRenaming(true);
    setRenameError(null);
    try {
      const updated = await updateChapterDocument(renameTarget.id, {
        displayName: newDisplayName.trim(),
      });
      setDocuments(prev => prev.map(d => (d.id === updated.id ? updated : d)));
      setRenameTarget(null);
    } catch (err) {
      setRenameError(err instanceof Error ? err.message : 'Failed to rename document');
    } finally {
      setRenaming(false);
    }
  }

  // Remove handlers
  function openRemoveModal(doc: ChapterDocumentResponse) {
    setRemoveTarget(doc);
    setRemoveError(null);
  }

  async function handleConfirmRemove() {
    if (!removeTarget) return;

    setRemoving(true);
    setRemoveError(null);
    try {
      const updated = await updateChapterDocument(removeTarget.id, {
        status: 'REMOVED',
      });
      if (includeRemoved) {
        setDocuments(prev => prev.map(d => (d.id === updated.id ? updated : d)));
      } else {
        setDocuments(prev => prev.filter(d => d.id !== updated.id));
      }
      setRemoveTarget(null);
    } catch (err) {
      setRemoveError(err instanceof Error ? err.message : 'Failed to remove document');
    } finally {
      setRemoving(false);
    }
  }

  function formatBytes(bytes: number): string {
    if (bytes === 0) return '0 Bytes';
    const k = 1024;
    const sizes = ['Bytes', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
  }

  function renderExtractionBadge(status: ExtractionStatus, message: string | null) {
    switch (status) {
      case 'EXTRACTED':
        return (
          <div className="flex flex-col gap-0.5">
            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-emerald-500/10 text-emerald-600 dark:text-emerald-400">
              <CheckCircle2 size={12} />
              Extracted
            </span>
            {message && (
              <span className="text-[11px] text-muted-foreground flex items-center gap-1 mt-0.5" title={message}>
                <Info size={11} className="text-amber-500 shrink-0" />
                <span className="truncate max-w-[180px]">{message}</span>
              </span>
            )}
          </div>
        );
      case 'NO_TEXT':
        return (
          <div className="flex flex-col gap-0.5">
            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-amber-500/10 text-amber-600 dark:text-amber-400">
              <AlertTriangle size={12} />
              No Text
            </span>
            <span className="text-[11px] text-amber-600/90 dark:text-amber-400/90 max-w-[220px] leading-tight mt-0.5" title={message || ''}>
              {message || 'Scanned or image-only file'}
            </span>
          </div>
        );
      case 'FAILED':
        return (
          <div className="flex flex-col gap-0.5">
            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-destructive/10 text-destructive">
              <XCircle size={12} />
              Failed
            </span>
            <span className="text-[11px] text-destructive/90 max-w-[220px] leading-tight mt-0.5" title={message || ''}>
              {message || 'Could not parse document structure'}
            </span>
          </div>
        );
      case 'PENDING':
      default:
        return (
          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-muted text-muted-foreground">
            <Clock size={12} />
            Pending
          </span>
        );
    }
  }

  function getFormatBadge(contentType: string, fileName: string) {
    const isPdf = contentType.includes('pdf') || fileName.toLowerCase().endsWith('.pdf');
    const isDocx = contentType.includes('word') || fileName.toLowerCase().endsWith('.docx');
    const isPptx = contentType.includes('presentation') || fileName.toLowerCase().endsWith('.pptx');

    if (isPdf) {
      return (
        <span className="px-2 py-0.5 rounded text-[11px] font-bold uppercase tracking-wider bg-rose-500/10 text-rose-600 dark:text-rose-400">
          PDF
        </span>
      );
    }
    if (isDocx) {
      return (
        <span className="px-2 py-0.5 rounded text-[11px] font-bold uppercase tracking-wider bg-blue-500/10 text-blue-600 dark:text-blue-400">
          DOCX
        </span>
      );
    }
    if (isPptx) {
      return (
        <span className="px-2 py-0.5 rounded text-[11px] font-bold uppercase tracking-wider bg-amber-500/10 text-amber-600 dark:text-amber-400">
          PPTX
        </span>
      );
    }
    return (
      <span className="px-2 py-0.5 rounded text-[11px] font-bold uppercase tracking-wider bg-muted text-muted-foreground">
        FILE
      </span>
    );
  }

  return (
    <div className="space-y-6">
      {/* Header */}
      <PageHeader
        title="Chapter Documents"
        description="Upload and manage curriculum source documents (PDF, DOCX, PPTX). Text is automatically extracted to power AI question generation and student chatbot grounding."
      />

      {/* Chapter Selection Card */}
      <div className="p-6 rounded-2xl border border-border bg-card shadow-xs space-y-4">
        <h2 className="text-sm font-semibold text-foreground flex items-center gap-2">
          <BookOpen size={16} className="text-primary" />
          <span>Select Curriculum Chapter</span>
        </h2>

        <ChapterPicker
          selectedSubjectId={selectedSubjectId}
          selectedChapterId={selectedChapterId}
          onSelectionChange={handleSelectionChange}
          allowAllSubjects={false}
          allowAllChapters={false}
          syncWithUrl={true}
        />
      </div>

      {selectedChapterId ? (
        <>
          {/* Upload Area Card */}
          <div className="p-6 rounded-2xl border border-border bg-card shadow-xs space-y-5">
            <div className="flex items-center justify-between border-b border-border pb-3">
              <div>
                <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
                  <UploadCloud size={18} className="text-primary" />
                  <span>Upload Chapter Document</span>
                </h3>
                <p className="text-xs text-muted-foreground mt-0.5">
                  Accepts PDF, DOCX, or PPTX up to 20 MB. Content is validated and text is automatically extracted.
                </p>
              </div>
            </div>

            {/* FR-DOC-06 Prominent Copyright / AI Third-Party Notice */}
            <div className="p-4 rounded-xl border border-amber-500/30 bg-amber-500/10 text-amber-900 dark:text-amber-200 flex items-start gap-3">
              <ShieldAlert size={20} className="text-amber-600 dark:text-amber-400 shrink-0 mt-0.5" />
              <div className="text-xs space-y-1">
                <p className="font-semibold text-sm">Legal & AI Processing Notice (FR-DOC-06)</p>
                <p>
                  <strong>You are responsible for having the right to process this material with a third-party AI service.</strong>
                  Ensure documents do not contain sensitive personal data, proprietary exam secrets, or copyrighted content without authorization.
                </p>
              </div>
            </div>

            {uploadError && (
              <div className="p-3.5 rounded-xl border border-destructive/30 bg-destructive/10 text-destructive text-xs flex items-center gap-2">
                <AlertTriangle size={15} className="shrink-0" />
                <span>{uploadError}</span>
              </div>
            )}

            {uploadSuccess && (
              <div className="p-3.5 rounded-xl border border-emerald-500/30 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 text-xs flex items-center gap-2">
                <CheckCircle2 size={15} className="shrink-0" />
                <span>{uploadSuccess}</span>
              </div>
            )}

            <form onSubmit={handleUploadSubmit} className="space-y-4">
              {/* Drag and Drop Zone */}
              <div
                onDragOver={e => {
                  e.preventDefault();
                  setIsDragging(true);
                }}
                onDragLeave={() => setIsDragging(false)}
                onDrop={e => {
                  e.preventDefault();
                  setIsDragging(false);
                  if (e.dataTransfer.files && e.dataTransfer.files[0]) {
                    handleFileSelected(e.dataTransfer.files[0]);
                  }
                }}
                onClick={() => fileInputRef.current?.click()}
                className={`border-2 border-dashed rounded-xl p-8 text-center cursor-pointer transition ${
                  isDragging
                    ? 'border-primary bg-primary/5'
                    : selectedFile
                    ? 'border-emerald-500/50 bg-emerald-500/5'
                    : 'border-border hover:border-primary/50 hover:bg-muted/30'
                }`}
              >
                <input
                  ref={fileInputRef}
                  type="file"
                  accept=".pdf,.docx,.pptx"
                  className="hidden"
                  onChange={e => {
                    if (e.target.files && e.target.files[0]) {
                      handleFileSelected(e.target.files[0]);
                    }
                  }}
                />

                <div className="flex flex-col items-center justify-center gap-2">
                  {selectedFile ? (
                    <>
                      <div className="w-12 h-12 rounded-full bg-emerald-500/10 text-emerald-600 flex items-center justify-center">
                        <FileText size={24} />
                      </div>
                      <div>
                        <p className="text-sm font-semibold text-foreground">{selectedFile.name}</p>
                        <p className="text-xs text-muted-foreground mt-0.5">
                          {formatBytes(selectedFile.size)} • Click or drop another file to replace
                        </p>
                      </div>
                    </>
                  ) : (
                    <>
                      <div className="w-12 h-12 rounded-full bg-primary/10 text-primary flex items-center justify-center">
                        <UploadCloud size={24} />
                      </div>
                      <div>
                        <p className="text-sm font-semibold text-foreground">
                          Drop curriculum document here, or <span className="text-primary underline">browse</span>
                        </p>
                        <p className="text-xs text-muted-foreground mt-0.5">
                          PDF, DOCX, or PPTX (Max 20 MB)
                        </p>
                      </div>
                    </>
                  )}
                </div>
              </div>

              {/* Form Options */}
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-2">
                <div>
                  <label className="block text-xs font-semibold text-foreground mb-1">
                    Display Name (Optional)
                  </label>
                  <input
                    type="text"
                    value={displayName}
                    onChange={e => setDisplayName(e.target.value)}
                    placeholder="e.g. Unit 3 Complete Study Notes"
                    className="w-full px-3 py-2 text-xs rounded-xl border border-border bg-background focus:outline-hidden focus:ring-2 focus:ring-primary/20 focus:border-primary"
                  />
                  <p className="text-[11px] text-muted-foreground mt-1">
                    Leave blank to use original filename.
                  </p>
                </div>

                <div className="flex flex-col justify-center">
                  <label className="flex items-start gap-2.5 cursor-pointer pt-2">
                    <input
                      type="checkbox"
                      checked={isChatbotSource}
                      onChange={e => setIsChatbotSource(e.target.checked)}
                      className="mt-0.5 rounded border-border text-primary focus:ring-primary h-4 w-4"
                    />
                    <div>
                      <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                        <Bot size={14} className="text-primary" />
                        Use as Chatbot Knowledge Source
                      </span>
                      <p className="text-[11px] text-muted-foreground mt-0.5">
                        Permit the student AI chatbot to reference this material (only active if text extraction succeeds).
                      </p>
                    </div>
                  </label>
                </div>
              </div>

              {/* Submit Button */}
              <div className="pt-2 flex justify-end">
                <button
                  type="submit"
                  disabled={!selectedFile || uploading}
                  className="inline-flex items-center justify-center gap-2 px-5 py-2.5 text-xs font-semibold rounded-xl bg-primary text-primary-foreground hover:bg-primary/90 transition shadow-xs disabled:opacity-50 disabled:cursor-not-allowed"
                >
                  {uploading ? (
                    <>
                      <RefreshCw size={14} className="animate-spin" />
                      <span>Validating & Extracting Text...</span>
                    </>
                  ) : (
                    <>
                      <UploadCloud size={14} />
                      <span>Upload & Extract</span>
                    </>
                  )}
                </button>
              </div>
            </form>
          </div>

          {/* Documents Table Card */}
          <div className="p-6 rounded-2xl border border-border bg-card shadow-xs space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 border-b border-border pb-4">
              <div>
                <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
                  <FileText size={18} className="text-primary" />
                  <span>Chapter Source Documents</span>
                  <span className="text-xs px-2 py-0.5 rounded-full bg-muted text-muted-foreground font-normal">
                    {documents.length}
                  </span>
                </h3>
                <p className="text-xs text-muted-foreground mt-0.5">
                  Curriculum files available for question generation and chatbot grounding.
                </p>
              </div>

              <div className="flex items-center gap-4">
                <label className="flex items-center gap-2 text-xs text-muted-foreground cursor-pointer select-none">
                  <input
                    type="checkbox"
                    checked={includeRemoved}
                    onChange={e => setIncludeRemoved(e.target.checked)}
                    className="rounded border-border text-primary focus:ring-primary h-3.5 w-3.5"
                  />
                  <span>Show removed documents</span>
                </label>

                <button
                  type="button"
                  onClick={() => loadDocuments(selectedChapterId, includeRemoved)}
                  disabled={loading}
                  className="p-2 text-muted-foreground hover:text-foreground rounded-lg border border-border hover:bg-muted/50 transition"
                  title="Refresh documents"
                >
                  <RefreshCw size={14} className={loading ? 'animate-spin' : ''} />
                </button>
              </div>
            </div>

            {listError && (
              <div className="p-3.5 rounded-xl border border-destructive/30 bg-destructive/10 text-destructive text-xs flex items-center justify-between">
                <span>{listError}</span>
                <button
                  onClick={() => loadDocuments(selectedChapterId, includeRemoved)}
                  className="underline hover:no-underline font-semibold ml-2"
                >
                  Retry
                </button>
              </div>
            )}

            {loading && documents.length === 0 ? (
              <div className="py-12 text-center text-muted-foreground text-xs flex flex-col items-center gap-2">
                <RefreshCw size={20} className="animate-spin text-primary" />
                <span>Loading chapter documents...</span>
              </div>
            ) : documents.length === 0 ? (
              <div className="py-12 text-center text-muted-foreground text-xs border border-dashed border-border rounded-xl bg-muted/10 space-y-1">
                <FileText size={28} className="mx-auto text-muted-foreground/40 mb-2" />
                <p className="font-semibold text-foreground">No documents uploaded yet</p>
                <p>Upload lecture notes, syllabi, or slides above to ground AI generation.</p>
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead>
                    <tr className="border-b border-border text-muted-foreground font-semibold">
                      <th className="py-3 px-4">Document</th>
                      <th className="py-3 px-3">Format</th>
                      <th className="py-3 px-3">Size</th>
                      <th className="py-3 px-3">Uploaded</th>
                      <th className="py-3 px-4">Extraction Status</th>
                      <th className="py-3 px-3 text-center">Chatbot Source</th>
                      <th className="py-3 px-3 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border">
                    {documents.map(doc => {
                      const isRemoved = doc.status === 'REMOVED';
                      const canBeChatbot = !isRemoved && doc.extractionStatus === 'EXTRACTED';

                      return (
                        <tr
                          key={doc.id}
                          className={`hover:bg-muted/30 transition ${
                            isRemoved ? 'opacity-50 bg-muted/10' : ''
                          }`}
                        >
                          {/* Name */}
                          <td className="py-3.5 px-4">
                            <div className="flex flex-col">
                              <span className="font-semibold text-foreground flex items-center gap-2">
                                <span>{doc.displayName}</span>
                                {isRemoved && (
                                  <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-destructive/10 text-destructive">
                                    REMOVED
                                  </span>
                                )}
                              </span>
                              <span className="text-[11px] text-muted-foreground">
                                {doc.originalFileName}
                              </span>
                            </div>
                          </td>

                          {/* Format */}
                          <td className="py-3.5 px-3">
                            {getFormatBadge(doc.contentType, doc.originalFileName)}
                          </td>

                          {/* Size */}
                          <td className="py-3.5 px-3 text-muted-foreground font-mono">
                            {formatBytes(doc.sizeBytes)}
                          </td>

                          {/* Uploaded date */}
                          <td className="py-3.5 px-3 text-muted-foreground whitespace-nowrap">
                            {new Date(doc.createdAt).toLocaleDateString(undefined, {
                              year: 'numeric',
                              month: 'short',
                              day: 'numeric',
                            })}
                          </td>

                          {/* Extraction Status */}
                          <td className="py-3.5 px-4">
                            {renderExtractionBadge(doc.extractionStatus, doc.extractionMessage)}
                          </td>

                          {/* Chatbot Source Toggle */}
                          <td className="py-3.5 px-3 text-center">
                            <div className="inline-flex flex-col items-center">
                              <button
                                type="button"
                                disabled={!canBeChatbot || togglingChatbotId === doc.id}
                                onClick={() => handleToggleChatbot(doc)}
                                title={
                                  isRemoved
                                    ? 'Cannot enable chatbot on removed documents'
                                    : doc.extractionStatus !== 'EXTRACTED'
                                    ? 'Chatbot source requires successful text extraction'
                                    : doc.isChatbotSource
                                    ? 'Click to disable as chatbot source'
                                    : 'Click to enable as chatbot source'
                                }
                                className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-hidden ${
                                  !canBeChatbot
                                    ? 'opacity-40 cursor-not-allowed bg-muted'
                                    : doc.isChatbotSource
                                    ? 'bg-primary'
                                    : 'bg-muted'
                                }`}
                              >
                                <span
                                  className={`pointer-events-none inline-block h-4 w-4 transform rounded-full bg-white shadow-sm ring-0 transition duration-200 ease-in-out ${
                                    doc.isChatbotSource ? 'translate-x-4' : 'translate-x-0'
                                  }`}
                                />
                              </button>
                              {doc.isChatbotSource && (
                                <span className="text-[10px] text-primary font-semibold mt-0.5">Active</span>
                              )}
                            </div>
                          </td>

                          {/* Actions */}
                          <td className="py-3.5 px-3 text-right whitespace-nowrap">
                            {!isRemoved ? (
                              <div className="inline-flex items-center gap-1">
                                <button
                                  type="button"
                                  onClick={() => openRenameModal(doc)}
                                  className="p-1.5 text-muted-foreground hover:text-foreground rounded-lg hover:bg-muted transition"
                                  title="Rename document"
                                >
                                  <Edit2 size={14} />
                                </button>
                                <button
                                  type="button"
                                  onClick={() => openRemoveModal(doc)}
                                  className="p-1.5 text-muted-foreground hover:text-destructive rounded-lg hover:bg-destructive/10 transition"
                                  title="Remove document"
                                >
                                  <Trash2 size={14} />
                                </button>
                              </div>
                            ) : (
                              <span className="text-[11px] text-muted-foreground italic">
                                Read-only
                              </span>
                            )}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      ) : (
        <div className="py-16 text-center text-muted-foreground text-xs border border-dashed border-border rounded-2xl bg-card shadow-xs">
          <BookOpen size={32} className="mx-auto text-muted-foreground/30 mb-3" />
          <p className="font-semibold text-sm text-foreground">Select a Curriculum Chapter</p>
          <p className="max-w-md mx-auto mt-1">
            Choose both a subject and a chapter above to view existing source documents and upload new curriculum materials.
          </p>
        </div>
      )}

      {/* Rename Modal */}
      {renameTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="bg-card border border-border rounded-2xl p-6 max-w-md w-full shadow-lg space-y-4">
            <div className="flex items-center justify-between">
              <h4 className="text-sm font-semibold text-foreground flex items-center gap-2">
                <Edit2 size={16} className="text-primary" />
                <span>Rename Document</span>
              </h4>
              <button
                type="button"
                onClick={() => setRenameTarget(null)}
                className="text-muted-foreground hover:text-foreground"
              >
                <X size={16} />
              </button>
            </div>

            {renameError && (
              <div className="p-3 rounded-xl border border-destructive/30 bg-destructive/10 text-destructive text-xs">
                {renameError}
              </div>
            )}

            <form onSubmit={handleRenameSubmit} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-foreground mb-1">
                  Display Name
                </label>
                <input
                  type="text"
                  value={newDisplayName}
                  onChange={e => setNewDisplayName(e.target.value)}
                  className="w-full px-3 py-2 text-xs rounded-xl border border-border bg-background focus:outline-hidden focus:ring-2 focus:ring-primary/20 focus:border-primary"
                  required
                />
                <p className="text-[11px] text-muted-foreground mt-1">
                  Original file: {renameTarget.originalFileName}
                </p>
              </div>

              <div className="flex items-center justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setRenameTarget(null)}
                  className="px-4 py-2 text-xs font-semibold rounded-xl border border-border text-foreground hover:bg-muted transition"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={renaming || !newDisplayName.trim()}
                  className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold rounded-xl bg-primary text-primary-foreground hover:bg-primary/90 transition disabled:opacity-50"
                >
                  {renaming ? <RefreshCw size={13} className="animate-spin" /> : <Check size={13} />}
                  <span>Save</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Remove Confirmation Modal */}
      {removeTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="bg-card border border-border rounded-2xl p-6 max-w-md w-full shadow-lg space-y-4">
            <div className="flex items-center gap-3 text-destructive">
              <div className="w-10 h-10 rounded-full bg-destructive/10 flex items-center justify-center shrink-0">
                <AlertTriangle size={20} />
              </div>
              <div>
                <h4 className="text-sm font-semibold text-foreground">Remove Document</h4>
                <p className="text-xs text-muted-foreground">This action cannot be undone.</p>
              </div>
            </div>

            <p className="text-xs text-muted-foreground leading-relaxed">
              Are you sure you want to remove <strong>"{removeTarget.displayName}"</strong>?
              It will immediately become unusable for AI question generation and the student chatbot. The file remains archived for audit purposes.
            </p>

            {removeError && (
              <div className="p-3 rounded-xl border border-destructive/30 bg-destructive/10 text-destructive text-xs">
                {removeError}
              </div>
            )}

            <div className="flex items-center justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setRemoveTarget(null)}
                className="px-4 py-2 text-xs font-semibold rounded-xl border border-border text-foreground hover:bg-muted transition"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={removing}
                onClick={handleConfirmRemove}
                className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold rounded-xl bg-destructive text-destructive-foreground hover:bg-destructive/90 transition disabled:opacity-50"
              >
                {removing ? <RefreshCw size={13} className="animate-spin" /> : <Trash2 size={13} />}
                <span>Remove Document</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
