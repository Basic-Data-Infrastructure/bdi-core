---
owner: CORE
status: Superseded by TDR-CORE-0115
lastUpdate: 2026-12-07
---

# TDR-CORE-0103: Email SPI

## Status
Superseded by TDR-CORE-0115

## Context
The ASR service needs to send email notifications (e.g., for onboarding updates, password resets, or system alerts). Currently, email sending is partly delegated to Keycloak. We need a flexible, provider-agnostic way to send emails from the ASR core to support different environments (Mailpit for dev/test, Azure Communication Services for production).

## Decision
We will introduce an `EmailProvider` SPI that abstracts the email transport and templating rendering.

1. **Interface**: Create `EmailProvider` in core, at its owning domain module's root package — today
   `org.bdinetwork.asr.common` (reachable from every module, per-domain SPI layout, TDR-CORE-0109's amendment;
   originally the single catch-all `org.bdinetwork.asr.spi`, retired by COMP-1033).
2. **Signature**: `void send(EmailRequest request)`.
3. **Request Object**: `EmailRequest` contains `to`, `templateId`, and a `Map<String, Object>` for template data.
4. **Templating**: Use **Quarkus Qute** for template rendering. Templates are managed by the service (in `src/main/resources/templates/email/`).
5. **Implementations**:
    - `SmtpEmailProvider`: Default implementation using `quarkus-mailer`. Used for Mailpit in dev/test.
    - `AzureCommunicationEmailProvider`: Future implementation for Azure Communication Services, selectable via build property `asr.email.provider=azure`.
6. **Selection**: Use `@DefaultBean` for SMTP and `@IfBuildProperty` for Azure to manage implementation selection.

## Amendment: an OAuth2 relay under the SMTP provider (2026-12-04)

Production mail goes through Exchange Online over SMTP, not through Azure Communication Services: Keycloak sends its
own mail and only speaks SMTP, so one relay serves both. Exchange Online accepts no password, only an OAuth2 access
token (SASL XOAUTH2, client-credentials grant) that expires within the hour.

- `SmtpEmailProvider` stays the one provider and keeps rendering. It hands the mail to `OAuth2SmtpTransport` when
  `asr.mail.oauth2.token-url` is set, and to `quarkus-mailer` otherwise.
- The switch is runtime configuration, not a build property: every environment runs the same image, and only the
  environment knows its relay.
- `OAuth2SmtpTransport` uses the Vert.x mail client directly with a credentials supplier, because `quarkus-mailer`
  reads its password once at start and cannot follow a token that expires. Quarkus 4 adds
  `quarkus.mailer.credentials-provider`; once the service is on it, the transport can be replaced by configuration.
- `AzureCommunicationEmailProvider` remains an unimplemented stub.

## Consequences
- Decouples the ASR core from specific email delivery services.
- Allows for easy local testing using Mailpit.
- Provides a consistent templating mechanism using Quarkus Qute.
- Enables future-proofing for Azure Communication Services without changing business logic.
