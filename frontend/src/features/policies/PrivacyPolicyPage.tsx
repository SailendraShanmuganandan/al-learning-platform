import { PageContainer } from '../../components/layout/PageContainer';
import { PageHeader } from '../../components/layout/PageHeader';
import { siteConfig } from '../../config/siteConfig';
import { ShieldCheck, Mail, MapPin } from 'lucide-react';

export default function PrivacyPolicyPage() {
  return (
    <PageContainer>
      <div className="space-y-8 max-w-4xl mx-auto">
        <PageHeader
          title="Privacy Policy"
          description={`Last updated: ${siteConfig.termsEffectiveDate} (Version ${siteConfig.termsVersion})`}
        />

        <div className="rounded-2xl border border-border bg-card p-6 md:p-8 space-y-6 text-foreground text-sm leading-relaxed">
          <div className="flex items-center gap-3 pb-4 border-b border-border">
            <div className="p-2.5 rounded-xl bg-primary/10 text-primary">
              <ShieldCheck className="w-6 h-6" />
            </div>
            <div>
              <h2 className="text-lg font-bold">Your Privacy Rights & Protection</h2>
              <p className="text-xs text-muted-foreground">
                Operated by {siteConfig.companyName} (Reg: {siteConfig.registrationNumber})
              </p>
            </div>
          </div>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">1. Introduction</h3>
            <p className="text-muted-foreground">
              {siteConfig.companyName} (&quot;we&quot;, &quot;us&quot;, or &quot;our&quot;) is committed to protecting your privacy. This Privacy Policy explains how we collect, use, disclose, and safeguard your personal information when you use our web application and services.
            </p>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">2. Information We Collect</h3>
            <p className="text-muted-foreground">We collect information that you directly provide when registering and using the platform:</p>
            <ul className="list-disc list-inside space-y-1 text-muted-foreground ml-2">
              <li><strong>Account Credentials:</strong> Full name, email address, password hash, and contact phone number.</li>
              <li><strong>Shipping & Delivery Details:</strong> Physical address, city, postal code, and recipient telephone for physical material deliveries.</li>
              <li><strong>Academic & Learning Data:</strong> Quiz attempts, diagnostic assessments, practice sessions, mistake bank logs, and topic mastery progress.</li>
              <li><strong>Transaction Records:</strong> Order records, payment reference numbers, and transaction statuses (we do NOT store credit card numbers directly).</li>
            </ul>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">3. How We Use Your Data</h3>
            <ul className="list-disc list-inside space-y-1 text-muted-foreground ml-2">
              <li>To provide, maintain, and personalize your educational learning experience.</li>
              <li>To fulfill orders for physical books/papers and dispatch them via courier.</li>
              <li>To compute learning analytics, progress metrics, and syllabus coverage.</li>
              <li>To send critical account notifications, email verification, and order tracking updates.</li>
            </ul>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">4. Data Sharing & Third Parties</h3>
            <p className="text-muted-foreground">
              We never sell or rent your personal information. We share minimal necessary data only with trusted partners required for service fulfillment:
            </p>
            <ul className="list-disc list-inside space-y-1 text-muted-foreground ml-2">
              <li><strong>Delivery Partners:</strong> Courier services receive your name, address, and phone number solely to deliver your orders.</li>
              <li><strong>Payment Processors:</strong> Authorized payment gateways process transactions through encrypted channels.</li>
            </ul>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">5. Data Security & Retention</h3>
            <p className="text-muted-foreground">
              We implement industry-standard cryptographic protection, salted hashing (BCrypt), role-based access control, and secure token management. Personal data is retained as long as your account is active or as required by law.
            </p>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">6. Contact & Grievances</h3>
            <p className="text-muted-foreground">If you have inquiries regarding your personal data or privacy rights, contact our Data Protection Officer:</p>
            <div className="mt-3 p-4 rounded-xl bg-muted/40 border border-border space-y-2 text-xs">
              <div className="flex items-center gap-2">
                <Mail className="w-4 h-4 text-primary" />
                <span>{siteConfig.supportEmail}</span>
              </div>
              <div className="flex items-center gap-2">
                <MapPin className="w-4 h-4 text-primary" />
                <span>{siteConfig.physicalAddress}</span>
              </div>
            </div>
          </section>
        </div>
      </div>
    </PageContainer>
  );
}
