import { useState, useEffect, useCallback, useMemo } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { PageHeader } from '../../../components/layout/PageHeader';
import { ChapterPicker } from '../components/ChapterPicker';
import { StatusBadge } from '../components/StatusBadge';
import { DifficultyBadge } from '../components/DifficultyBadge';
import { SourceBadge } from '../components/SourceBadge';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { FeedbackAlert } from '../components/FeedbackAlert';
import {
  getChapterAdminQuestions,
  getAdminTopics,
  getAdminQuizzes,
  approveAdminQuestion,
  archiveAdminQuestion,
  restoreAdminQuestion,
  patchAdminQuestion,
  bulkApproveQuestions,
  bulkArchiveQuestions,
  bulkGenerateExplanations,
  generateQuestionExplanation,
} from '../api';
import { getQuestionGenerationJob } from '../../../api/adminAiGenerationApi';
import type {
  QuestionSummaryResponse,
  QuestionStatus,
  QuestionDifficulty,
  QuestionSource,
  TopicResponse,
  QuizSummaryResponse,
} from '../types';
import { getErrorMessage } from '../errorHelper';
import {
  CheckSquare,
  AlertTriangle,
  RotateCcw,
  CheckCircle2,
  Archive,
  Edit2,
  ChevronDown,
  ChevronUp,
  Search,
  X,
  FileText,
  Lock,
  Flag,
  Sparkles,
  ExternalLink,
  ChevronLeft,
  ChevronRight,
  Filter,
  Check,
  Quote,
} from 'lucide-react';

export default function AdminQuestionReviewPage() {
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();

  // URL Query Params
  const chapterIdParam = searchParams.get('chapterId') ? Number(searchParams.get('chapterId')) : null;
  const subjectIdParam = searchParams.get('subjectId') ? Number(searchParams.get('subjectId')) : null;
  const jobIdParam = searchParams.get('jobId') ? Number(searchParams.get('jobId')) : null;
  const statusParam = (searchParams.get('status') as QuestionStatus) || 'PENDING';
  const topicIdParam = searchParams.get('topicId') ? Number(searchParams.get('topicId')) : null;
  const difficultyParam = (searchParams.get('difficulty') as QuestionDifficulty) || '';
  const languageParam = searchParams.get('language') || '';
  const sourceParam = (searchParams.get('source') as QuestionSource) || '';
  const searchParam = searchParams.get('search') || '';
  const reportedParam = searchParams.get('reported') === 'true';
  const lowRateParam = searchParams.get('lowCorrectRate') === 'true';
  const docRemovedParam = searchParams.get('sourceDocumentRemoved') === 'true';
  const sourceDocIdParam = searchParams.get('sourceDocumentId') ? Number(searchParams.get('sourceDocumentId')) : null;
  const missingExplanationParam = searchParams.get('missingExplanation') === 'true';

  // Selected Chapter / Subject State
  const [selectedChapterId, setSelectedChapterId] = useState<number | null>(chapterIdParam);
  const [selectedSubjectId, setSelectedSubjectId] = useState<number | null>(subjectIdParam);

  // Data State
  const [questions, setQuestions] = useState<QuestionSummaryResponse[]>([]);
  const [topics, setTopics] = useState<TopicResponse[]>([]);
  const [quiz, setQuiz] = useState<QuizSummaryResponse | null>(null);
  const [approvedCount, setApprovedCount] = useState<number>(0);
  const [loading, setLoading] = useState<boolean>(false);
  const [resolvingJob, setResolvingJob] = useState<boolean>(false);

  // Pagination
  const [page, setPage] = useState<number>(0);
  const [totalPages, setTotalPages] = useState<number>(0);
  const [totalElements, setTotalElements] = useState<number>(0);

  // Selection & Expansion
  const [selectedIds, setSelectedIds] = useState<number[]>([]);
  const [expandedRowId, setExpandedRowId] = useState<number | null>(null);

  // Inline Editing
  const [editingQuestionId, setEditingQuestionId] = useState<number | null>(null);
  const [editTopicId, setEditTopicId] = useState<number | ''>('');
  const [editDifficulty, setEditDifficulty] = useState<QuestionDifficulty>('MEDIUM');
  const [savingInline, setSavingInline] = useState<boolean>(false);

  // Search Input Buffer
  const [searchInput, setSearchInput] = useState<string>(searchParam);

  // Alerts & Confirmations
  const [feedback, setFeedback] = useState<{ type: 'success' | 'error'; message: string } | null>(null);
  const [confirmDialog, setConfirmDialog] = useState<{
    isOpen: boolean;
    title: string;
    description: string;
    action: () => Promise<void>;
    confirmVariant?: 'primary' | 'destructive' | 'amber' | 'emerald';
  } | null>(null);

  // Bulk Result Dialog
  const [bulkResult, setBulkResult] = useState<{
    action: 'approve' | 'archive' | 'generate';
    successCount: number;
    skipped: { id: number; reason: string }[];
  } | null>(null);

  const [generatingExplanationId, setGeneratingExplanationId] = useState<number | null>(null);
  const [explanationSuggestions, setExplanationSuggestions] = useState<Record<number, string>>({});

  // 1. Resolve jobId -> chapterId if only jobId is present
  useEffect(() => {
    async function resolveJob() {
      if (jobIdParam && !selectedChapterId) {
        setResolvingJob(true);
        try {
          const job = await getQuestionGenerationJob(jobIdParam);
          if (job && job.chapterId) {
            setSelectedChapterId(job.chapterId);
            setSearchParams((prev) => {
              const updated = new URLSearchParams(prev);
              updated.set('chapterId', String(job.chapterId));
              return updated;
            });
          }
        } catch {
          setFeedback({ type: 'error', message: `Could not load job #${jobIdParam}` });
        } finally {
          setResolvingJob(false);
        }
      }
    }
    resolveJob();
  }, [jobIdParam, selectedChapterId, setSearchParams]);

  // 2. Load Topics & Quiz Info when chapter changes
  useEffect(() => {
    if (!selectedChapterId) {
      setTopics([]);
      setQuiz(null);
      setApprovedCount(0);
      return;
    }

    let active = true;

    async function loadMeta() {
      try {
        const [topRes, quizRes, approvedQRes] = await Promise.all([
          getAdminTopics(selectedChapterId!),
          getAdminQuizzes({ chapterId: selectedChapterId! }).catch(() => null),
          getChapterAdminQuestions(selectedChapterId!, { status: 'APPROVED', size: 1 }).catch(() => null),
        ]);
        if (active) {
          setTopics(topRes);
          const firstQuiz = quizRes?.content?.[0] || null;
          setQuiz(firstQuiz);
          setApprovedCount(approvedQRes?.totalElements ?? 0);
        }
      } catch {
        // Ignore metadata fetch errors
      }
    }

    loadMeta();
    return () => {
      active = false;
    };
  }, [selectedChapterId]);

  // 3. Load Questions when filters or chapter change
  const loadQuestions = useCallback(async () => {
    if (!selectedChapterId) {
      setQuestions([]);
      setTotalPages(0);
      setTotalElements(0);
      return;
    }

    setLoading(true);
    try {
      const res = await getChapterAdminQuestions(selectedChapterId, {
        status: statusParam || undefined,
        source: sourceParam || undefined,
        topicId: topicIdParam || undefined,
        difficulty: difficultyParam || undefined,
        language: languageParam || undefined,
        sourceDocumentId: sourceDocIdParam || undefined,
        generationJobId: jobIdParam || undefined,
        reported: reportedParam ? true : undefined,
        lowCorrectRate: lowRateParam ? true : undefined,
        sourceDocumentRemoved: docRemovedParam ? true : undefined,
        missingExplanation: missingExplanationParam ? true : undefined,
        search: searchParam || undefined,
        page,
        size: 20,
      });

      setQuestions(res.content);
      setTotalPages(res.totalPages);
      setTotalElements(res.totalElements);
    } catch (err) {
      setFeedback({ type: 'error', message: getErrorMessage(err) });
      setQuestions([]);
    } finally {
      setLoading(false);
    }
  }, [
    selectedChapterId,
    statusParam,
    sourceParam,
    topicIdParam,
    difficultyParam,
    languageParam,
    sourceDocIdParam,
    jobIdParam,
    reportedParam,
    lowRateParam,
    docRemovedParam,
    missingExplanationParam,
    searchParam,
    page,
  ]);

  useEffect(() => {
    loadQuestions();
  }, [loadQuestions]);

  // Handle URL Param Updates
  const updateQuery = (key: string, value: string | null) => {
    setSearchParams((prev) => {
      const next = new URLSearchParams(prev);
      if (value === null || value === '') {
        next.delete(key);
      } else {
        next.set(key, value);
      }
      return next;
    });
    setPage(0);
  };

  const handleChapterSelect = (chapterId: number | null, subjectId: number | null) => {
    setSelectedChapterId(chapterId);
    setSelectedSubjectId(subjectId);
    setSelectedIds([]);
    setExpandedRowId(null);
    setSearchParams((prev) => {
      const next = new URLSearchParams(prev);
      if (chapterId) next.set('chapterId', String(chapterId));
      else next.delete('chapterId');
      if (subjectId) next.set('subjectId', String(subjectId));
      else next.delete('subjectId');
      return next;
    });
    setPage(0);
  };

  const clearAllFilters = () => {
    setSearchParams((prev) => {
      const next = new URLSearchParams();
      if (prev.get('chapterId')) next.set('chapterId', prev.get('chapterId')!);
      if (prev.get('subjectId')) next.set('subjectId', prev.get('subjectId')!);
      next.set('status', 'PENDING');
      return next;
    });
    setSearchInput('');
    setPage(0);
  };

  // Row selection helpers
  const allCurrentPageSelected = useMemo(() => {
    if (questions.length === 0) return false;
    return questions.every((q) => selectedIds.includes(q.questionId));
  }, [questions, selectedIds]);

  const toggleSelectAll = () => {
    if (allCurrentPageSelected) {
      const pageIds = new Set(questions.map((q) => q.questionId));
      setSelectedIds((prev) => prev.filter((id) => !pageIds.has(id)));
    } else {
      const pageIds = questions.map((q) => q.questionId);
      setSelectedIds((prev) => Array.from(new Set([...prev, ...pageIds])));
    }
  };

  const toggleSelectOne = (id: number) => {
    setSelectedIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    );
  };

  // Single Action Handlers
  const handleApprove = async (id: number) => {
    try {
      await approveAdminQuestion(id);
      setFeedback({ type: 'success', message: 'Question approved successfully' });
      loadQuestions();
      // Update approved count
      setApprovedCount((prev) => prev + 1);
    } catch (err) {
      setFeedback({ type: 'error', message: getErrorMessage(err) });
    }
  };

  const handleArchive = async (id: number) => {
    try {
      await archiveAdminQuestion(id);
      setFeedback({ type: 'success', message: 'Question archived' });
      loadQuestions();
    } catch (err) {
      setFeedback({ type: 'error', message: getErrorMessage(err) });
    }
  };

  const handleRestore = async (id: number) => {
    try {
      await restoreAdminQuestion(id);
      setFeedback({ type: 'success', message: 'Question restored to PENDING' });
      loadQuestions();
    } catch (err) {
      setFeedback({ type: 'error', message: getErrorMessage(err) });
    }
  };

  // Inline Edit Save
  const handleSaveInline = async (questionId: number) => {
    setSavingInline(true);
    try {
      await patchAdminQuestion(questionId, {
        topicId: editTopicId ? Number(editTopicId) : null,
        difficulty: editDifficulty,
      });
      setFeedback({ type: 'success', message: 'Question updated' });
      setEditingQuestionId(null);
      loadQuestions();
    } catch (err) {
      setFeedback({ type: 'error', message: getErrorMessage(err) });
    } finally {
      setSavingInline(false);
    }
  };

  // Bulk Actions
  const handleBulkApprove = () => {
    if (selectedIds.length === 0) return;
    setConfirmDialog({
      isOpen: true,
      title: `Approve ${selectedIds.length} Question${selectedIds.length > 1 ? 's' : ''}?`,
      description: 'Each question will be validated according to approval rules. Questions with invalid topics, missing correct options, or archived state will be skipped.',
      confirmVariant: 'primary',
      action: async () => {
        try {
          const res = await bulkApproveQuestions(selectedIds);
          // Retain skipped question IDs in selection
          const skippedIds = res.skipped.map((s) => s.id);
          setSelectedIds(skippedIds);
          setBulkResult({
            action: 'approve',
            successCount: res.approved.length,
            skipped: res.skipped,
          });
          loadQuestions();
          if (res.approved.length > 0) {
            setApprovedCount((prev) => prev + res.approved.length);
          }
        } catch (err) {
          setFeedback({ type: 'error', message: getErrorMessage(err) });
        }
      },
    });
  };

  const handleBulkArchive = () => {
    if (selectedIds.length === 0) return;
    setConfirmDialog({
      isOpen: true,
      title: `Archive ${selectedIds.length} Question${selectedIds.length > 1 ? 's' : ''}?`,
      description: 'Archived questions will be removed from active quizzes. Existing student answer records and mistakes will remain intact.',
      confirmVariant: 'destructive',
      action: async () => {
        try {
          const res = await bulkArchiveQuestions(selectedIds);
          const skippedIds = res.skipped.map((s) => s.id);
          setSelectedIds(skippedIds);
          setBulkResult({
            action: 'archive',
            successCount: res.archived.length,
            skipped: res.skipped,
          });
          loadQuestions();
        } catch (err) {
          setFeedback({ type: 'error', message: getErrorMessage(err) });
        }
      },
    });
  };

  const handleGenerateSingleExplanation = async (questionId: number) => {
    setGeneratingExplanationId(questionId);
    try {
      const res = await generateQuestionExplanation(questionId);
      setExplanationSuggestions((prev) => ({
        ...prev,
        [questionId]: res.suggestion,
      }));
      setFeedback({ type: 'success', message: 'Explanation suggestion generated' });
    } catch (err) {
      setFeedback({ type: 'error', message: getErrorMessage(err) });
    } finally {
      setGeneratingExplanationId(null);
    }
  };

  const handleBulkGenerateExplanations = () => {
    if (selectedIds.length === 0) return;
    setConfirmDialog({
      isOpen: true,
      title: `Generate Explanations for ${selectedIds.length} Question${selectedIds.length > 1 ? 's' : ''}?`,
      description: 'AI will generate grounded explanations for selected PENDING questions that do not currently have an explanation. Already explained questions will be skipped.',
      confirmVariant: 'primary',
      action: async () => {
        try {
          const res = await bulkGenerateExplanations(selectedIds);
          const skippedIds = res.skipped.map((s) => s.id);
          setSelectedIds(skippedIds);
          setBulkResult({
            action: 'generate',
            successCount: res.updated.length,
            skipped: res.skipped,
          });
          loadQuestions();
        } catch (err) {
          setFeedback({ type: 'error', message: getErrorMessage(err) });
        }
      },
    });
  };

  // Active filters count
  const activeFiltersCount = useMemo(() => {
    let count = 0;
    if (statusParam && statusParam !== 'PENDING') count++;
    if (sourceParam) count++;
    if (topicIdParam) count++;
    if (difficultyParam) count++;
    if (languageParam) count++;
    if (sourceDocIdParam) count++;
    if (jobIdParam) count++;
    if (reportedParam) count++;
    if (lowRateParam) count++;
    if (docRemovedParam) count++;
    if (missingExplanationParam) count++;
    if (searchParam) count++;
    return count;
  }, [
    statusParam,
    sourceParam,
    topicIdParam,
    difficultyParam,
    languageParam,
    sourceDocIdParam,
    jobIdParam,
    reportedParam,
    lowRateParam,
    docRemovedParam,
    missingExplanationParam,
    searchParam,
  ]);

  return (
    <div className="space-y-6 max-w-7xl mx-auto pb-24">
      {/* Header */}
      <PageHeader
        title="Question Review"
        description="Review, approve, and manage pending AI-generated and manual questions"
      />

      {feedback && (
        <FeedbackAlert
          type={feedback.type}
          message={feedback.message}
          onClose={() => setFeedback(null)}
        />
      )}

      {/* Chapter Selector Card */}
      <div className="rounded-2xl border border-border bg-card p-5 shadow-xs">
        <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4 mb-4">
          <div>
            <h2 className="text-sm font-semibold text-foreground">Curriculum Chapter</h2>
            <p className="text-xs text-muted-foreground mt-0.5">
              Select a chapter to review questions waiting for approval
            </p>
          </div>
          {jobIdParam && (
            <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-purple-500/10 text-purple-600 dark:text-purple-400 text-xs font-medium">
              <Sparkles size={13} />
              <span>Filtering by Generation Job #{jobIdParam}</span>
              <button
                type="button"
                onClick={() => updateQuery('jobId', null)}
                className="ml-1 p-0.5 hover:bg-purple-500/20 rounded-full"
                title="Remove job filter"
              >
                <X size={12} />
              </button>
            </div>
          )}
        </div>

        {resolvingJob ? (
          <div className="py-4 text-xs text-muted-foreground">Resolving chapter from job #{jobIdParam}…</div>
        ) : (
          <ChapterPicker
            selectedSubjectId={selectedSubjectId}
            selectedChapterId={selectedChapterId}
            onSelectionChange={handleChapterSelect}
          />
        )}
      </div>

      {selectedChapterId && (
        <>
          {/* Draft Quiz Warning Banner */}
          {quiz && quiz.status === 'DRAFT' && (
            <div className="flex items-center justify-between gap-4 p-4 rounded-2xl bg-amber-500/10 border border-amber-500/20 text-amber-800 dark:text-amber-300">
              <div className="flex items-center gap-3">
                <AlertTriangle size={20} className="shrink-0 text-amber-600 dark:text-amber-400" />
                <div className="text-xs">
                  <span className="font-semibold">Notice: Chapter quiz is in DRAFT status.</span>{' '}
                  Approved questions ({approvedCount} approved) will not reach students until the chapter quiz is published.
                </div>
              </div>
              <Link
                to={`/admin/quizzes?chapterId=${selectedChapterId}`}
                className="shrink-0 px-3 py-1.5 text-xs font-semibold rounded-lg bg-amber-600 text-white hover:bg-amber-700 transition flex items-center gap-1.5"
              >
                <span>Manage Quiz</span>
                <ExternalLink size={12} />
              </Link>
            </div>
          )}

          {/* Filter Bar */}
          <div className="rounded-2xl border border-border bg-card p-4 shadow-xs space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                <Filter size={16} className="text-muted-foreground" />
                <span className="text-xs font-semibold text-foreground uppercase tracking-wider">Filters</span>
                {activeFiltersCount > 0 && (
                  <span className="px-2 py-0.5 text-[10px] font-bold rounded-full bg-primary/10 text-primary">
                    {activeFiltersCount}
                  </span>
                )}
              </div>

              {activeFiltersCount > 0 && (
                <button
                  type="button"
                  onClick={clearAllFilters}
                  className="text-xs text-muted-foreground hover:text-foreground flex items-center gap-1 transition"
                >
                  <RotateCcw size={12} />
                  <span>Reset to Pending</span>
                </button>
              )}
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-5 gap-3">
              {/* Status */}
              <div>
                <label className="block text-[11px] font-medium text-muted-foreground mb-1">Status</label>
                <select
                  value={statusParam}
                  onChange={(e) => updateQuery('status', e.target.value)}
                  className="w-full text-xs rounded-xl border border-border bg-background px-3 py-2 text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                >
                  <option value="PENDING">PENDING (Review Needed)</option>
                  <option value="APPROVED">APPROVED</option>
                  <option value="ARCHIVED">ARCHIVED</option>
                  <option value="">ALL STATUSES</option>
                </select>
              </div>

              {/* Source */}
              <div>
                <label className="block text-[11px] font-medium text-muted-foreground mb-1">Source</label>
                <select
                  value={sourceParam}
                  onChange={(e) => updateQuery('source', e.target.value)}
                  className="w-full text-xs rounded-xl border border-border bg-background px-3 py-2 text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                >
                  <option value="">All Sources</option>
                  <option value="AI">AI Generated</option>
                  <option value="MANUAL">Manual</option>
                </select>
              </div>

              {/* Topic */}
              <div>
                <label className="block text-[11px] font-medium text-muted-foreground mb-1">Topic</label>
                <select
                  value={topicIdParam || ''}
                  onChange={(e) => updateQuery('topicId', e.target.value)}
                  className="w-full text-xs rounded-xl border border-border bg-background px-3 py-2 text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                >
                  <option value="">All Topics</option>
                  {topics.map((t) => (
                    <option key={t.topicId} value={t.topicId}>
                      {t.name} {t.status === 'INACTIVE' ? '(Inactive)' : ''}
                    </option>
                  ))}
                </select>
              </div>

              {/* Difficulty */}
              <div>
                <label className="block text-[11px] font-medium text-muted-foreground mb-1">Difficulty</label>
                <select
                  value={difficultyParam}
                  onChange={(e) => updateQuery('difficulty', e.target.value)}
                  className="w-full text-xs rounded-xl border border-border bg-background px-3 py-2 text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                >
                  <option value="">All Difficulties</option>
                  <option value="EASY">Easy</option>
                  <option value="MEDIUM">Medium</option>
                  <option value="HARD">Hard</option>
                </select>
              </div>

              {/* Language */}
              <div>
                <label className="block text-[11px] font-medium text-muted-foreground mb-1">Language</label>
                <select
                  value={languageParam}
                  onChange={(e) => updateQuery('language', e.target.value)}
                  className="w-full text-xs rounded-xl border border-border bg-background px-3 py-2 text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                >
                  <option value="">All Languages</option>
                  <option value="EN">English (EN)</option>
                  <option value="SI">Sinhala (SI)</option>
                  <option value="TA">Tamil (TA)</option>
                </select>
              </div>
            </div>

            {/* Quick Filter Badges / Search Row */}
            <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3 pt-2 border-t border-border/60">
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => updateQuery('reported', reportedParam ? null : 'true')}
                  className={`px-3 py-1 rounded-xl text-xs font-medium transition flex items-center gap-1.5 ${
                    reportedParam
                      ? 'bg-rose-500 text-white shadow-xs'
                      : 'border border-border bg-card text-muted-foreground hover:text-foreground hover:bg-muted'
                  }`}
                >
                  <Flag size={13} />
                  <span>Has Open Reports</span>
                </button>

                <button
                  type="button"
                  onClick={() => updateQuery('lowCorrectRate', lowRateParam ? null : 'true')}
                  className={`px-3 py-1 rounded-xl text-xs font-medium transition flex items-center gap-1.5 ${
                    lowRateParam
                      ? 'bg-amber-500 text-white shadow-xs'
                      : 'border border-border bg-card text-muted-foreground hover:text-foreground hover:bg-muted'
                  }`}
                >
                  <AlertTriangle size={13} />
                  <span>Low Correct Rate (&lt;40%)</span>
                </button>

                <button
                  type="button"
                  onClick={() => updateQuery('sourceDocumentRemoved', docRemovedParam ? null : 'true')}
                  className={`px-3 py-1 rounded-xl text-xs font-medium transition flex items-center gap-1.5 ${
                    docRemovedParam
                      ? 'bg-red-500 text-white shadow-xs'
                      : 'border border-border bg-card text-muted-foreground hover:text-foreground hover:bg-muted'
                  }`}
                >
                  <FileText size={13} />
                  <span>Source Document Removed</span>
                </button>

                <button
                  type="button"
                  onClick={() => updateQuery('missingExplanation', missingExplanationParam ? null : 'true')}
                  className={`px-3 py-1 rounded-xl text-xs font-medium transition flex items-center gap-1.5 ${
                    missingExplanationParam
                      ? 'bg-violet-600 text-white shadow-xs'
                      : 'border border-border bg-card text-muted-foreground hover:text-foreground hover:bg-muted'
                  }`}
                >
                  <Sparkles size={13} />
                  <span>Missing Explanation</span>
                </button>
              </div>

              {/* Search text box */}
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  updateQuery('search', searchInput.trim());
                }}
                className="relative min-w-[220px]"
              >
                <Search size={14} className="absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
                <input
                  type="text"
                  placeholder="Search question text…"
                  value={searchInput}
                  onChange={(e) => setSearchInput(e.target.value)}
                  className="w-full text-xs rounded-xl border border-border bg-background pl-9 pr-8 py-2 text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                />
                {searchInput && (
                  <button
                    type="button"
                    onClick={() => {
                      setSearchInput('');
                      updateQuery('search', null);
                    }}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
                  >
                    <X size={13} />
                  </button>
                )}
              </form>
            </div>
          </div>

          {/* Table Card */}
          <div className="rounded-2xl border border-border bg-card shadow-xs overflow-hidden">
            {loading ? (
              <div className="py-20 text-center text-sm text-muted-foreground">
                <div className="inline-block animate-spin mb-2">⟳</div>
                <p>Loading questions…</p>
              </div>
            ) : questions.length === 0 ? (
              <div className="py-20 text-center px-4">
                <CheckSquare size={36} className="mx-auto text-muted-foreground/40 mb-3" />
                <h3 className="text-sm font-semibold text-foreground">No questions match your criteria</h3>
                <p className="text-xs text-muted-foreground mt-1 max-w-sm mx-auto">
                  There are no questions matching the selected status or filters in this chapter.
                </p>
                {activeFiltersCount > 0 && (
                  <button
                    type="button"
                    onClick={clearAllFilters}
                    className="mt-4 px-3 py-1.5 text-xs font-semibold rounded-xl bg-primary text-primary-foreground hover:bg-primary/90 transition"
                  >
                    Clear All Filters
                  </button>
                )}
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs text-muted-foreground">
                  <thead className="bg-muted/40 border-b border-border text-[11px] font-semibold text-foreground">
                    <tr>
                      <th className="py-3 px-4 w-10">
                        <input
                          type="checkbox"
                          checked={allCurrentPageSelected}
                          onChange={toggleSelectAll}
                          aria-label="Select all questions on page"
                          className="rounded border-border text-primary focus:ring-primary/20"
                        />
                      </th>
                      <th className="py-3 px-3 w-8"></th>
                      <th className="py-3 px-4 font-semibold">Question Stem</th>
                      <th className="py-3 px-3">Topic</th>
                      <th className="py-3 px-3">Difficulty</th>
                      <th className="py-3 px-3">Lang</th>
                      <th className="py-3 px-3">Status</th>
                      <th className="py-3 px-3">Source</th>
                      <th className="py-3 px-3 text-center">Correct Rate</th>
                      <th className="py-3 px-3 text-center">Reports</th>
                      <th className="py-3 px-4 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border/60">
                    {questions.map((q) => {
                      const isExpanded = expandedRowId === q.questionId;
                      const isSelected = selectedIds.includes(q.questionId);
                      const isEditing = editingQuestionId === q.questionId;

                      return (
                        <tr
                          key={q.questionId}
                          className={`transition hover:bg-muted/30 ${
                            isSelected ? 'bg-primary/5' : ''
                          }`}
                        >
                          {/* Checkbox */}
                          <td className="py-3 px-4 align-top">
                            <input
                              type="checkbox"
                              checked={isSelected}
                              onChange={() => toggleSelectOne(q.questionId)}
                              aria-label={`Select question ${q.questionId}`}
                              className="rounded border-border text-primary focus:ring-primary/20 mt-1"
                            />
                          </td>

                          {/* Expand Toggle */}
                          <td className="py-3 px-2 align-top">
                            <button
                              type="button"
                              onClick={() => setExpandedRowId(isExpanded ? null : q.questionId)}
                              className="p-1 rounded-lg text-muted-foreground hover:bg-muted hover:text-foreground transition mt-0.5"
                              title={isExpanded ? 'Collapse' : 'Expand full details'}
                            >
                              {isExpanded ? <ChevronUp size={15} /> : <ChevronDown size={15} />}
                            </button>
                          </td>

                          {/* Stem */}
                          <td className="py-3 px-4 text-foreground font-medium align-top max-w-md">
                            <div className="line-clamp-2 leading-relaxed">{q.questionText}</div>
                            {q.source === 'AI' && q.sourceExcerpt && !isExpanded && (
                              <div className="mt-1 text-[11px] text-muted-foreground italic truncate flex items-center gap-1">
                                <Quote size={11} className="shrink-0 text-purple-400" />
                                <span>{q.sourceExcerpt}</span>
                              </div>
                            )}

                            {/* Expanded Details Pane */}
                            {isExpanded && (
                              <div className="mt-3 p-4 rounded-xl border border-border bg-card/60 space-y-4">
                                {/* Options List */}
                                <div>
                                  <div className="text-[11px] font-bold text-muted-foreground uppercase tracking-wider mb-2">
                                    Answer Options ({q.options?.length ?? q.optionsCount})
                                  </div>
                                  <div className="space-y-1.5">
                                    {(q.options || []).map((opt, idx) => (
                                      <div
                                        key={opt.optionId || idx}
                                        className={`flex items-start gap-2.5 p-2 rounded-lg text-xs transition ${
                                          opt.isCorrect
                                            ? 'bg-emerald-500/10 border border-emerald-500/30 text-emerald-800 dark:text-emerald-200 font-semibold'
                                            : 'bg-muted/40 text-foreground'
                                        }`}
                                      >
                                        <span className="shrink-0 px-1.5 py-0.5 rounded text-[10px] font-bold bg-background/80">
                                          {String.fromCharCode(65 + idx)}
                                        </span>
                                        <span className="flex-1">{opt.optionText}</span>
                                        {opt.isCorrect && (
                                          <span className="shrink-0 flex items-center gap-1 text-[10px] font-bold text-emerald-600 dark:text-emerald-400">
                                            <Check size={12} /> Correct
                                          </span>
                                        )}
                                      </div>
                                    ))}
                                  </div>
                                </div>

                                {/* Explanation */}
                                <div>
                                  <div className="flex items-center justify-between mb-1">
                                    <span className="text-[11px] font-bold text-muted-foreground uppercase tracking-wider">
                                      Explanation
                                    </span>
                                    <button
                                      type="button"
                                      disabled={generatingExplanationId === q.questionId}
                                      onClick={() => handleGenerateSingleExplanation(q.questionId)}
                                      className="inline-flex items-center gap-1 text-[11px] font-semibold text-purple-600 hover:text-purple-700 dark:text-purple-400 transition"
                                    >
                                      <Sparkles size={12} />
                                      <span>{generatingExplanationId === q.questionId ? 'Generating…' : 'Generate Suggestion (AI)'}</span>
                                    </button>
                                  </div>
                                  {explanationSuggestions[q.questionId] && (
                                    <div className="mb-2 p-2.5 rounded-lg border border-purple-500/30 bg-purple-500/10 text-xs text-foreground space-y-1">
                                      <div className="font-semibold text-purple-700 dark:text-purple-300 flex items-center gap-1">
                                        <Sparkles size={12} /> AI Suggestion (not saved):
                                      </div>
                                      <p>{explanationSuggestions[q.questionId]}</p>
                                    </div>
                                  )}
                                  {q.explanation ? (
                                    <p className="text-xs text-muted-foreground leading-relaxed bg-muted/30 p-2.5 rounded-lg border border-border/50">
                                      {q.explanation}
                                    </p>
                                  ) : (
                                    <p className="text-xs italic text-muted-foreground/70 bg-muted/10 p-2.5 rounded-lg border border-dashed border-border/60">
                                      No explanation stored for this question.
                                    </p>
                                  )}
                                </div>

                                {/* AI Grounding Box */}
                                {q.source === 'AI' && (
                                  <div className="rounded-xl border border-purple-500/20 bg-purple-500/5 p-3 space-y-2">
                                    <div className="flex items-center justify-between gap-2">
                                      <div className="flex items-center gap-1.5 text-xs font-semibold text-purple-700 dark:text-purple-300">
                                        <Sparkles size={14} />
                                        <span>Grounded Source Excerpt</span>
                                      </div>
                                      <div className="flex items-center gap-2">
                                        {q.generationJobId && (
                                          <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-purple-500/10 text-purple-600 dark:text-purple-400">
                                            Job #{q.generationJobId}
                                          </span>
                                        )}
                                        {q.sourceDocument && (
                                          <span className="flex items-center gap-1 text-[11px] text-muted-foreground">
                                            <FileText size={12} />
                                            <span className="font-medium text-foreground">
                                              {q.sourceDocument.displayName}
                                            </span>
                                          </span>
                                        )}
                                        {q.sourceDocumentRemoved && (
                                          <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-destructive/10 text-destructive">
                                            Document Removed
                                          </span>
                                        )}
                                      </div>
                                    </div>

                                    {q.sourceExcerpt && (
                                      <blockquote className="text-xs text-foreground italic border-l-2 border-purple-500/40 pl-2.5 py-0.5">
                                        "{q.sourceExcerpt}"
                                      </blockquote>
                                    )}
                                  </div>
                                )}

                                {/* Lock Note if answers recorded */}
                                {q.hasRecordedAnswers && (
                                  <div className="flex items-center gap-2 p-2.5 rounded-lg bg-amber-500/10 border border-amber-500/20 text-amber-800 dark:text-amber-300 text-xs">
                                    <Lock size={14} className="shrink-0" />
                                    <span>
                                      <strong>BR-38 Immutability:</strong> Options and correct answer are locked because student answers have already been recorded.
                                    </span>
                                  </div>
                                )}

                                {/* Inline Topic & Difficulty Editor */}
                                {isEditing ? (
                                  <div className="pt-3 border-t border-border flex flex-wrap items-center gap-3">
                                    <div>
                                      <label className="block text-[10px] font-medium text-muted-foreground mb-0.5">
                                        Change Topic
                                      </label>
                                      <select
                                        value={editTopicId}
                                        onChange={(e) => setEditTopicId(e.target.value ? Number(e.target.value) : '')}
                                        className="text-xs rounded-lg border border-border bg-background px-2.5 py-1 text-foreground"
                                      >
                                        <option value="">No Topic</option>
                                        {topics.map((t) => (
                                          <option key={t.topicId} value={t.topicId}>
                                            {t.name} {t.status === 'INACTIVE' ? '(Inactive)' : ''}
                                          </option>
                                        ))}
                                      </select>
                                    </div>

                                    <div>
                                      <label className="block text-[10px] font-medium text-muted-foreground mb-0.5">
                                        Change Difficulty
                                      </label>
                                      <select
                                        value={editDifficulty}
                                        onChange={(e) => setEditDifficulty(e.target.value as QuestionDifficulty)}
                                        className="text-xs rounded-lg border border-border bg-background px-2.5 py-1 text-foreground"
                                      >
                                        <option value="EASY">Easy</option>
                                        <option value="MEDIUM">Medium</option>
                                        <option value="HARD">Hard</option>
                                      </select>
                                    </div>

                                    <div className="flex items-center gap-2 self-end">
                                      <button
                                        type="button"
                                        disabled={savingInline}
                                        onClick={() => handleSaveInline(q.questionId)}
                                        className="px-3 py-1 bg-primary text-primary-foreground font-semibold rounded-lg text-xs hover:bg-primary/90 transition"
                                      >
                                        {savingInline ? 'Saving…' : 'Save'}
                                      </button>
                                      <button
                                        type="button"
                                        onClick={() => setEditingQuestionId(null)}
                                        className="px-2.5 py-1 text-xs text-muted-foreground hover:bg-muted rounded-lg"
                                      >
                                        Cancel
                                      </button>
                                    </div>
                                  </div>
                                ) : (
                                  <div className="pt-2 border-t border-border/40 flex items-center justify-between text-[11px] text-muted-foreground">
                                    <div>
                                      Created by <strong>{q.createdByName || 'Admin'}</strong> on{' '}
                                      {new Date(q.createdAt).toLocaleDateString()}
                                      {q.approvedBy && (
                                        <>
                                          {' '}· Approved by <strong>{q.approvedByName || 'Admin'}</strong>
                                        </>
                                      )}
                                    </div>
                                    <button
                                      type="button"
                                      onClick={() => {
                                        setEditingQuestionId(q.questionId);
                                        setEditTopicId(q.topicId || '');
                                        setEditDifficulty(q.difficulty);
                                      }}
                                      className="text-primary hover:underline font-semibold flex items-center gap-1"
                                    >
                                      <Edit2 size={12} /> Quick Edit Topic / Difficulty
                                    </button>
                                  </div>
                                )}
                              </div>
                            )}
                          </td>

                          {/* Topic */}
                          <td className="py-3 px-3 align-top whitespace-nowrap">
                            <span className="font-medium text-foreground">{q.topicName || '—'}</span>
                          </td>

                          {/* Difficulty */}
                          <td className="py-3 px-3 align-top whitespace-nowrap">
                            <DifficultyBadge difficulty={q.difficulty} />
                          </td>

                          {/* Language */}
                          <td className="py-3 px-3 align-top whitespace-nowrap">
                            <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-muted text-muted-foreground">
                              {q.language}
                            </span>
                          </td>

                          {/* Status */}
                          <td className="py-3 px-3 align-top whitespace-nowrap">
                            <StatusBadge status={q.status} />
                          </td>

                          {/* Source */}
                          <td className="py-3 px-3 align-top whitespace-nowrap">
                            <SourceBadge source={q.source} />
                          </td>

                          {/* Correct Rate */}
                          <td className="py-3 px-3 align-top text-center whitespace-nowrap">
                            {q.correctRate !== null ? (
                              <span
                                className={`font-semibold ${
                                  q.correctRate < 40
                                    ? 'text-rose-600 dark:text-rose-400 font-bold'
                                    : 'text-foreground'
                                }`}
                              >
                                {q.correctRate}%
                                <span className="block text-[10px] text-muted-foreground font-normal">
                                  ({q.answerCount} ans)
                                </span>
                              </span>
                            ) : (
                              <span className="text-muted-foreground/60">—</span>
                            )}
                          </td>

                          {/* Reports */}
                          <td className="py-3 px-3 align-top text-center whitespace-nowrap">
                            {q.openReportCount > 0 ? (
                              <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-full text-[10px] font-bold bg-rose-500/10 text-rose-600 dark:text-rose-400">
                                <Flag size={10} />
                                {q.openReportCount}
                              </span>
                            ) : (
                              <span className="text-muted-foreground/40">0</span>
                            )}
                          </td>

                          {/* Actions */}
                          <td className="py-3 px-4 align-top text-right whitespace-nowrap">
                            <div className="flex items-center justify-end gap-1.5">
                              {/* Approve Button */}
                              {q.status !== 'APPROVED' && (
                                <button
                                  type="button"
                                  onClick={() => handleApprove(q.questionId)}
                                  className="p-1.5 rounded-lg text-emerald-600 dark:text-emerald-400 hover:bg-emerald-500/10 transition"
                                  title="Approve Question"
                                >
                                  <CheckCircle2 size={16} />
                                </button>
                              )}

                              {/* Archive Button */}
                              {q.status !== 'ARCHIVED' && (
                                <button
                                  type="button"
                                  onClick={() => handleArchive(q.questionId)}
                                  className="p-1.5 rounded-lg text-amber-600 dark:text-amber-400 hover:bg-amber-500/10 transition"
                                  title="Archive Question"
                                >
                                  <Archive size={16} />
                                </button>
                              )}

                              {/* Restore Button */}
                              {q.status === 'ARCHIVED' && (
                                <button
                                  type="button"
                                  onClick={() => handleRestore(q.questionId)}
                                  className="p-1.5 rounded-lg text-blue-600 dark:text-blue-400 hover:bg-blue-500/10 transition"
                                  title="Restore to Pending"
                                >
                                  <RotateCcw size={16} />
                                </button>
                              )}

                              {/* Edit in Question Form */}
                              <button
                                type="button"
                                onClick={() => navigate(`/admin/question-bank/${q.questionId}`)}
                                className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted transition"
                                title="Full Edit Form"
                              >
                                <Edit2 size={15} />
                              </button>
                            </div>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}

            {/* Pagination */}
            {totalPages > 1 && (
              <div className="p-4 border-t border-border flex items-center justify-between text-xs text-muted-foreground">
                <div>
                  Showing {questions.length} of {totalElements} questions
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    disabled={page === 0}
                    onClick={() => setPage((p) => Math.max(0, p - 1))}
                    className="p-1.5 rounded-lg border border-border bg-card text-foreground disabled:opacity-40 disabled:cursor-not-allowed hover:bg-muted transition"
                  >
                    <ChevronLeft size={16} />
                  </button>
                  <span className="font-semibold text-foreground px-2">
                    {page + 1} / {totalPages}
                  </span>
                  <button
                    type="button"
                    disabled={page >= totalPages - 1}
                    onClick={() => setPage((p) => p + 1)}
                    className="p-1.5 rounded-lg border border-border bg-card text-foreground disabled:opacity-40 disabled:cursor-not-allowed hover:bg-muted transition"
                  >
                    <ChevronRight size={16} />
                  </button>
                </div>
              </div>
            )}
          </div>
        </>
      )}

      {/* Floating Bulk Action Bar */}
      {selectedIds.length > 0 && (
        <div className="fixed bottom-6 left-1/2 -translate-x-1/2 z-40 flex items-center gap-3 px-5 py-3 rounded-2xl bg-card border border-border shadow-2xl animate-in fade-in slide-in-from-bottom-4 duration-200">
          <span className="text-xs font-semibold text-foreground">
            {selectedIds.length} question{selectedIds.length > 1 ? 's' : ''} selected
          </span>
          <div className="h-4 w-[1px] bg-border" />
          <button
            type="button"
            onClick={handleBulkApprove}
            className="px-3.5 py-1.5 rounded-xl text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700 transition flex items-center gap-1.5 shadow-xs"
          >
            <CheckCircle2 size={14} />
            <span>Approve Selected</span>
          </button>
          <button
            type="button"
            onClick={handleBulkGenerateExplanations}
            className="px-3.5 py-1.5 rounded-xl text-xs font-semibold bg-violet-600 text-white hover:bg-violet-700 transition flex items-center gap-1.5 shadow-xs"
          >
            <Sparkles size={14} />
            <span>Generate Missing Explanations</span>
          </button>
          <button
            type="button"
            onClick={handleBulkArchive}
            className="px-3.5 py-1.5 rounded-xl text-xs font-semibold bg-amber-600 text-white hover:bg-amber-700 transition flex items-center gap-1.5 shadow-xs"
          >
            <Archive size={14} />
            <span>Archive Selected</span>
          </button>
          <button
            type="button"
            onClick={() => setSelectedIds([])}
            className="px-2 py-1 rounded-lg text-xs text-muted-foreground hover:bg-muted hover:text-foreground transition"
          >
            Clear
          </button>
        </div>
      )}

      {/* Confirmation Dialog */}
      {confirmDialog && (
        <ConfirmDialog
          isOpen={confirmDialog.isOpen}
          title={confirmDialog.title}
          description={confirmDialog.description}
          confirmVariant={confirmDialog.confirmVariant}
          onConfirm={async () => {
            await confirmDialog.action();
            setConfirmDialog(null);
          }}
          onCancel={() => setConfirmDialog(null)}
        />
      )}

      {/* Bulk Result Dialog */}
      {bulkResult && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-xs p-4 animate-in fade-in duration-150">
          <div className="bg-card rounded-3xl border border-border p-6 max-w-lg w-full shadow-2xl animate-in zoom-in-95 duration-150">
            <div className="flex items-center justify-between pb-3 border-b border-border">
              <div className="flex items-center gap-2">
                <div className="flex h-8 w-8 items-center justify-center rounded-xl bg-primary/10 text-primary">
                  <CheckCircle2 size={18} />
                </div>
                <div>
                  <h3 className="text-sm font-bold text-foreground">
                    Bulk {bulkResult.action === 'approve' ? 'Approval' : bulkResult.action === 'archive' ? 'Archive' : 'Explanation Generation'} Result
                  </h3>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setBulkResult(null)}
                className="p-1 rounded-lg text-muted-foreground hover:bg-muted transition"
              >
                <X size={16} />
              </button>
            </div>

            <div className="my-5 grid grid-cols-2 gap-3">
              <div className="rounded-2xl border border-emerald-500/20 bg-emerald-500/10 p-3.5 text-center">
                <span className="text-2xl font-black text-emerald-700 dark:text-emerald-300">
                  {bulkResult.successCount}
                </span>
                <p className="text-xs font-semibold text-emerald-800 dark:text-emerald-200 mt-0.5">
                  {bulkResult.action === 'approve' ? 'Approved' : bulkResult.action === 'archive' ? 'Archived' : 'Updated'}
                </p>
              </div>
              <div className="rounded-2xl border border-amber-500/20 bg-amber-500/10 p-3.5 text-center">
                <span className="text-2xl font-black text-amber-700 dark:text-amber-300">
                  {bulkResult.skipped.length}
                </span>
                <p className="text-xs font-semibold text-amber-800 dark:text-amber-200 mt-0.5">
                  Skipped (Remain Selected)
                </p>
              </div>
            </div>

            {bulkResult.skipped.length > 0 && (
              <div className="mb-5 space-y-2">
                <p className="text-xs font-medium text-foreground">
                  The following questions could not be {bulkResult.action === 'approve' ? 'approved' : bulkResult.action === 'archive' ? 'archived' : 'updated'}:
                </p>
                <div className="max-h-48 overflow-y-auto rounded-xl border border-border bg-muted/40 p-2 space-y-1.5 text-xs">
                  {bulkResult.skipped.map((s) => (
                    <div
                      key={s.id}
                      className="flex items-start justify-between gap-2 p-2 rounded-lg bg-card border border-border/50"
                    >
                      <span className="font-semibold text-foreground shrink-0">ID #{s.id}</span>
                      <span className="text-rose-600 dark:text-rose-400 text-right">{s.reason}</span>
                    </div>
                  ))}
                </div>
              </div>
            )}

            <div className="flex justify-end">
              <button
                type="button"
                onClick={() => setBulkResult(null)}
                className="px-4 py-2 rounded-xl text-xs font-semibold bg-primary text-primary-foreground hover:bg-primary/90 transition"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
