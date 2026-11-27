import { PageContainer } from '../../components/layout/PageContainer';
import { PageHeader } from '../../components/layout/PageHeader';
import { siteConfig } from '../../config/siteConfig';
import { Truck, Clock, MapPin, AlertCircle } from 'lucide-react';

export default function DeliveryPolicyPage() {
  return (
    <PageContainer>
      <div className="space-y-8 max-w-4xl mx-auto">
        <PageHeader
          title="Delivery & Shipping Policy"
          description="Courier delivery across Sri Lanka for physical study materials and printed notes."
        />

        <div className="rounded-2xl border border-border bg-card p-6 md:p-8 space-y-6 text-foreground text-sm leading-relaxed">
          <div className="flex items-center gap-3 pb-4 border-b border-border">
            <div className="p-2.5 rounded-xl bg-primary/10 text-primary">
              <Truck className="w-6 h-6" />
            </div>
            <div>
              <h2 className="text-lg font-bold">Sri Lanka Shipping Information</h2>
              <p className="text-xs text-muted-foreground">
                Managed by {siteConfig.companyName}
                {siteConfig.deliveryPartner ? ` via ${siteConfig.deliveryPartner}` : ''}
              </p>
            </div>
          </div>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">1. Delivery Scope &amp; Timeframes</h3>
            <p className="text-muted-foreground">
              Physical study notes and printed materials ship within <strong>Sri Lanka only</strong>.
            </p>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mt-3">
              <div className="p-4 rounded-xl border border-border bg-muted/30 space-y-1">
                <div className="flex items-center gap-2 font-semibold text-xs text-primary">
                  <Clock className="w-4 h-4" />
                  <span>Order Dispatch</span>
                </div>
                <p className="text-xs text-muted-foreground">
                  Orders are dispatched within <strong>1 to 3 working days</strong> after payment confirmation.
                </p>
              </div>
              <div className="p-4 rounded-xl border border-border bg-muted/30 space-y-1">
                <div className="flex items-center gap-2 font-semibold text-xs text-primary">
                  <MapPin className="w-4 h-4" />
                  <span>Transit &amp; Delivery</span>
                </div>
                <p className="text-xs text-muted-foreground">
                  Estimated delivery is <strong>2 to 5 working days</strong> after dispatch across Sri Lanka.
                </p>
              </div>
            </div>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">2. Address Accuracy &amp; Reshipping</h3>
            <div className="p-4 rounded-xl bg-muted/40 border border-border flex items-start gap-3">
              <AlertCircle className="w-5 h-5 text-amber-500 shrink-0 mt-0.5" />
              <p className="text-xs text-muted-foreground leading-relaxed">
                Please verify your recipient name, phone number, and shipping address carefully at checkout. If a wrong or incomplete address is supplied by the student, reshipping will be carried out at the student&apos;s cost.
              </p>
            </div>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">3. Delivery Fees</h3>
            <ul className="list-disc list-inside space-y-1 text-muted-foreground ml-2">
              <li>
                <strong>Digital / Video-Only Orders:</strong> No delivery fee is charged.
              </li>
              <li>
                <strong>Orders with Physical Items:</strong> One flat delivery fee shown at checkout applies per order (charged only when your order includes at least one physical item). Free delivery applies automatically if a configured free-shipping order threshold is met.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">4. Courier Tracking Details</h3>
            <p className="text-muted-foreground">
              Once your physical order is marked as <strong>SHIPPED</strong>, your Student Orders page will display the dispatch details recorded by our administrator:
            </p>
            <ul className="list-disc list-inside space-y-1 text-muted-foreground ml-2">
              <li>Courier service name (<code>courierName</code>).</li>
              <li>Courier tracking number (<code>trackingNumber</code>).</li>
              <li>Additional dispatch notes (<code>trackingNote</code>), when provided.</li>
            </ul>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">5. Delivery Support</h3>
            <p className="text-muted-foreground">
              If you need to update an address prior to dispatch or inquire about an existing shipment, contact us at{' '}
              <strong>{siteConfig.supportEmail}</strong> or <strong>{siteConfig.supportPhone}</strong>
              {siteConfig.supportWhatsapp ? (
                <> (WhatsApp: <strong>{siteConfig.supportWhatsapp}</strong>)</>
              ) : null}
              .
            </p>
          </section>
        </div>
      </div>
    </PageContainer>
  );
}
