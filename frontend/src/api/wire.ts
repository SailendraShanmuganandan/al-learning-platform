/**
 * Raw JSON shapes returned by the backend (commerce DTOs use snake_case via
 * @JsonProperty), and small helpers for normalising them. Fields the DTO
 * always writes are required; the camelCase spellings the normalisers also
 * accept are optional.
 */

/** Java BigDecimal: Jackson writes a JSON number, but strings are tolerated. */
export type Decimal = number | string;

/** Number value of a Decimal field; missing values count as 0. */
export function toDecimal(value: Decimal | null | undefined): number {
  return typeof value === 'number' ? value : parseFloat(value ?? '0');
}

/** Spring Data Page<T> as serialised by the backend. */
export interface SpringPageWire<T> {
  content?: T[];
  totalElements?: number;
  totalPages?: number;
  size?: number;
  number?: number;
  empty?: boolean;
}

/** commerce/dto/OrderItemResponse (every component is always written). */
export interface OrderItemWire {
  order_item_id: number;
  orderItemId?: number;
  product_id: number;
  productId?: number;
  product_name: string;
  productName?: string;
  product_type: string;
  productType?: string;
  quantity: number;
  unit_price: Decimal;
  unitPrice?: Decimal;
  subtotal: Decimal;
}

/**
 * commerce/dto/PaymentDetailResponse. The id is serialised as `id`;
 * needs_review, review_*, reviewed_at and refunded_at are
 * @JsonInclude(NON_NULL) and may be absent.
 */
export interface PaymentDetailWire {
  id: number;
  payment_id?: number;
  paymentId?: number;
  order_id: number;
  orderId?: number;
  payment_method: string;
  paymentMethod?: string;
  payment_status: string;
  paymentStatus?: string;
  amount: Decimal;
  transaction_reference?: string | null;
  transactionReference?: string | null;
  paid_at?: string | null;
  paidAt?: string | null;
  created_at: string;
  createdAt?: string;
  needs_review?: boolean;
  needsReview?: boolean;
  review_reason?: string | null;
  reviewReason?: string | null;
  review_note?: string | null;
  reviewNote?: string | null;
  reviewed_at?: string | null;
  reviewedAt?: string | null;
  refunded_at?: string | null;
  refundedAt?: string | null;
}

/** Shared order-item normaliser (customer and admin order views). */
export function normalizeOrderItem(it: OrderItemWire) {
  return {
    orderItemId: it.orderItemId ?? it.order_item_id,
    productId: it.productId ?? it.product_id,
    productName: it.productName ?? it.product_name,
    productType: it.productType ?? it.product_type,
    quantity: it.quantity ?? 1,
    unitPrice: typeof it.unitPrice === 'number' ? it.unitPrice : toDecimal(it.unit_price ?? it.unitPrice),
    subtotal: toDecimal(it.subtotal),
  };
}
