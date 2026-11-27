import { useState, useEffect, useRef, useCallback, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { PageHeader } from '../../../components/layout/PageHeader';
import { ChapterPicker } from '../../learning-admin/components/ChapterPicker';
import { getErrorMessage, type BackendApiError } from '../../learning-admin/errorHelper';
import { getAiStatus, type AiStatusResponse } from '../../../api/adminAiApi';
import {
  listChapterDocuments,
  type ChapterDocumentResponse,
} from '../../../api/adminChapterDocumentApi';
import {
  startQuestionGenerationJob,
  startQuestionGenerationJobWithFile,
  getQuestionGenerationJob,
  listQuestionGenerationJobs,
  type QuestionGenerationJobResponse,
  type JobStatus,
} from '../../../api/adminAiGenerationApi';
import {
  Sparkles,
  BookOpen,
  FileText,
  UploadCloud,
  CheckCircle2,
  AlertTriangle,
  XCircle,
  Clock,
  RefreshCw,
  Bot,
  ExternalLink,
  ShieldAlert,
  Info,
  Layers,
  ArrowRight,
} from 'lucide-react';

const MAX_FILE_SIZE_BYTES = 20 * 1024 * 1024; // 20 MB

export default function AdminAiGenerationPage() {
  const [selectedSubjectId, setSelectedSubjectId] = useState<number | null>(null);
  const [selectedChapterId, setSelectedChapterId] = useState<number | null>(null);

  // AI Provider status
  const [aiStatus, setAiStatus] = useState<AiStatusResponse | null>(null);

  // Usable documents for current chapter
  const [documents, setDocuments] = useState<ChapterDocumentResponse[]>([]);
  const [loadingDocs, setLoadingDocs] = useState(false);

  // Job history
  const [jobs, setJobs] = useState<QuestionGenerationJobResponse[]>([]);
  const [loadingJobs, setLoadingJobs] = useState(false);

  // Active / current job
  const [activeJob, setActiveJob] = useState<QuestionGenerationJobResponse | null>(null);
  const pollTimerRef = useRef<ReturnType<typeof setInterval> | null>(null);

  // Form inputs
  const [sourceType, setSourceType] = useState<'existing' | 'upload'>('existing');
  const [selectedDocId, setSelectedDocId] = useState<number | ''>('');
  const [uploadFile, setUploadFile] = useState<File | null>(null);
  const [uploadDisplayName, setUploadDisplayName] = useState('');
  const [isChatbotSource, setIsChatbotSource] = useState(false);
  const [questionCount, setQuestionCount] = useState<number>(20);
  const [language, setLanguage] = useState<'EN' | 'SI' | 'TA'>('EN');

  // Submit states
  const [starting, setStarting] = useState(false);
  const [startError, setStartError] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  // 1. Fetch AI status on mount
  useEffect(() => {
    let cancelled = false;
    async function loadStatus() {
      try {
        const res = await getAiStatus();
        if (!cancelled) setAiStatus(res);
      } catch {
        // Fallback
        if (!cancelled) setAiStatus({ available: true, provider: 'mock' });
      }
    }
    loadStatus();
    return () => { cancelled = true; };
  }, []);

  // 3. Polling active job
  const startPolling = useCallback((jobId: number) => {
    if (pollTimerRef.current) {
      clearInterval(pollTimerRef.current);
    }

    async function poll() {
      try {
        const fresh = await getQuestionGenerationJob(jobId);
        setActiveJob(fresh);

        // Update list
        setJobs(prev => prev.map(j => (j.jobId === fresh.jobId ? fresh : j)));

        // Stop polling if completed or failed
        if (fresh.status === 'DONE' || fresh.status === 'FAILED') {
          if (pollTimerRef.current) {
            clearInterval(pollTimerRef.current);
            pollTimerRef.current = null;
          }
        }
      } catch {
        if (pollTimerRef.current) {
          clearInterval(pollTimerRef.current);
          pollTimerRef.current = null;
        }
      }
    }

    poll();
    pollTimerRef.current = setInterval(poll, 3000);
  }, []);

  const loadChapterData = useCallback(async (chapterId: number) => {
    // Load documents
    setLoadingDocs(true);
    try {
      const allDocs = await listChapterDocuments(chapterId, false);
      const usable = allDocs.filter(d => d.status === 'ACTIVE' && d.extractionStatus === 'EXTRACTED');
      setDocuments(usable);
      if (usable.length > 0) {
        setSelectedDocId(usable[0].id);
      } else {
        setSelectedDocId('');
      }
    } catch {
      setDocuments([]);
    } finally {
      setLoadingDocs(false);
    }

    // Load recent jobs
    setLoadingJobs(true);
    try {
      const jobPage = await listQuestionGenerationJobs(chapterId, undefined, 0, 10);
      setJobs(jobPage.content);

      // Check if there is an active running/pending job
      const active = jobPage.content.find(j => j.status === 'PENDING' || j.status === 'RUNNING');
      if (active) {
        startPolling(active.jobId);
      }
    } catch {
      setJobs([]);
    } finally {
      setLoadingJobs(false);
    }
  }, [startPolling]);

  // 2. Load chapter documents and jobs when chapter changes
  useEffect(() => {
    // Stop polling previous job
    if (pollTimerRef.current) {
      clearInterval(pollTimerRef.current);
      pollTimerRef.current = null;
    }
    setActiveJob(null);
    setStartError(null);

    if (!selectedChapterId) {
      setDocuments([]);
      setJobs([]);
      setSelectedDocId('');
      return;
    }

    loadChapterData(selectedChapterId);

    return () => {
      if (pollTimerRef.current) {
        clearInterval(pollTimerRef.current);
        pollTimerRef.current = null;
      }
    };
  }, [selectedChapterId, loadChapterData]);

  function handleSelectionChange(chapterId: number | null, subjectId: number | null) {
    setSelectedChapterId(chapterId);
    setSelectedSubjectId(subjectId);
  }

  function handleFileSelected(file: File | null) {
    setStartError(null);
    if (!file) {
      setUploadFile(null);
      return;
    }
    if (file.size > MAX_FILE_SIZE_BYTES) {
      setStartError(`File "${file.name}" exceeds the maximum allowed size of 20 MB.`);
      setUploadFile(null);
      if (fileInputRef.current) fileInputRef.current.value = '';
      return;
    }
    const lower = file.name.toLowerCase();
    if (!lower.endsWith('.pdf') && !lower.endsWith('.docx') && !lower.endsWith('.pptx')) {
      setStartError('Only PDF, DOCX, and PPTX documents are accepted.');
      setUploadFile(null);
      if (fileInputRef.current) fileInputRef.current.value = '';
      return;
    }
    setUploadFile(file);
    if (!uploadDisplayName.trim()) {
      setUploadDisplayName(file.name.replace(/\.[^/.]+$/, ''));
    }
  }

  async function handleStartJobSubmit(e: FormEvent) {
    e.preventDefault();
    if (!selectedChapterId) {
      setStartError('Please select a curriculum chapter first.');
      return;
    }

    if (hasActiveJob) {
      setStartError('A question generation job is already active for this chapter.');
      return;
    }

    setStarting(true);
    setStartError(null);

    try {
      let started: QuestionGenerationJobResponse;

      if (sourceType === 'existing') {
        if (!selectedDocId) {
          setStartError('Please select an existing source document.');
          setStarting(false);
          return;
        }
        started = await startQuestionGenerationJob(selectedChapterId, {
          documentId: Number(selectedDocId),
          questionCount,
          language,
        });
      } else {
        if (!uploadFile) {
          setStartError('Please select a PDF, DOCX, or PPTX file to upload.');
          setStarting(false);
          return;
        }
        started = await startQuestionGenerationJobWithFile(
          selectedChapterId,
          uploadFile,
          uploadDisplayName.trim() || undefined,
          isChatbotSource,
          questionCount,
          language
        );
        // Clear upload form
        setUploadFile(null);
        setUploadDisplayName('');
        setIsChatbotSource(false);
        if (fileInputRef.current) fileInputRef.current.value = '';
      }

      setActiveJob(started);
      setJobs(prev => [started, ...prev.filter(j => j.jobId !== started.jobId)]);
      startPolling(started.jobId);

      // Refresh documents list in case a new one was uploaded
      if (sourceType === 'upload') {
        const freshDocs = await listChapterDocuments(selectedChapterId, false);
        setDocuments(freshDocs.filter(d => d.status === 'ACTIVE' && d.extractionStatus === 'EXTRACTED'));
      }
    } catch (err) {
      const apiErr = err as BackendApiError;
      if (apiErr?.code === 'AI_DISABLED' || apiErr?.error === 'AI_DISABLED') {
        setAiStatus(prev => (prev ? { ...prev, available: false } : { available: false, provider: 'mock' }));
      }
      setStartError(getErrorMessage(err));
    } finally {
      setStarting(false);
    }
  }

  const hasActiveJob = jobs.some(j => j.status === 'PENDING' || j.status === 'RUNNING');

  function renderStatusBadge(status: JobStatus) {
    switch (status) {
      case 'PENDING':
        return (
          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-amber-500/10 text-amber-600 dark:text-amber-400">
            <Clock size={12} />
            Queued
          </span>
        );
      case 'RUNNING':
        return (
          <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-primary/10 text-primary">
            <RefreshCw size={12} className="animate-spin" />
            Generating...
          </span>
        );
      case 'DONE':
        return (
          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-emerald-500/10 text-emerald-600 dark:text-emerald-400">
            <CheckCircle2 size={12} />
            Completed
          </span>
        );
      case 'FAILED':
        return (
          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-destructive/10 text-destructive">
            <XCircle size={12} />
            Failed
          </span>
        );
    }
  }

  return (
    <div className="space-y-6">
      {/* Header */}
      <PageHeader
        title="AI Question Generation"
        description="Transform curriculum documents into comprehensive practice questions. All generated questions are saved as PENDING and must be reviewed and approved by an administrator before appearing in quizzes."
      />

      {/* Globally Disabled Banner */}
      {aiStatus && !aiStatus.available && (
        <div className="p-4 rounded-2xl border border-rose-500/30 bg-rose-500/10 text-rose-700 dark:text-rose-300 flex items-center gap-3 text-xs font-semibold shadow-xs">
          <AlertTriangle size={18} className="shrink-0 text-rose-600 dark:text-rose-400" />
          <span>AI is disabled — AI features are globally disabled (AI_ENABLED=false). No AI calls will be made.</span>
        </div>
      )}

      {/* Provider Status Banner */}
      {aiStatus && (
        <div className="p-3.5 rounded-2xl border border-border bg-card shadow-xs flex items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="w-8 h-8 rounded-full bg-primary/10 text-primary flex items-center justify-center shrink-0">
              <Sparkles size={16} />
            </div>
            <div className="text-xs">
              <span className="font-semibold text-foreground">
                AI Service Status: {aiStatus.provider === 'live' ? 'Live Provider Connected' : 'Mock Provider (Development / Offline)'}
              </span>
              <p className="text-muted-foreground mt-0.5">
                {aiStatus.provider === 'live'
                  ? 'Real-time OpenAI-compatible LLM reasoning active.'
                  : 'Deterministic simulated generator running offline. Zero API costs.'}
              </p>
            </div>
          </div>
          <span className={`px-2.5 py-0.5 rounded-full text-[11px] font-bold uppercase tracking-wider ${
            aiStatus.provider === 'live' ? 'bg-emerald-500/10 text-emerald-600' : 'bg-muted text-muted-foreground'
          }`}>
            {aiStatus.provider}
          </span>
        </div>
      )}

      {/* Chapter Picker Card */}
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
          {/* Active Job Progress Panel */}
          {activeJob && (
            <div className="p-6 rounded-2xl border border-border bg-card shadow-xs space-y-4">
              <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 border-b border-border pb-3">
                <div className="flex items-center gap-3">
                  <div className="w-10 h-10 rounded-full bg-primary/10 text-primary flex items-center justify-center shrink-0">
                    <Sparkles size={20} />
                  </div>
                  <div>
                    <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
                      <span>Job #{activeJob.jobId}: {activeJob.documentDisplayName}</span>
                      {renderStatusBadge(activeJob.status)}
                    </h3>
                    <p className="text-xs text-muted-foreground mt-0.5">
                      Target: {activeJob.requestedCount} questions ({activeJob.language}) • Started: {activeJob.startedAt ? new Date(activeJob.startedAt).toLocaleTimeString() : 'Queued'}
                    </p>
                  </div>
                </div>

                {activeJob.status === 'DONE' && (
                  <Link
                    to={`/admin/question-review?jobId=${activeJob.jobId}`}
                    className="inline-flex items-center justify-center gap-2 px-4 py-2 text-xs font-semibold rounded-xl bg-primary text-primary-foreground hover:bg-primary/90 transition shadow-xs"
                  >
                    <span>Review Questions ({activeJob.generatedCount})</span>
                    <ArrowRight size={14} />
                  </Link>
                )}
              </div>

              {/* Progress Counters & Bar */}
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs font-semibold text-foreground">
                  <span>Generation Progress</span>
                  <span>
                    {activeJob.generatedCount} / {activeJob.requestedCount} generated
                    {activeJob.rejectedCount > 0 && (
                      <span className="text-muted-foreground font-normal ml-2">
                        ({activeJob.rejectedCount} rejected)
                      </span>
                    )}
                  </span>
                </div>

                <div className="w-full bg-muted rounded-full h-2.5 overflow-hidden">
                  <div
                    className={`h-2.5 transition-all duration-500 rounded-full ${
                      activeJob.status === 'FAILED'
                        ? 'bg-destructive'
                        : activeJob.status === 'DONE'
                        ? 'bg-emerald-500'
                        : 'bg-primary'
                    }`}
                    style={{
                      width: `${Math.min(100, Math.round((activeJob.generatedCount / activeJob.requestedCount) * 100))}%`,
                    }}
                  />
                </div>
              </div>

              {/* Status or Error Message */}
              {activeJob.errorMessage && (
                <div className={`p-3.5 rounded-xl text-xs flex items-start gap-2.5 ${
                  activeJob.status === 'FAILED'
                    ? 'border border-destructive/30 bg-destructive/10 text-destructive'
                    : 'border border-amber-500/30 bg-amber-500/10 text-amber-800 dark:text-amber-300'
                }`}>
                  {activeJob.status === 'FAILED' ? (
                    <AlertTriangle size={15} className="shrink-0 mt-0.5" />
                  ) : (
                    <Info size={15} className="shrink-0 mt-0.5" />
                  )}
                  <span>{activeJob.errorMessage}</span>
                </div>
              )}

              {activeJob.status === 'DONE' && (
                <p className="text-xs text-muted-foreground flex items-center gap-1.5 pt-1">
                  <CheckCircle2 size={14} className="text-emerald-500" />
                  <span>
                    All {activeJob.generatedCount} questions have been committed to the question bank in <strong>PENDING</strong> status.
                  </span>
                </p>
              )}
            </div>
          )}

          {/* Start Job Form Card */}
          <div className="p-6 rounded-2xl border border-border bg-card shadow-xs space-y-5">
            <div className="border-b border-border pb-3">
              <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
                <Sparkles size={18} className="text-primary" />
                <span>Start Question Generation</span>
              </h3>
              <p className="text-xs text-muted-foreground mt-0.5">
                Generate grounded multiple-choice questions from curriculum documents.
              </p>
            </div>

            {hasActiveJob && (
              <div className="p-3.5 rounded-xl border border-amber-500/30 bg-amber-500/10 text-amber-800 dark:text-amber-200 text-xs flex items-center gap-2">
                <AlertTriangle size={15} className="shrink-0" />
                <span>
                  A generation job is currently in progress for this chapter. Only one active job is allowed per chapter at a time.
                </span>
              </div>
            )}

            {startError && (
              <div className="p-3.5 rounded-xl border border-destructive/30 bg-destructive/10 text-destructive text-xs flex items-center gap-2">
                <XCircle size={15} className="shrink-0" />
                <span>{startError}</span>
              </div>
            )}

            <form onSubmit={handleStartJobSubmit} className="space-y-5">
              {/* Source Selection Tabs */}
              <div className="space-y-3">
                <label className="block text-xs font-semibold text-foreground">
                  Source Material
                </label>
                <div className="flex items-center gap-3 text-xs">
                  <button
                    type="button"
                    onClick={() => setSourceType('existing')}
                    className={`px-4 py-2 rounded-xl font-semibold transition flex items-center gap-1.5 ${
                      sourceType === 'existing'
                        ? 'bg-primary text-primary-foreground shadow-xs'
                        : 'border border-border text-muted-foreground hover:text-foreground hover:bg-muted/50'
                    }`}
                  >
                    <FileText size={14} />
                    <span>Existing Document ({documents.length})</span>
                  </button>

                  <button
                    type="button"
                    onClick={() => setSourceType('upload')}
                    className={`px-4 py-2 rounded-xl font-semibold transition flex items-center gap-1.5 ${
                      sourceType === 'upload'
                        ? 'bg-primary text-primary-foreground shadow-xs'
                        : 'border border-border text-muted-foreground hover:text-foreground hover:bg-muted/50'
                    }`}
                  >
                    <UploadCloud size={14} />
                    <span>Upload New File</span>
                  </button>
                </div>
              </div>

              {/* Option A: Pick Existing Document */}
              {sourceType === 'existing' && (
                <div className="space-y-2">
                  {loadingDocs ? (
                    <div className="p-4 text-xs text-muted-foreground flex items-center gap-2">
                      <RefreshCw size={14} className="animate-spin text-primary" />
                      <span>Loading chapter documents...</span>
                    </div>
                  ) : documents.length === 0 ? (
                    <div className="p-4 rounded-xl border border-dashed border-border bg-muted/20 text-xs text-muted-foreground">
                      No usable documents with extracted text found for this chapter.{' '}
                      <button
                        type="button"
                        onClick={() => setSourceType('upload')}
                        className="text-primary font-semibold underline hover:no-underline ml-1"
                      >
                        Upload a new document
                      </button>
                    </div>
                  ) : (
                    <div>
                      <select
                        value={selectedDocId}
                        onChange={e => setSelectedDocId(Number(e.target.value))}
                        className="w-full px-3 py-2 text-xs rounded-xl border border-border bg-background focus:outline-hidden focus:ring-2 focus:ring-primary/20 focus:border-primary"
                        required
                      >
                        {documents.map(doc => (
                          <option key={doc.id} value={doc.id}>
                            {doc.displayName} ({doc.contentType.includes('pdf') ? 'PDF' : doc.contentType.includes('word') ? 'DOCX' : 'PPTX'} • {(doc.sizeBytes / 1024).toFixed(0)} KB)
                          </option>
                        ))}
                      </select>
                    </div>
                  )}
                </div>
              )}

              {/* Option B: Upload New File */}
              {sourceType === 'upload' && (
                <div className="space-y-4">
                  {/* FR-DOC-06 Notice */}
                  <div className="p-3.5 rounded-xl border border-amber-500/30 bg-amber-500/10 text-amber-900 dark:text-amber-200 flex items-start gap-3">
                    <ShieldAlert size={18} className="text-amber-600 dark:text-amber-400 shrink-0 mt-0.5" />
                    <p className="text-xs">
                      <strong>You are responsible for having the right to process this material with a third-party AI service.</strong> Ensure no copyright violations or sensitive personal secrets are uploaded.
                    </p>
                  </div>

                  {/* Dropzone */}
                  <div
                    onClick={() => fileInputRef.current?.click()}
                    className={`border-2 border-dashed rounded-xl p-6 text-center cursor-pointer transition ${
                      uploadFile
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

                    <div className="flex flex-col items-center gap-1.5">
                      <UploadCloud size={24} className={uploadFile ? 'text-emerald-500' : 'text-primary'} />
                      <p className="text-xs font-semibold text-foreground">
                        {uploadFile ? uploadFile.name : 'Click to select PDF, DOCX, or PPTX (Max 20 MB)'}
                      </p>
                    </div>
                  </div>

                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    <div>
                      <label className="block text-xs font-semibold text-foreground mb-1">
                        Display Name (Optional)
                      </label>
                      <input
                        type="text"
                        value={uploadDisplayName}
                        onChange={e => setUploadDisplayName(e.target.value)}
                        placeholder="e.g. Unit 4 Mechanics Notes"
                        className="w-full px-3 py-2 text-xs rounded-xl border border-border bg-background focus:outline-hidden focus:ring-2 focus:ring-primary/20 focus:border-primary"
                      />
                    </div>

                    <div className="flex items-center pt-4">
                      <label className="flex items-center gap-2 text-xs text-foreground cursor-pointer select-none">
                        <input
                          type="checkbox"
                          checked={isChatbotSource}
                          onChange={e => setIsChatbotSource(e.target.checked)}
                          className="rounded border-border text-primary focus:ring-primary h-4 w-4"
                        />
                        <span className="flex items-center gap-1">
                          <Bot size={13} className="text-primary" />
                          Also use as Chatbot knowledge source
                        </span>
                      </label>
                    </div>
                  </div>
                </div>
              )}

              {/* Count and Language Parameters */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-2 border-t border-border">
                <div>
                  <label className="block text-xs font-semibold text-foreground mb-1">
                    Number of Questions (Max 50)
                  </label>
                  <input
                    type="number"
                    min={1}
                    max={50}
                    value={questionCount}
                    onChange={e => setQuestionCount(Number(e.target.value))}
                    className="w-full px-3 py-2 text-xs rounded-xl border border-border bg-background focus:outline-hidden focus:ring-2 focus:ring-primary/20 focus:border-primary"
                    required
                  />
                  <p className="text-[11px] text-muted-foreground mt-1">
                    Default is 20. Questions will be evenly distributed across document sections.
                  </p>
                </div>

                <div>
                  <label className="block text-xs font-semibold text-foreground mb-1">
                    Language
                  </label>
                  <select
                    value={language}
                    onChange={e => setLanguage(e.target.value as 'EN' | 'SI' | 'TA')}
                    className="w-full px-3 py-2 text-xs rounded-xl border border-border bg-background focus:outline-hidden focus:ring-2 focus:ring-primary/20 focus:border-primary"
                  >
                    <option value="EN">English (EN)</option>
                    <option value="SI">Sinhala (SI)</option>
                    <option value="TA">Tamil (TA)</option>
                  </select>
                  <p className="text-[11px] text-muted-foreground mt-1">
                    Questions, options, and explanations will be generated in this language.
                  </p>
                </div>
              </div>

              {/* Submit Button */}
              <div className="pt-2 flex justify-end">
                <button
                  type="submit"
                  disabled={starting || hasActiveJob || (sourceType === 'existing' && !selectedDocId) || (sourceType === 'upload' && !uploadFile)}
                  className="inline-flex items-center justify-center gap-2 px-5 py-2.5 text-xs font-semibold rounded-xl bg-primary text-primary-foreground hover:bg-primary/90 transition shadow-xs disabled:opacity-50 disabled:cursor-not-allowed"
                >
                  {starting ? (
                    <>
                      <RefreshCw size={14} className="animate-spin" />
                      <span>Starting Generation Job...</span>
                    </>
                  ) : (
                    <>
                      <Sparkles size={14} />
                      <span>Start Generation Job</span>
                    </>
                  )}
                </button>
              </div>
            </form>
          </div>

          {/* Chapter Job History Card */}
          <div className="p-6 rounded-2xl border border-border bg-card shadow-xs space-y-4">
            <div className="flex items-center justify-between border-b border-border pb-3">
              <div>
                <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
                  <Layers size={18} className="text-primary" />
                  <span>Job History</span>
                  <span className="text-xs px-2 py-0.5 rounded-full bg-muted text-muted-foreground font-normal">
                    {jobs.length}
                  </span>
                </h3>
                <p className="text-xs text-muted-foreground mt-0.5">
                  Recent question generation runs for this chapter.
                </p>
              </div>

              <button
                type="button"
                onClick={() => loadChapterData(selectedChapterId)}
                disabled={loadingJobs}
                className="p-2 text-muted-foreground hover:text-foreground rounded-lg border border-border hover:bg-muted/50 transition"
                title="Refresh jobs"
              >
                <RefreshCw size={14} className={loadingJobs ? 'animate-spin' : ''} />
              </button>
            </div>

            {loadingJobs && jobs.length === 0 ? (
              <div className="py-12 text-center text-muted-foreground text-xs flex flex-col items-center gap-2">
                <RefreshCw size={20} className="animate-spin text-primary" />
                <span>Loading generation jobs...</span>
              </div>
            ) : jobs.length === 0 ? (
              <div className="py-12 text-center text-muted-foreground text-xs border border-dashed border-border rounded-xl bg-muted/10 space-y-1">
                <Sparkles size={28} className="mx-auto text-muted-foreground/30 mb-2" />
                <p className="font-semibold text-foreground">No generation jobs yet</p>
                <p>Start a job above to automatically extract and generate quiz questions.</p>
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead>
                    <tr className="border-b border-border text-muted-foreground font-semibold">
                      <th className="py-3 px-4">Job ID</th>
                      <th className="py-3 px-3">Status</th>
                      <th className="py-3 px-3">Document</th>
                      <th className="py-3 px-3">Counts</th>
                      <th className="py-3 px-3">Language</th>
                      <th className="py-3 px-3">Started</th>
                      <th className="py-3 px-4 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border">
                    {jobs.map(job => (
                      <tr key={job.jobId} className="hover:bg-muted/30 transition">
                        <td className="py-3.5 px-4 font-mono font-semibold text-foreground">
                          #{job.jobId}
                        </td>
                        <td className="py-3.5 px-3">
                          {renderStatusBadge(job.status)}
                        </td>
                        <td className="py-3.5 px-3 text-foreground font-medium truncate max-w-[200px]" title={job.documentDisplayName}>
                          {job.documentDisplayName}
                        </td>
                        <td className="py-3.5 px-3 whitespace-nowrap">
                          <span className="font-semibold text-foreground">{job.generatedCount}</span>
                          <span className="text-muted-foreground"> / {job.requestedCount}</span>
                          {job.rejectedCount > 0 && (
                            <span className="text-amber-600 dark:text-amber-400 text-[11px] ml-1.5">
                              ({job.rejectedCount} rej)
                            </span>
                          )}
                        </td>
                        <td className="py-3.5 px-3">
                          <span className="px-2 py-0.5 rounded text-[11px] font-bold bg-muted text-muted-foreground">
                            {job.language}
                          </span>
                        </td>
                        <td className="py-3.5 px-3 text-muted-foreground whitespace-nowrap">
                          {new Date(job.createdAt).toLocaleDateString(undefined, {
                            month: 'short',
                            day: 'numeric',
                            hour: '2-digit',
                            minute: '2-digit',
                          })}
                        </td>
                        <td className="py-3.5 px-4 text-right whitespace-nowrap">
                          <Link
                            to={`/admin/question-review?jobId=${job.jobId}`}
                            className="inline-flex items-center gap-1 px-3 py-1.5 text-[11px] font-semibold rounded-lg border border-border hover:bg-muted transition text-foreground"
                          >
                            <span>Review</span>
                            <ExternalLink size={12} />
                          </Link>
                        </td>
                      </tr>
                    ))}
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
            Choose a subject and chapter above to launch AI question generation and review existing generation jobs.
          </p>
        </div>
      )}
    </div>
  );
}
