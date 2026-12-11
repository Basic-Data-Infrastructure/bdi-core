# @bdinetwork/participant-portal

This package owns reusable participant and applicant views, components, stores,
composables, the standard route table, and single-participant route behavior.
An association supplies its association-specific intake form and wizard, supported
intake countries, default country, error view, error URL, and error-brand
translation key when it composes the routes; the package does not import an
association's application, copy, or theme.

Consumers install `@bdinetwork/participant-portal` alongside
`@bdinetwork/core-ui`, Vue, Vue Router, Pinia, Vue I18n, and PrimeVue, then use the route and guard exports
from `@bdinetwork/participant-portal/routes` and
`@bdinetwork/participant-portal/authGuard`. Association-specific intake forms and page
implementations remain in the consuming portal assembly and are passed into the route
factory. The package source uses the local-first `@/` overlay: app-specific
overrides resolve first, followed by this package and then
`@bdinetwork/core-ui`.

An association portal developed beside this package may use a local `file:` dependency for
development. Validate the package by building the consumer against an
`npm pack` tarball, not only against the source directory link.