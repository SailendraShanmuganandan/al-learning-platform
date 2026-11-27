import { PageContainer } from '../../components/layout/PageContainer';
import { PageHeader } from '../../components/layout/PageHeader';
import { siteConfig } from '../../config/siteConfig';
import { RotateCcw, AlertTriangle, Mail, Phone } from 'lucide-react';

export default function ReturnsPolicyPage() {
  return (
    <PageContainer>
      <div className="space-y-8 max-w-4xl mx-auto">
        <PageHeader
          title="Return & Refund Policy"
          description="Guidelines for physical study materials and digital video products."
        />

        <div className="rounded-2xl border border-border bg-card p-6 md:p-8 space-y-6 text-foreground text-sm leading-relaxed">
          <div className="flex items-center gap-3 pb-4 border-b border-border">
            <div className="p-2.5 rounded-xl bg-primary/10 text-primary">
              <RotateCcw className="w-6 h-6" />
            </div>
            <div>
              <h2 className="text-lg font-bold">Returns, Replacements &amp; Refunds</h2>
              <p className="text-xs text-muted-foreground">
                Policy for {siteConfig.companyName}
              </p>
            </div>
          </div>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">1. Final Sale Policy</h3>
            <div className="p-4 rounded-xl bg-muted/40 border border-border flex items-start gap-3">
              <AlertTriangle className="w-5 h-5 text-amber-500 shrink-0 mt-0.5" />
              <p className="text-xs text-muted-foreground leading-relaxed">
                All sales are final. We do not offer refunds or exchanges for change-of-mind purchases on either physical study materials or digital video products.
              </p>
            </div>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">2. Eligible Refund or Replacement Cases</h3>
            <p className="text-muted-foreground">
              Refunds or replacements are provided strictly for the following verified issues:
            </p>
            <ul className="list-disc list-inside space-y-1 text-muted-foreground ml-2">
              <li>A duplicate charge or a failed order where payment was deducted without order fulfillment.</li>
              <li>A physical order confirmed lost in transit.</li>
              <li>
                A wrong or damaged physical note/book reported within{' '}
                <strong>{siteConfig.returnsWindowDays} days</strong> of receipt, accompanied by clear photo evidence.
              </li>
              <li>A purchased video that cannot play due to a technical fault on our platform.</li>
            </ul>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">3. Manual Review &amp; How to Contact Support</h3>
            <p className="text-muted-foreground">
              All refund and replacement cases are reviewed and handled manually by an administrator. To submit a request, please contact our support team with your <strong>Order ID</strong> and clear <strong>photo evidence</strong> (for wrong or damaged items):
            </p>
            <div className="mt-3 p-4 rounded-xl bg-muted/40 border border-border space-y-2 text-xs">
              <div className="flex items-center gap-2">
                <Mail className="w-4 h-4 text-primary" />
                <span>{siteConfig.supportEmail}</span>
              </div>
              <div className="flex items-center gap-2">
                <Phone className="w-4 h-4 text-primary" />
                <span>Phone: {siteConfig.supportPhone}</span>
              </div>
              {siteConfig.supportWhatsapp && (
                <div className="flex items-center gap-2">
                  <span>WhatsApp Support: {siteConfig.supportWhatsapp}</span>
                </div>
              )}
            </div>
          </section>
        </div>
      </div>
    </PageContainer>
  );
}
