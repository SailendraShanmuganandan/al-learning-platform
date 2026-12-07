import { apiFetch } from './authApi';
import type { PageResponse, OrderItem, PaymentStatus, FulfillmentStatus } from './orderApi';
import { normalizeOrderItem, toDecimal, type Decimal, type OrderItemWire, type PaymentDetailWire, type SpringPageWire } from './wire';

export interface AdminOrderListItem {
  orderId: number;
  customerName: string;
  customerEmail: string;
  subtotal: number;
  deliveryFee: number;
  totalAmount: number;
  paymentStatus: PaymentStatus;
  fulfillmentStatus: FulfillmentStatus;
  createdAt: string;
  needsReview: boolean;
}

export interface AdminPaymentDetail {
  paymentId: number;
  orderId: number;
  paymentMethod: string;
  paymentStatus: string;
  amount: number;
  transactionReference: string | null;
  paidAt: string | null;
  createdAt: string;
  needsReview: boolean;
  reviewReason: string | null;
  reviewNote: string | null;
  reviewedAt: string | null;
  refundedAt: string | null;
}

export interface AdminOrderDetail {
  orderId: number;
  customerName: string;
  customerEmail: string;
  customerPhone: string | null;
  subtotal: number;
  deliveryFee: number;
  totalAmount: number;
  paymentStatus: PaymentStatus;
  fulfillmentStatus: FulfillmentStatus;
  trackingNote: string | null;
  courierName: string | null;
  trackingNumber: string | null;
  expiresAt: string;
  createdAt: string;
  shipRecipientName: string | null;
  shipPhone: string | null;
  shipAddressLine1: string | null;
  shipAddressLine2: string | null;
  shipCity: string | null;
  shipDistrict: string | null;
  shipPostalCode: string | null;
  items: OrderItem[];
  payments: AdminPaymentDetail[];
}

export interface AdminPaymentListItem {
  paymentId: number;
  orderId: number;
  amount: number;
  status: string;
  transactionReference: string | null;
  needsReview: boolean;
  reviewReason: string | null;
  paidAt: string | null;
  createdAt: string;
}

export interface OrderFilterParams {
  paymentStatus?: string;
  fulfillmentStatus?: string;
  q?: string;
  needsReview?: boolean;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

export interface PaymentFilterParams {
  status?: string;
  needsReview?: boolean;
  orderId?: number;
  page?: number;
  size?: number;
}

/** commerce/dto/AdminOrderListItem */
interface AdminOrderListItemWire {
  order_id: number;
  orderId?: number;
  customer_name?: string;
  customerName?: string;
  customer_email?: string;
  customerEmail?: string;
  subtotal: Decimal;
  delivery_fee: Decimal;
  deliveryFee?: Decimal;
  total_amount: Decimal;
  totalAmount?: Decimal;
  payment_status: PaymentStatus;
  paymentStatus?: PaymentStatus;
  fulfillment_status: FulfillmentStatus;
  fulfillmentStatus?: FulfillmentStatus;
  created_at: string;
  createdAt?: string;
  needs_review?: boolean;
  needsReview?: boolean;
}

/** commerce/dto/AdminOrderDetail (nullable fields are NON_NULL, so may be absent). */
interface AdminOrderDetailWire {
  order_id: number;
  orderId?: number;
  customer_name?: string;
  customerName?: string;
  customer_email?: string;
  customerEmail?: string;
  customer_phone?: string | null;
  customerPhone?: string | null;
  subtotal: Decimal;
  delivery_fee: Decimal;
  deliveryFee?: Decimal;
  total_amount: Decimal;
  totalAmount?: Decimal;
  payment_status: PaymentStatus;
  paymentStatus?: PaymentStatus;
  fulfillment_status: FulfillmentStatus;
  fulfillmentStatus?: FulfillmentStatus;
  tracking_note?: string | null;
  trackingNote?: string | null;
  courier_name?: string | null;
  courierName?: string | null;
  tracking_number?: string | null;
  trackingNumber?: string | null;
  expires_at: string;
  expiresAt?: string;
  created_at: string;
  createdAt?: string;
  ship_recipient_name?: string | null;
  shipRecipientName?: string | null;
  ship_phone?: string | null;
  shipPhone?: string | null;
  ship_address_line_1?: string | null;
  shipAddressLine1?: string | null;
  ship_address_line_2?: string | null;
  shipAddressLine2?: string | null;
  ship_city?: string | null;
  shipCity?: string | null;
  ship_district?: string | null;
  shipDistrict?: string | null;
  ship_postal_code?: string | null;
  shipPostalCode?: string | null;
  items?: OrderItemWire[];
  payments?: PaymentDetailWire[];
}

/** commerce/dto/AdminPaymentListItem */
interface AdminPaymentListItemWire {
  payment_id: number;
  paymentId?: number;
  order_id: number;
  orderId?: number;
  amount: Decimal;
  status?: string;
  payment_status: string;
  paymentStatus?: string;
  transaction_reference?: string | null;
  transactionReference?: string | null;
  needs_review?: boolean;
  needsReview?: boolean;
  review_reason?: string | null;
  reviewReason?: string | null;
  paid_at?: string | null;
  paidAt?: string | null;
  created_at: string;
  createdAt?: string;
}

function normalizeAdminOrderListItem(raw: AdminOrderListItemWire): AdminOrderListItem {
  return {
    orderId: raw.orderId ?? raw.order_id,
    customerName: raw.customerName ?? raw.customer_name ?? '—',
    customerEmail: raw.customerEmail ?? raw.customer_email ?? '—',
    subtotal: toDecimal(raw.subtotal),
    deliveryFee: typeof raw.deliveryFee === 'number' ? raw.deliveryFee : toDecimal(raw.delivery_fee ?? raw.deliveryFee),
    totalAmount: typeof raw.totalAmount === 'number' ? raw.totalAmount : toDecimal(raw.total_amount ?? raw.totalAmount),
    paymentStatus: raw.paymentStatus ?? raw.payment_status,
    fulfillmentStatus: raw.fulfillmentStatus ?? raw.fulfillment_status,
    createdAt: raw.createdAt ?? raw.created_at,
    needsReview: raw.needsReview ?? raw.needs_review ?? false,
  };
}

function normalizePaymentDetail(raw: PaymentDetailWire): AdminPaymentDetail {
  return {
    // PaymentDetailResponse serialises its id as `id`.
    paymentId: raw.paymentId ?? raw.payment_id ?? raw.id,
    orderId: raw.orderId ?? raw.order_id,
    paymentMethod: raw.paymentMethod ?? raw.payment_method,
    paymentStatus: raw.paymentStatus ?? raw.payment_status,
    amount: toDecimal(raw.amount),
    transactionReference: raw.transactionReference ?? raw.transaction_reference ?? null,
    paidAt: raw.paidAt ?? raw.paid_at ?? null,
    createdAt: raw.createdAt ?? raw.created_at,
    needsReview: raw.needsReview ?? raw.needs_review ?? false,
    reviewReason: raw.reviewReason ?? raw.review_reason ?? null,
    reviewNote: raw.reviewNote ?? raw.review_note ?? null,
    reviewedAt: raw.reviewedAt ?? raw.reviewed_at ?? null,
    refundedAt: raw.refundedAt ?? raw.refunded_at ?? null,
  };
}

function normalizeAdminOrderDetail(raw: AdminOrderDetailWire): AdminOrderDetail {
  return {
    orderId: raw.orderId ?? raw.order_id,
    customerName: raw.customerName ?? raw.customer_name ?? '—',
    customerEmail: raw.customerEmail ?? raw.customer_email ?? '—',
    customerPhone: raw.customerPhone ?? raw.customer_phone ?? null,
    subtotal: toDecimal(raw.subtotal),
    deliveryFee: typeof raw.deliveryFee === 'number' ? raw.deliveryFee : toDecimal(raw.delivery_fee ?? raw.deliveryFee),
    totalAmount: typeof raw.totalAmount === 'number' ? raw.totalAmount : toDecimal(raw.total_amount ?? raw.totalAmount),
    paymentStatus: raw.paymentStatus ?? raw.payment_status,
    fulfillmentStatus: raw.fulfillmentStatus ?? raw.fulfillment_status,
    trackingNote: raw.trackingNote ?? raw.tracking_note ?? null,
    courierName: raw.courierName ?? raw.courier_name ?? null,
    trackingNumber: raw.trackingNumber ?? raw.tracking_number ?? null,
    expiresAt: raw.expiresAt ?? raw.expires_at,
    createdAt: raw.createdAt ?? raw.created_at,
    shipRecipientName: raw.shipRecipientName ?? raw.ship_recipient_name ?? null,
    shipPhone: raw.shipPhone ?? raw.ship_phone ?? null,
    shipAddressLine1: raw.shipAddressLine1 ?? raw.ship_address_line_1 ?? null,
    shipAddressLine2: raw.shipAddressLine2 ?? raw.ship_address_line_2 ?? null,
    shipCity: raw.shipCity ?? raw.ship_city ?? null,
    shipDistrict: raw.shipDistrict ?? raw.ship_district ?? null,
    shipPostalCode: raw.shipPostalCode ?? raw.ship_postal_code ?? null,
    items: (raw.items || []).map(normalizeOrderItem),
    payments: (raw.payments || []).map(normalizePaymentDetail),
  };
}

function normalizeAdminPaymentListItem(raw: AdminPaymentListItemWire): AdminPaymentListItem {
  return {
    paymentId: raw.paymentId ?? raw.payment_id,
    orderId: raw.orderId ?? raw.order_id,
    amount: toDecimal(raw.amount),
    status: raw.status ?? raw.paymentStatus ?? raw.payment_status,
    transactionReference: raw.transactionReference ?? raw.transaction_reference ?? null,
    needsReview: raw.needsReview ?? raw.needs_review ?? false,
    reviewReason: raw.reviewReason ?? raw.review_reason ?? null,
    paidAt: raw.paidAt ?? raw.paid_at ?? null,
    createdAt: raw.createdAt ?? raw.created_at,
  };
}

// ── Orders Endpoints ─────────────────────────────────────────────────────────

export async function getAdminOrders(params: OrderFilterParams = {}): Promise<PageResponse<AdminOrderListItem>> {
  const query = new URLSearchParams();
  if (params.paymentStatus) query.set('paymentStatus', params.paymentStatus);
  if (params.fulfillmentStatus) query.set('fulfillmentStatus', params.fulfillmentStatus);
  if (params.q) query.set('q', params.q);
  if (params.needsReview !== undefined) query.set('needsReview', String(params.needsReview));
  if (params.from) query.set('from', params.from);
  if (params.to) query.set('to', params.to);
  if (params.page !== undefined) query.set('page', String(params.page));
  if (params.size !== undefined) query.set('size', String(params.size));

  const raw = await apiFetch<SpringPageWire<AdminOrderListItemWire>>(`/api/admin/orders?${query.toString()}`);
  return {
    content: (raw.content || []).map(normalizeAdminOrderListItem),
    totalElements: raw.totalElements ?? 0,
    totalPages: raw.totalPages ?? 0,
    size: raw.size ?? (params.size ?? 10),
    number: raw.number ?? (params.page ?? 0),
    empty: raw.empty ?? true,
  };
}

export async function getAdminOrderDetail(orderId: number): Promise<AdminOrderDetail> {
  const raw = await apiFetch<AdminOrderDetailWire>(`/api/admin/orders/${orderId}`);
  return normalizeAdminOrderDetail(raw);
}

export async function updateFulfillmentStatus(
  orderId: number,
  status: string,
  trackingNote?: string,
  courierName?: string,
  trackingNumber?: string
): Promise<AdminOrderDetail> {
  const body: {
    status: string;
    tracking_note?: string;
    trackingNote?: string;
    courier_name?: string;
    courierName?: string;
    tracking_number?: string;
    trackingNumber?: string;
  } = {
    status,
  };
  if (trackingNote !== undefined) {
    body.trackingNote = trackingNote;
    body.tracking_note = trackingNote;
  }
  if (courierName !== undefined) {
    body.courierName = courierName;
    body.courier_name = courierName;
  }
  if (trackingNumber !== undefined) {
    body.trackingNumber = trackingNumber;
    body.tracking_number = trackingNumber;
  }
  const raw = await apiFetch<AdminOrderDetailWire>(`/api/admin/orders/${orderId}/fulfillment-status`, {
    method: 'PATCH',
    body: JSON.stringify(body),
  });
  return normalizeAdminOrderDetail(raw);
}

// ── Payments Endpoints ───────────────────────────────────────────────────────

export async function getAdminPayments(params: PaymentFilterParams = {}): Promise<PageResponse<AdminPaymentListItem>> {
  const query = new URLSearchParams();
  if (params.status) query.set('status', params.status);
  if (params.needsReview !== undefined) query.set('needsReview', String(params.needsReview));
  if (params.orderId !== undefined) query.set('orderId', String(params.orderId));
  if (params.page !== undefined) query.set('page', String(params.page));
  if (params.size !== undefined) query.set('size', String(params.size));

  const raw = await apiFetch<SpringPageWire<AdminPaymentListItemWire>>(`/api/admin/payments?${query.toString()}`);
  return {
    content: (raw.content || []).map(normalizeAdminPaymentListItem),
    totalElements: raw.totalElements ?? 0,
    totalPages: raw.totalPages ?? 0,
    size: raw.size ?? (params.size ?? 10),
    number: raw.number ?? (params.page ?? 0),
    empty: raw.empty ?? true,
  };
}

export async function getNeedsReviewCount(): Promise<number> {
  try {
    const raw = await apiFetch<{ count: number }>('/api/admin/payments/needs-review-count');
    return raw.count ?? 0;
  } catch {
    return 0;
  }
}

export async function resolvePaymentReview(paymentId: number, note: string): Promise<AdminPaymentDetail> {
  const raw = await apiFetch<PaymentDetailWire>(`/api/admin/payments/${paymentId}/resolve-review`, {
    method: 'PATCH',
    body: JSON.stringify({ note }),
  });
  return normalizePaymentDetail(raw);
}

export async function refundPayment(paymentId: number, note: string): Promise<AdminPaymentDetail> {
  const raw = await apiFetch<PaymentDetailWire>(`/api/admin/payments/${paymentId}/refund`, {
    method: 'PATCH',
    body: JSON.stringify({ note }),
  });
  return normalizePaymentDetail(raw);
}
