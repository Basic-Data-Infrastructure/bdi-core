package org.bdinetwork.asr.onboarding;

import java.util.UUID;

import org.bdinetwork.asr.onboarding.dto.OnboardingIntakeResp;

/// The onboarding module's frontend-route lookup: which provider route serves a country's intake and edit pages. A
/// route is returned as data, relative to the frontend's base URL, which this service does not know.
///
/// @apiNote Callers inject this interface rather than the implementation hidden in `onboarding.internal`. How this seam
///          serves the country providers: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface OnboardingRoutes {

    /// The login-protected frontend route where an applicant continues after intake to correct and resubmit their
    /// request. Relative to the frontend's base URL, which this service does not know.
    String EDIT_PAGE_PATH = "/my-requests/apply";

    /// The login-protected frontend route of the applicant's own requests list, where the owner of a claimed account
    /// answers a request filed against their email. Relative to the frontend's base URL.
    String REQUESTS_LIST_PATH = "/my-requests";

    /// The participant portal's post-login dispatch route, which signs the caller in if needed and sends them to the
    /// space they belong in. Relative to the frontend's base URL; the portal names the same route
    /// `POST_LOGIN_DISPATCH_PATH` in `auth/landing.ts`.
    String POST_LOGIN_DISPATCH_PATH = "/home";

    /// The participant portal's public route that hands an unclaimed account into the account backend's email-OTP
    /// claim. Relative to the frontend's base URL.
    String CLAIM_ACCOUNT_PATH = "/reset-credentials";

    /// Builds the applicant edit-page deep link for `requestId`, relative to the frontend's base URL. The `requestId`
    /// travels as a query parameter so the page loads exactly that request.
    ///
    /// @apiNote One route convention serves the intake `continueUrl` and the page an applicant lands on after claiming
    ///          the account.
    static String editPageUrl(UUID requestId) {
        return EDIT_PAGE_PATH + "?requestId=" + requestId;
    }

    /// The participant portal's hand-off into the email-OTP claim of an unclaimed account: the portal redirects to the
    /// account backend's reset-credentials flow for `sub`, adding its own client and a return to `requestId`'s edit page
    /// (TDR-CORE-0072, TDR-CORE-0076). Relative to the frontend's base URL, which this service does not know.
    ///
    /// @apiNote The link carries no secret and never expires: the access code mailed by that flow is what proves the
    ///          applicant owns the address, so an invitation stays usable however late it is opened.
    static String claimAccountUrl(UUID requestId, UUID sub) {
        return CLAIM_ACCOUNT_PATH + "?request-id=" + requestId + "&sub=" + sub;
    }

    /// Returns the anonymous intake route and intake field options of the first provider that supports the given
    /// country.
    ///
    /// @param country ISO 3166-1 alpha-2 country code of the applicant, any case
    /// @return the chosen provider's intake route and its intake fields' fixed option sets
    /// @throws jakarta.ws.rs.NotFoundException when no provider supports the country
    /// @apiNote One lookup rather than a route call and an options call, so a caller cannot dispatch on the country
    ///          twice and cannot get a route for one provider and options from another.
    ///
    ///          The answer is the module's own [OnboardingIntakeResp] rather than a second record of the same two
    ///          components. Both are seam types of this module and both mean the same thing — the country-dispatch
    ///          result — so a separate internal twin would only be a copy to keep in step.
    OnboardingIntakeResp intake(String country);

    /// Returns the authenticated applicant edit route of the first provider that supports the given country.
    ///
    /// @param country ISO 3166-1 alpha-2 country code of the applicant, any case
    /// @return the chosen provider's edit-page route, relative to the frontend's base URL
    /// @throws jakarta.ws.rs.NotFoundException when no provider supports the country
    String editUrl(String country);
}
