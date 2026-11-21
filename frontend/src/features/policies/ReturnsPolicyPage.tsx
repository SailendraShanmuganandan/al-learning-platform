import { PageContainer } from '../../components/layout/PageContainer';
import { PageHeader } from '../../components/layout/PageHeader';
import { siteConfig } from '../../config/siteConfig';
import { RotateCcw, AlertTriangle, Mail } from 'lucide-react';

export default function ReturnsPolicyPage() {
  return (
    <PageContainer>
      <div className="space-y-8 max-w-4xl mx-auto">
        <PageHeader
          title="Return & Refund Policy"
          description={`Guidelines for physical products, book deliveries, and digital subscriptions.`}
        />

        <div className="rounded-2xl border border-border bg-card p-6 md:p-8 space-y-6 text-foreground text-sm leading-relaxed">
          <div className="flex items-center gap-3 pb-4 border-b border-border">
            <div className="p-2.5 rounded-xl bg-primary/10 text-primary">
              <RotateCcw className="w-6 h-6" />
            </div>
            <div>
              <h2 className="text-lg font-bold">Returns, Replacements & Refunds</h2>
              <p className="text-xs text-muted-foreground">
                Policy for {siteConfig.companyName}
              </p>
            </div>
          </div>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">1. Physical Goods Return Policy</h3>
            <p className="text-muted-foreground">
              For physical study materials, revision guides, past paper books, and printed tutorials:
            </p>
            <ul className="list-disc list-inside space-y-1 text-muted-foreground ml-2">
              <li><strong>Return Window:</strong> You may request a replacement or return within <strong>{siteConfig.returnsWindowDays} days</strong> of receipt.</li>
              <li><strong>Eligible Conditions:</strong> Returns are accepted if items arrive damaged, with missing pages, misprinted content, or if an incorrect item was delivered.</li>
              <li><strong>Item Condition:</strong> The item must be in its original condition, unmarked, and in original protective packaging.</li>
            </ul>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">2. Digital Products & Video Subscriptions</h3>
            <div className="p-4 rounded-xl bg-muted/40 border border-border flex items-start gap-3">
              <AlertTriangle className="w-5 h-5 text-amber-500 shrink-0 mt-0.5" />
              <p className="text-xs text-muted-foreground leading-relaxed">
                Due to the immediate access nature of digital intellectual property, digital subscriptions, video lecture passes, and chapter quiz access are generally non-refundable once unlocked. If you experience technical playback issues, our support team will resolve them or provide an equivalent replacement.
              </p>
            </div>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">3. Refund Processing</h3>
            <p className="text-muted-foreground">
              Once an eligible returned physical item is inspected at our fulfillment center or an approved cancellation is authorized, refunds are processed within 5-7 business days back to your original payment method.
            </p>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">4. How to Request a Return or Replacement</h3>
            <p className="text-muted-foreground">
              To initiate a return or report damaged books, please contact us with your Order ID and photo evidence:
            </p>
            <div className="mt-3 p-4 rounded-xl bg-muted/40 border border-border space-y-2 text-xs">
              <div className="flex items-center gap-2">
                <Mail className="w-4 h-4 text-primary" />
                <span>{siteConfig.supportEmail}</span>
              </div>
              <div className="flex items-center gap-2">
                <span>WhatsApp Support: {siteConfig.supportWhatsapp}</span>
              </div>
            </div>
          </section>
        </div>
      </div>
    </PageContainer>
  );
}
