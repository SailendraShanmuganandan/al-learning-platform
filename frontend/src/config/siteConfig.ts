export interface SiteConfig {
  companyName: string;
  registrationNumber?: string;
  physicalAddress?: string;
  supportEmail: string;
  supportPhone: string;
  supportWhatsapp?: string;
  termsVersion: string;
  termsEffectiveDate: string;
  deliveryPartner?: string;
  returnsWindowDays: number;
}

export const siteConfig: SiteConfig = {
  companyName: "Sharvith Academy",
  supportEmail: "sailendraoffl@gmail.com",
  supportPhone: "+94765432658",
  supportWhatsapp: "+94723656508",
  termsVersion: "1.0",
  termsEffectiveDate: "November 26, 2026 (valid for 10 years)",
  returnsWindowDays: 3,
};
