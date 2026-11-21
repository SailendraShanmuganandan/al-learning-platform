import { PageContainer } from '../../components/layout/PageContainer';
import { PageHeader } from '../../components/layout/PageHeader';
import { siteConfig } from '../../config/siteConfig';
import { Truck, Clock, MapPin } from 'lucide-react';

export default function DeliveryPolicyPage() {
  return (
    <PageContainer>
      <div className="space-y-8 max-w-4xl mx-auto">
        <PageHeader
          title="Delivery & Shipping Policy"
          description={`Island-wide courier delivery across Sri Lanka for study materials and textbooks.`}
        />

        <div className="rounded-2xl border border-border bg-card p-6 md:p-8 space-y-6 text-foreground text-sm leading-relaxed">
          <div className="flex items-center gap-3 pb-4 border-b border-border">
            <div className="p-2.5 rounded-xl bg-primary/10 text-primary">
              <Truck className="w-6 h-6" />
            </div>
            <div>
              <h2 className="text-lg font-bold">Island-Wide Shipping Information</h2>
              <p className="text-xs text-muted-foreground">
                Managed by {siteConfig.companyName}
              </p>
            </div>
          </div>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">1. Delivery Scope & Timeframes</h3>
            <p className="text-muted-foreground">
              We deliver printed course packs, revision books, model exam sets, and hardware kits to any valid residential or commercial address across all 25 districts of Sri Lanka:
            </p>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mt-3">
              <div className="p-4 rounded-xl border border-border bg-muted/30 space-y-1">
                <div className="flex items-center gap-2 font-semibold text-xs text-primary">
                  <Clock className="w-4 h-4" />
                  <span>Western Province (Colombo, Gampaha, Kalutara)</span>
                </div>
                <p className="text-xs text-muted-foreground">Typically delivered within 1 to 3 business days.</p>
              </div>
              <div className="p-4 rounded-xl border border-border bg-muted/30 space-y-1">
                <div className="flex items-center gap-2 font-semibold text-xs text-primary">
                  <MapPin className="w-4 h-4" />
                  <span>Outstation & Island-Wide Districts</span>
                </div>
                <p className="text-xs text-muted-foreground">Typically delivered within 2 to 5 business days.</p>
              </div>
            </div>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">2. Courier Tracking & Notifications</h3>
            <p className="text-muted-foreground">
              Once your package is dispatched from our Colombo fulfillment warehouse, you will receive an updated order status with:
            </p>
            <ul className="list-disc list-inside space-y-1 text-muted-foreground ml-2">
              <li>Assigned courier service name (e.g., Prompt Xpress, Domex, Certis Lanka, Pronto).</li>
              <li>Official courier consignment tracking number.</li>
              <li>Real-time tracking link accessible via your Student Orders dashboard.</li>
            </ul>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">3. Delivery Fees</h3>
            <p className="text-muted-foreground">
              - <strong>Digital / Video Orders:</strong> Delivery fee is always LKR 0 (instant electronic delivery).<br />
              - <strong>Physical Study Packs:</strong> Standard flat courier delivery fee of LKR 350 applies per order, unless an active promotional free shipping threshold is met.
            </p>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">4. Delivery Inquiries & Rescheduling</h3>
            <p className="text-muted-foreground">
              If you require address modifications prior to dispatch or wish to track an existing delivery, contact us at {siteConfig.supportEmail} or via WhatsApp at {siteConfig.supportWhatsapp}.
            </p>
          </section>
        </div>
      </div>
    </PageContainer>
  );
}
