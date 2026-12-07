import { apiFetch } from './authApi';
import { normalizeOrderItem, toDecimal, type Decimal, type OrderItemWire, type SpringPageWire } from './wire';

export type PaymentStatus = 'PENDING' | 'PAID' | 'FAILED' | 'REFUNDED' | 'EXPIRED';
export type FulfillmentStatus = 'NOT_REQUIRED' | 'PENDING' | 'PROCESSING' | 'SHIPPED' | 'DELIVERED';

export interface OrderItem {
  orderItemId: number;
  productId: number;
  productName: string;
  productType: string;
  quantity: number;
  unitPrice: number;
  subtotal: number;
}

export interface Order {
  orderId: number;
  userId: number;
  paymentStatus: PaymentStatus;
  fulfillmentStatus: FulfillmentStatus;
  subtotal: number;
  deliveryFee: number;
  totalAmount: number;
  expiresAt: string;
  createdAt: string;
  updatedAt: string;
  shipRecipientName?: string | null;
  shipPhone?: string | null;
  shipAddressLine1?: string | null;
  shipAddressLine2?: string | null;
  shipCity?: string | null;
  shipDistrict?: string | null;
  shipPostalCode?: string | null;
  items: OrderItem[];
  latestPaymentStatus?: string | null;
  trackingNote?: string | null;
  courierName?: string | null;
  trackingNumber?: string | null;
}

export interface PaymentCreateResponse {
  checkoutUrl: string;
  fields: Record<string, string>;
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  size: number;
  number: number;
  empty: boolean;
}

export interface CheckoutPayload {
  addressId?: number | null;
}

/** commerce/dto/OrderResponse (snake_case on the wire; camelCase also accepted). */
export interface OrderWire {
  order_id: number;
  orderId?: number;
  user_id: number;
  userId?: number;
  payment_status: PaymentStatus;
  paymentStatus?: PaymentStatus;
  fulfillment_status: FulfillmentStatus;
  fulfillmentStatus?: FulfillmentStatus;
  subtotal: Decimal;
  delivery_fee: Decimal;
  deliveryFee?: Decimal;
  total_amount: Decimal;
  totalAmount?: Decimal;
  expires_at: string;
  expiresAt?: string;
  created_at: string;
  createdAt?: string;
  updated_at: string;
  updatedAt?: string;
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
  latest_payment_status?: string | null;
  latestPaymentStatus?: string | null;
  tracking_note?: string | null;
  trackingNote?: string | null;
  courier_name?: string | null;
  courierName?: string | null;
  tracking_number?: string | null;
  trackingNumber?: string | null;
}

/** commerce/dto/PaymentCreateResponse (writes both checkoutUrl and checkout_url). */
interface PaymentCreateWire {
  checkoutUrl: string;
  checkout_url?: string;
  fields?: Record<string, string>;
}

/**
 * Normalizes snake_case or camelCase order response from backend.
 */
export function normalizeOrder(raw: OrderWire): Order {
  return {
    orderId: raw.orderId ?? raw.order_id,
    userId: raw.userId ?? raw.user_id,
    paymentStatus: raw.paymentStatus ?? raw.payment_status,
    fulfillmentStatus: raw.fulfillmentStatus ?? raw.fulfillment_status,
    subtotal: toDecimal(raw.subtotal),
    deliveryFee: typeof raw.deliveryFee === 'number' ? raw.deliveryFee : toDecimal(raw.delivery_fee ?? raw.deliveryFee),
    totalAmount: typeof raw.totalAmount === 'number' ? raw.totalAmount : toDecimal(raw.total_amount ?? raw.totalAmount),
    expiresAt: raw.expiresAt ?? raw.expires_at,
    createdAt: raw.createdAt ?? raw.created_at,
    updatedAt: raw.updatedAt ?? raw.updated_at,
    shipRecipientName: raw.shipRecipientName ?? raw.ship_recipient_name ?? null,
    shipPhone: raw.shipPhone ?? raw.ship_phone ?? null,
    shipAddressLine1: raw.shipAddressLine1 ?? raw.ship_address_line_1 ?? null,
    shipAddressLine2: raw.shipAddressLine2 ?? raw.ship_address_line_2 ?? null,
    shipCity: raw.shipCity ?? raw.ship_city ?? null,
    shipDistrict: raw.shipDistrict ?? raw.ship_district ?? null,
    shipPostalCode: raw.shipPostalCode ?? raw.ship_postal_code ?? null,
    items: (raw.items || []).map(normalizeOrderItem),
    latestPaymentStatus: raw.latestPaymentStatus ?? raw.latest_payment_status ?? null,
    trackingNote: raw.trackingNote ?? raw.tracking_note ?? null,
    courierName: raw.courierName ?? raw.courier_name ?? null,
    trackingNumber: raw.trackingNumber ?? raw.tracking_number ?? null,
  };
}

/** POST /api/orders */
export async function createOrder(payload: CheckoutPayload): Promise<Order> {
  const raw = await apiFetch<OrderWire>('/api/orders', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
  return normalizeOrder(raw);
}

/** GET /api/orders */
export async function getMyOrders(page = 0, size = 10): Promise<PageResponse<Order>> {
  const raw = await apiFetch<SpringPageWire<OrderWire>>(`/api/orders?page=${page}&size=${size}`);
  return {
    content: (raw.content || []).map(normalizeOrder),
    totalElements: raw.totalElements ?? 0,
    totalPages: raw.totalPages ?? 0,
    size: raw.size ?? size,
    number: raw.number ?? page,
    empty: raw.empty ?? true,
  };
}

/** GET /api/orders/:id */
export async function getOrder(orderId: number): Promise<Order> {
  const raw = await apiFetch<OrderWire>(`/api/orders/${orderId}`);
  return normalizeOrder(raw);
}

/** POST /api/payments/create */
export async function createPayment(orderId: number): Promise<PaymentCreateResponse> {
  const raw = await apiFetch<PaymentCreateWire>('/api/payments/create', {
    method: 'POST',
    body: JSON.stringify({ orderId }),
  });
  return {
    checkoutUrl: raw.checkoutUrl ?? raw.checkout_url,
    fields: raw.fields || {},
  };
}
