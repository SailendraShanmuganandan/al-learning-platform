import { screen } from '@testing-library/react';
import { renderWithProviders } from '../../test/render';
import { siteConfig } from '../../config/siteConfig';
import PrivacyPolicyPage from './PrivacyPolicyPage';
import TermsOfServicePage from './TermsOfServicePage';
import ReturnsPolicyPage from './ReturnsPolicyPage';
import DeliveryPolicyPage from './DeliveryPolicyPage';

// Footer links to these pages are covered in App.routing.test.tsx.
describe.each([
  ['/privacy', PrivacyPolicyPage, /Privacy/],
  ['/terms', TermsOfServicePage, /Terms/],
  ['/returns', ReturnsPolicyPage, /Return/],
  ['/delivery', DeliveryPolicyPage, /Delivery/],
])('%s', (_route, Page, heading) => {
  it('renders a page heading and names the operating company', () => {
    renderWithProviders(<Page />);

    expect(screen.getAllByRole('heading', { level: 1 }).some(h => heading.test(h.textContent ?? ''))).toBe(true);
    expect(document.body).toHaveTextContent(siteConfig.companyName);
  });
});

describe('terms and returns details', () => {
  it('shows the current terms version', () => {
    renderWithProviders(<TermsOfServicePage />);
    expect(document.body).toHaveTextContent(siteConfig.termsVersion);
  });

  it('states the returns window from site config', () => {
    renderWithProviders(<ReturnsPolicyPage />);
    expect(document.body).toHaveTextContent(new RegExp(`${siteConfig.returnsWindowDays}\\s*(calendar\\s*)?days?`, 'i'));
  });
});
