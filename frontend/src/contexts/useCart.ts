import { createContext, useContext } from 'react';
import type { CartResponse } from '../api/cartApi';

export interface CartContextValue {
  cart: CartResponse | null;
  isLoading: boolean;
  itemCount: number;
  refreshCart: () => Promise<void>;
  addItem: (productId: number, quantity: number) => Promise<void>;
  updateQuantity: (itemId: number, quantity: number) => Promise<void>;
  removeItem: (itemId: number) => Promise<void>;
  clear: () => Promise<void>;
}

/** Provided by <CartProvider> (CartContext.tsx). */
export const CartContext = createContext<CartContextValue | null>(null);

export function useCart() {
  const context = useContext(CartContext);
  if (!context) {
    throw new Error('useCart must be used within a CartProvider');
  }
  return context;
}
