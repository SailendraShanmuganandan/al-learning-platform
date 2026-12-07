/**
 * Factories for API response bodies, shaped like the real backend JSON
 * (records in backend/src/main/java). Commerce responses are snake_case on the
 * wire (@JsonProperty), so their factories produce snake_case and the app's
 * normalizers get exercised. Learning and admin DTOs are camelCase.
 */

import type { FulfillmentStatus, PaymentStatus } from '../api/orderApi';

let seq = 1000;
export const nextId = () => ++seq;
export const resetIds = () => {
  seq = 1000;
};

const ts = '2026-11-01T10:00:00Z';

// ---------------------------------------------------------------------------
// Auth / users — auth/UserResponse.java, auth/AuthResponse.java
// ---------------------------------------------------------------------------

export interface WireUser {
  userId: number;
  fullName: string;
  email: string;
  phone: string | null;
  role: 'STUDENT' | 'ADMIN';
  accountStatus: 'ACTIVE' | 'SUSPENDED' | 'DELETED';
  isEmailVerified: boolean;
  createdAt: string;
}

export function makeUser(overrides: Partial<WireUser> = {}): WireUser {
  return {
    userId: 7,
    fullName: 'Nimal Perera',
    email: 'nimal@example.com',
    phone: null,
    role: 'STUDENT',
    accountStatus: 'ACTIVE',
    isEmailVerified: true,
    createdAt: ts,
    ...overrides,
  };
}

export const makeStudent = (o: Partial<WireUser> = {}) => makeUser({ role: 'STUDENT', ...o });
export const makeAdmin = (o: Partial<WireUser> = {}) =>
  makeUser({ userId: 1, fullName: 'Admin User', email: 'admin@example.com', role: 'ADMIN', ...o });

export function makeAuthResponse(user: WireUser = makeStudent(), token = 'test-token') {
  return { token, tokenType: 'Bearer', user };
}

/** GlobalExceptionHandler error body. */
export function makeApiError(status: number, error: string, message: string, extra: Record<string, unknown> = {}) {
  return { timestamp: ts, status, error, message, ...extra };
}

// ---------------------------------------------------------------------------
// Catalog — SubjectResponse, ChapterResponse, ProductSummaryResponse, ProductDetailResponse
// ---------------------------------------------------------------------------

export function makeSubject(overrides: Record<string, unknown> = {}) {
  return {
    subjectId: 1,
    name: 'ICT',
    description: 'A/L Information & Communication Technology',
    status: 'ACTIVE',
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

export function makeChapter(overrides: Record<string, unknown> = {}) {
  return {
    chapterId: 3,
    subjectId: 1,
    name: 'Data Representation',
    chapterOrder: 1,
    description: 'Number systems and encoding',
    status: 'ACTIVE',
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

export function makeProductSummary(overrides: Record<string, unknown> = {}) {
  const id = (overrides.productId as number) ?? nextId();
  return {
    productId: id,
    name: 'Data Representation Notes',
    slug: `notes-${id}`,
    productType: 'PHYSICAL_NOTE',
    price: 1200,
    status: 'ACTIVE',
    thumbnailUrl: null,
    stockQuantity: 25,
    pageCount: 40,
    durationSeconds: null,
    hasAttachmentPdf: false,
    chapterCount: 1,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

export function makeProductDetail(overrides: Record<string, unknown> = {}) {
  const base = makeProductSummary(overrides);
  return {
    ...base,
    description: 'Printed revision notes.',
    chapterIds: [3],
    providerVideoId: null,
    videoDescription: null,
    attachmentPdfName: null,
    attachmentPdfSize: null,
    ...overrides,
  };
}

/** Spring Data Page<T> JSON. */
export function makePage<T>(content: T[], opts: { number?: number; size?: number; totalElements?: number } = {}) {
  const size = opts.size ?? 20;
  const totalElements = opts.totalElements ?? content.length;
  const totalPages = Math.max(1, Math.ceil(totalElements / size));
  const number = opts.number ?? 0;
  return {
    content,
    totalElements,
    totalPages,
    size,
    number,
    numberOfElements: content.length,
    first: number === 0,
    last: number >= totalPages - 1,
    empty: content.length === 0,
  };
}

// ---------------------------------------------------------------------------
// Cart — commerce/dto/CartResponse.java, CartItemResponse.java (snake_case)
// ---------------------------------------------------------------------------

export function makeCartItemWire(overrides: Record<string, unknown> = {}) {
  const quantity = (overrides.quantity as number) ?? 1;
  const unitPrice = (overrides.unit_price as number) ?? 1200;
  return {
    id: nextId(),
    product_id: 501,
    name: 'Data Representation Notes',
    slug: 'data-representation-notes',
    type: 'PHYSICAL_NOTE',
    thumbnail_url: null,
    quantity,
    unit_price: unitPrice,
    line_total: unitPrice * quantity,
    current_price: unitPrice,
    price_changed: false,
    unavailable: false,
    out_of_stock: false,
    insufficient_stock: false,
    ...overrides,
  };
}

export function makeCartWire(items: ReturnType<typeof makeCartItemWire>[] = []) {
  return {
    cart_id: items.length ? 99 : null,
    items,
    item_count: items.reduce((s, i) => s + (i.quantity as number), 0),
    subtotal: items.reduce((s, i) => s + (i.line_total as number), 0),
  };
}

// ---------------------------------------------------------------------------
// Orders — commerce/dto/OrderResponse.java (snake_case)
// ---------------------------------------------------------------------------

export function makeOrderItemWire(overrides: Record<string, unknown> = {}) {
  return {
    order_item_id: nextId(),
    product_id: 501,
    product_name: 'Data Representation Notes',
    product_type: 'PHYSICAL_NOTE',
    quantity: 1,
    unit_price: 1200,
    subtotal: 1200,
    ...overrides,
  };
}

export function makeOrderWire(overrides: Record<string, unknown> = {}) {
  const items = (overrides.items as ReturnType<typeof makeOrderItemWire>[] | undefined) ?? [makeOrderItemWire()];
  return {
    order_id: 42,
    user_id: 7,
    payment_status: 'PENDING' as PaymentStatus,
    fulfillment_status: 'PENDING' as FulfillmentStatus,
    subtotal: 1200,
    delivery_fee: 350,
    total_amount: 1550,
    expires_at: new Date(Date.now() + 25 * 60 * 1000).toISOString(),
    created_at: ts,
    updated_at: ts,
    ship_recipient_name: 'Nimal Perera',
    ship_phone: '+94771234567',
    ship_address_line_1: '12 Galle Road',
    ship_address_line_2: null as string | null,
    ship_city: 'Colombo',
    ship_district: 'Colombo',
    ship_postal_code: '00300',
    latest_payment_status: null as string | null,
    tracking_note: null as string | null,
    courier_name: null as string | null,
    tracking_number: null as string | null,
    ...overrides,
    items,
  };
}

// ---------------------------------------------------------------------------
// Learning (student) — AttemptDetailResponse, StudentQuestionDto, ResultQuestionDto
// ---------------------------------------------------------------------------

export function makeQuestion(overrides: Record<string, unknown> = {}) {
  const questionId = (overrides.questionId as number) ?? nextId();
  return {
    questionId,
    order: 1,
    text: `Question ${questionId}`,
    difficulty: 'MEDIUM',
    topicId: 11,
    topicName: 'Binary',
    chapterId: 3,
    chapterName: 'Data Representation',
    options: [1, 2, 3, 4].map(n => ({ optionId: questionId * 10 + n, text: `Option ${n}`, order: n })),
    ...overrides,
  };
}

/** ResultQuestionDto: a StudentQuestionDto plus grading fields. */
export function makeResultQuestion(overrides: Record<string, unknown> & { isCorrect?: boolean } = {}) {
  const q = makeQuestion(overrides);
  const correctOptionId = q.options[0].optionId;
  const isCorrect = overrides.isCorrect ?? true;
  return {
    selectedOptionId: isCorrect ? correctOptionId : q.options[1].optionId,
    correctOptionId,
    isCorrect,
    explanation: `Because of rule ${q.questionId}.`,
    reportedByMe: false,
    ...q,
    ...overrides,
  };
}

export function makeAttempt(overrides: Record<string, unknown> = {}) {
  const questions = (overrides.questions as unknown[]) ?? [makeQuestion({ order: 1 }), makeQuestion({ order: 2 })];
  return {
    attemptId: 77,
    attemptType: 'CHAPTER_QUIZ',
    quizId: 5,
    chapterId: 3,
    status: 'IN_PROGRESS',
    language: 'EN',
    score: null,
    totalMarks: questions.length,
    percentage: null,
    startedAt: ts,
    completedAt: null,
    resumed: false,
    chapterBreakdown: [],
    ...overrides,
    questions,
  };
}

export function makeCompletedAttempt(questions: ReturnType<typeof makeResultQuestion>[], overrides: Record<string, unknown> = {}) {
  const score = questions.filter(q => q.isCorrect).length;
  return makeAttempt({
    status: 'COMPLETED',
    score,
    totalMarks: questions.length,
    percentage: Math.round((score / questions.length) * 100),
    completedAt: ts,
    questions,
    ...overrides,
  });
}

export function makeMistake(overrides: Record<string, unknown> = {}) {
  const id = nextId();
  return {
    mistakeId: id,
    questionId: id + 1,
    questionText: 'Convert 1010 to decimal',
    topicId: 11,
    topicName: 'Binary',
    chapterId: 3,
    chapterName: 'Data Representation',
    subjectId: 1,
    subjectName: 'ICT',
    consecutiveCorrect: 0,
    status: 'ACTIVE',
    lastPracticedAt: null,
    practiceable: true,
    explanation: null,
    ...overrides,
  };
}

/** learning/dto/StudySessionResponse.java */
export function makeStudySession(overrides: Record<string, unknown> = {}) {
  return {
    sessionId: 9,
    durationMinutes: 20,
    status: 'ACTIVE',
    resumed: false,
    startedAt: ts,
    endsAt: new Date(Date.now() + 20 * 60 * 1000).toISOString(),
    remainingSeconds: 1200,
    attemptId: 77,
    questionCount: 10,
    items: [
      { itemId: 1, order: 1, itemType: 'RESOURCE_REVIEW', completed: false, chapterName: 'Data Representation', topicName: 'Binary', product: null },
      { itemId: 2, order: 2, itemType: 'PRACTICE', completed: false, chapterName: 'Data Representation', topicName: null, product: null },
    ],
    result: null,
    ...overrides,
  };
}

/** ai/dto/AiStatusResponse.java */
export function makeAiStatus(studentFeaturesEnabled: boolean) {
  return { available: true, provider: 'mock', studentFeaturesEnabled };
}

// ---------------------------------------------------------------------------
// Learning (admin) — QuestionSummaryResponse / QuestionDetailResponse (options use optionText)
// ---------------------------------------------------------------------------

export function makeAdminOption(n: number, isCorrect = false, questionId = 300) {
  return { optionId: questionId * 10 + n, optionText: `Choice ${n}`, optionOrder: n, isCorrect };
}

export function makeAdminQuestion(overrides: Record<string, unknown> = {}) {
  const questionId = (overrides.questionId as number) ?? nextId();
  return {
    questionId,
    quizId: 5,
    chapterId: 3,
    chapterName: 'Data Representation',
    subjectName: 'ICT',
    topicId: 11,
    topicName: 'Binary',
    questionText: `What is question ${questionId}?`,
    explanation: 'Explained.',
    difficulty: 'MEDIUM',
    language: 'EN',
    status: 'PENDING',
    source: 'MANUAL',
    sourceDocumentId: null,
    sourceDocumentRemoved: false,
    sourceDocument: null,
    sourceExcerpt: null,
    generationJobId: null,
    createdBy: 1,
    createdByName: 'Admin User',
    createdAt: ts,
    approvedBy: null,
    approvedByName: null,
    approvedAt: null,
    optionsCount: 4,
    options: [1, 2, 3, 4].map(n => makeAdminOption(n, n === 1, questionId)),
    answerCount: 0,
    correctRate: null,
    openReportCount: 0,
    hasRecordedAnswers: false,
    updatedAt: ts,
    ...overrides,
  };
}

export function makeTopic(overrides: Record<string, unknown> = {}) {
  return { topicId: 11, chapterId: 3, name: 'Binary', status: 'ACTIVE', questionCount: 3, ...overrides };
}

// ---------------------------------------------------------------------------
// Addresses — user/dto/AddressResponse (camelCase)
// ---------------------------------------------------------------------------

export function makeAddress(overrides: Record<string, unknown> = {}) {
  return {
    addressId: 31,
    userId: 7,
    recipientName: 'Nimal Perera',
    phone: '+94771234567',
    addressLine1: '12 Galle Road',
    addressLine2: null,
    city: 'Colombo',
    district: 'Colombo',
    postalCode: '00300',
    isDefault: true,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

// ---------------------------------------------------------------------------
// Public catalog — catalog/dto/PublicProduct{Summary,Detail}Response (id/type/inStock)
// ---------------------------------------------------------------------------

export function makePublicProduct(overrides: Record<string, unknown> = {}) {
  const id = (overrides.id as number) ?? 501;
  const type = (overrides.type as string) ?? 'PHYSICAL_NOTE';
  const isNote = type === 'PHYSICAL_NOTE';
  return {
    id,
    name: isNote ? 'Data Representation Notes' : 'Networking Video Course',
    slug: isNote ? 'data-representation-notes' : 'networking-video-course',
    description: 'Exam-focused material.',
    type,
    price: isNote ? 1200 : 2500,
    thumbnailUrl: null,
    chapters: [{ chapterId: 3, name: 'Data Representation', subjectName: 'ICT' }],
    pageCount: isNote ? 40 : null,
    inStock: isNote ? true : null,
    durationSeconds: isNote ? null : 5400,
    videoDescription: isNote ? null : 'Full lesson.',
    hasAttachmentPdf: false,
    attachmentPdfName: null,
    attachmentPdfSize: null,
    chapterCount: 1,
    ...overrides,
  };
}

// ---------------------------------------------------------------------------
// My videos — commerce/dto/MyVideo{Summary,Detail}Response (mixed casing on the wire)
// ---------------------------------------------------------------------------

export function makeMyVideo(overrides: Record<string, unknown> = {}) {
  return {
    productId: 777,
    slug: 'networking-video-course',
    name: 'Networking Video Course',
    thumbnail_url: null,
    duration_seconds: 5400,
    description: 'Full lesson.',
    purchased_at: ts,
    hasAttachmentPdf: false,
    ...overrides,
  };
}

export function makeMyVideoDetail(overrides: Record<string, unknown> = {}) {
  return {
    ...makeMyVideo(),
    embedUrl: 'https://iframe.mediadelivery.net/embed/1/abc?token=signed&expires=9999999999',
    expiresAt: new Date(Date.now() + 2 * 3600_000).toISOString(),
    attachmentPdfName: null,
    attachmentPdfSize: null,
    ...overrides,
  };
}
