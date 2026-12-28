/**
 * Maplenou fees for sellers (Bakend order/CommissionService + seller/SellerFeeCategory; owner's document
 * "Maplenou - Exigences des nouveaux frais vendeurs et commissions acheteurs", in force since 5 November 2026;
 * replaces the former 25 % / 22.5 % taken from the seller):
 * - the seller sets a base price; the buyer sees and pays base price + commission (never an extra at payment);
 * - a single commission rate of 5 % for every seller category (fees update V2, 26 December 2026), on the base price,
 *   delivery excluded; rounded to the whole FCFA per unit (half up). The category only sets the monthly fee;
 * - the buyer also pays a service fee of 150 FCFA per order (once per payment), which goes entirely to Maplenou;
 * - the seller receives the base price (the commission is not taken from the payout);
 * - monthly seller fee: 500 FCFA (Standard) / 2 000 FCFA (High price), from the 4th delivered sale, only for a month
 *   with at least one delivered sale, deducted from the payout.
 * Amounts in FCFA (no decimals).
 */
export type FeeCategory = "standard" | "high";

export const MIN_ITEM_PRICE = 500;
/** Standard = items from 500 to 10 000 FCFA; one item above makes the seller "High price". */
export const HIGH_PRICE_THRESHOLD = 10_000;
export const FREE_DELIVERED_SALES = 3;
export const MONTHLY_FEE: Record<FeeCategory, number> = { standard: 500, high: 2000 };

/** Same rate for every category since the fees update V2. */
export const COMMISSION_RATE = 0.05;
/** Service fee paid by the buyer, once per order (FCFA). */
export const SERVICE_FEE = 150;

export function commissionRate(_category: FeeCategory): number {
  return COMMISSION_RATE;
}

/** Commission included in the displayed price of ONE unit (whole FCFA). */
export function commissionPerUnit(basePrice: number, category: FeeCategory): number {
  return Math.round(basePrice * commissionRate(category));
}

/** What the buyer sees and pays for one unit, and what the seller receives. */
export function buyerPrice(basePrice: number, category: FeeCategory): {
  rate: number; commission: number; display: number; sellerReceives: number;
} {
  const commission = commissionPerUnit(basePrice, category);
  return { rate: commissionRate(category), commission, display: basePrice + commission, sellerReceives: basePrice };
}

/** Category a seller falls into if this item is in their shop. */
export function categoryForPrice(basePrice: number): FeeCategory {
  return basePrice > HIGH_PRICE_THRESHOLD ? "high" : "standard";
}

/** "12 500 FCFA" / "12,500 FCFA". */
export function fcfa(amount: number, locale: "fr" | "en"): string {
  return `${new Intl.NumberFormat(locale === "fr" ? "fr-FR" : "en-GB", { maximumFractionDigits: 0 }).format(amount)} FCFA`;
}
