import { useState } from 'react';
import { ChapterPicker } from '../../learning-admin/components/ChapterPicker';
import { TopicsManagerModal } from '../../learning-admin/components/TopicsManagerModal';
import { FolderTree, Sparkles, BookOpen } from 'lucide-react';

export default function AdminChapterTopicsPage() {
  const [selectedSubjectId, setSelectedSubjectId] = useState<number | null>(null);
  const [selectedChapterId, setSelectedChapterId] = useState<number | null>(null);
  const [isModalOpen, setIsModalOpen] = useState(false);

  function handleSelectionChange(chapterId: number | null, subjectId: number | null) {
    setSelectedChapterId(chapterId);
    setSelectedSubjectId(subjectId);
  }

  return (
    <div className="space-y-6">
      {/* Header */}
      <div>
        <div className="flex items-center gap-3">
          <h1 className="text-2xl font-bold tracking-tight text-foreground">Chapter Topics</h1>
          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-primary/10 text-primary">
            <FolderTree size={12} />
            Curriculum
          </span>
        </div>
        <p className="text-sm text-muted-foreground mt-1">
          Configure subtopics and learning objectives for each chapter to categorize question bank items and study sessions.
        </p>
      </div>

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

        {selectedChapterId ? (
          <div className="pt-4 border-t border-border flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
            <div>
              <p className="text-sm font-medium text-foreground">
                Chapter #{selectedChapterId} Selected
              </p>
              <p className="text-xs text-muted-foreground">
                Click below to add, rename, enable, or disable topics within this chapter.
              </p>
            </div>

            <button
              type="button"
              onClick={() => setIsModalOpen(true)}
              className="inline-flex items-center justify-center gap-2 px-4 py-2.5 text-xs font-semibold rounded-xl bg-primary text-primary-foreground hover:bg-primary/90 transition shadow-xs"
            >
              <Sparkles size={14} />
              <span>Manage Topics</span>
            </button>
          </div>
        ) : (
          <div className="py-8 text-center text-muted-foreground text-xs border border-dashed border-border rounded-xl bg-muted/20">
            Please select both a Subject and a Chapter to view and configure its topics.
          </div>
        )}
      </div>

      {/* Topics Manager Modal */}
      {selectedChapterId && (
        <TopicsManagerModal
          isOpen={isModalOpen}
          chapterId={selectedChapterId}
          chapterName={`Chapter #${selectedChapterId}`}
          onClose={() => setIsModalOpen(false)}
        />
      )}
    </div>
  );
}
