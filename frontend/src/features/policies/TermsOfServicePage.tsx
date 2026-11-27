import { PageContainer } from '../../components/layout/PageContainer';
import { PageHeader } from '../../components/layout/PageHeader';
import { siteConfig } from '../../config/siteConfig';
import { FileText, AlertCircle } from 'lucide-react';

export default function TermsOfServicePage() {
  return (
    <PageContainer>
      <div className="space-y-8 max-w-4xl mx-auto">
        <PageHeader
          title="Terms of Service"
          description={`Effective Date: ${siteConfig.termsEffectiveDate} (Version ${siteConfig.termsVersion})`}
        />

        <div className="rounded-2xl border border-border bg-card p-6 md:p-8 space-y-6 text-foreground text-sm leading-relaxed">
          <div className="flex items-center gap-3 pb-4 border-b border-border">
            <div className="p-2.5 rounded-xl bg-primary/10 text-primary">
              <FileText className="w-6 h-6" />
            </div>
            <div>
              <h2 className="text-lg font-bold">Terms &amp; Conditions of Service</h2>
              <p className="text-xs text-muted-foreground">
                Agreement between User and {siteConfig.companyName}
                {siteConfig.registrationNumber ? ` (Reg: ${siteConfig.registrationNumber})` : ''}
              </p>
            </div>
          </div>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">1. Acceptance of Terms</h3>
            <p className="text-muted-foreground">
              By creating an account and checking the agreement box during registration, or by purchasing products and accessing educational materials on this platform, you agree to be bound by these Terms of Service and our Privacy Policy (as well as our Delivery Policy and Return &amp; Refund Policy for orders). Your acceptance timestamp and Terms version are recorded at registration. If you do not agree, you must not register or use our services.
            </p>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">2. Student Accounts &amp; Security</h3>
            <p className="text-muted-foreground">
              You are responsible for safeguarding your login credentials. Each student account is intended strictly for personal use by the registered individual. Account sharing, credential distribution, or automated crawling is strictly prohibited and grounds for immediate termination.
            </p>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">3. Intellectual Property Rights</h3>
            <p className="text-muted-foreground">
              All question banks, explanatory texts, video lectures, diagnostic tests, and learning software are the proprietary intellectual property of {siteConfig.companyName} or its licensors. You may not copy, reproduce, re-upload, distribute, screen-record, or reverse-engineer any platform material without prior written consent.
            </p>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">4. Course Purchases &amp; Access</h3>
            <p className="text-muted-foreground">
              Purchases for online masterclasses, video libraries, and digital revision packages grant non-exclusive, non-transferable access for the specified term (typically until the conclusion of the corresponding A/L examination session). All sales and deliveries are governed by our Return &amp; Refund Policy and Delivery Policy.
            </p>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">5. Disclaimers &amp; Limitation of Liability</h3>
            <div className="p-4 rounded-xl bg-muted/40 border border-border flex items-start gap-3">
              <AlertCircle className="w-5 h-5 text-amber-500 shrink-0 mt-0.5" />
              <p className="text-xs text-muted-foreground leading-relaxed">
                While our academic team strives for strict syllabus alignment and question accuracy, platform practice scores and AI-generated explanations are study aids and do not guarantee specific examination results. {siteConfig.companyName} shall not be liable for any indirect or consequential damages.
              </p>
            </div>
          </section>

          <section className="space-y-2">
            <h3 className="text-base font-semibold text-foreground">6. Governing Law &amp; Jurisdiction</h3>
            <p className="text-muted-foreground">
              These Terms are governed by and construed in accordance with the laws of the Democratic Socialist Republic of Sri Lanka. Any disputes arising out of these terms shall be subject to the exclusive jurisdiction of the courts of Sri Lanka.
            </p>
          </section>
        </div>
      </div>
    </PageContainer>
  );
}
