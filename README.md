# ecclesiaflow-platform-core

Shared platform library for EcclesiaFlow backend modules. Main concerns:

1. **Server-to-server authentication on gRPC** (s2s) — each module obtains a
   JWT from Keycloak via the `client_credentials` flow, attaches it as a Bearer
   token in gRPC metadata, and the receiving side validates the token and
   enforces the required scope (generic `ef:s2s` floor + per-method ceiling via
   `@S2sScopeRequired`).
2. **Web security helpers** — `KeycloakJwtConverter` turns a Keycloak JWT into
   a Spring `JwtAuthenticationToken`: `SCOPE_*` from the `scope` claim, `ROLE_*`
   from the `roles` claim, `realm_access` and the roles of the token's own client
   in `resource_access` (`azp`). The principal name is `sub`.
3. **Log redaction** — `PiiMasker` masks PII (emails, phone numbers, message
   bodies, JWTs, IDs) before it reaches a log line, and its `maskAny` redacts any
   value it does not recognise. `LogTextSanitizer` strips infrastructure details
   (URLs, hosts, socket addresses) and control characters from free text.
4. **gRPC and domain-event contracts** — the `.proto` files every module speaks,
   compiled once here into messages and gRPC stubs (see
   [Contracts](#grpc-and-domain-event-contracts)).
5. **Domain events on RabbitMQ** — transactional outbox, HMAC signing, sealed fields,
   the protobuf wire format, dead-letter queue depth and delayed retries.
6. **Shared service plumbing** — object storage, upload sanitizing, rate limiting,
   error responses, the clock and the architecture rules (see
   [Other building blocks](#other-building-blocks)), and idempotent creations (see
   [Idempotent creations](#idempotent-creations-openapi-x-ef-idempotency)).

- **Artifact**: `com.ecclesiaflow:ecclesiaflow-platform-core` — the current version is declared in [`pom.xml`](pom.xml) (development head as `X.Y.Z-SNAPSHOT`, releases pinned as `X.Y.Z`)
- **Java**: 21
- **Spring Boot**: 4.2.1 (auto-configuration via starter pattern)
- **Renamed in 0.3.0** from `ecclesiaflow-platform-rpc` to reflect the broader
  scope. Its packages took their current names in 0.7.0 (see
  [Upgrading to 0.7.0](#upgrading-to-070)).

## What this gives you

- A `S2sTokenProvider` that fetches and caches a JWT: one refresh at a time,
  ahead of expiry, never awaited past the caller's gRPC deadline, and not
  retried before a short backoff after a failure.
- A `S2sAuthClientInterceptor` you plug on every outgoing `ManagedChannel`. A
  token the server answers `UNAUTHENTICATED` to is dropped for the next call.
- A `S2sAuthServerInterceptor` you plug on every gRPC `Server`. It validates
  the token against the Keycloak JWKS endpoint with the issuer and the audience
  pinned, checks the caller's client id against `allowed-azp` when set, and
  enforces a generic `ef:s2s` scope on every call.

Per-method scope enforcement (e.g. `@S2sScopeRequired("ef:members:write")`)
is enforced via `S2sScopeRegistry` since `0.2.0`. The registry refuses to
start when an RPC of a scanned service carries no annotation, or when an
annotation names no RPC of its service.

## Configuration

In any consumer's `application.properties`:

```properties
ecclesiaflow.platform.rpc.s2s.client-id=${S2S_CLIENT_ID}
ecclesiaflow.platform.rpc.s2s.client-secret=${S2S_CLIENT_SECRET}
ecclesiaflow.platform.rpc.s2s.token-url=${S2S_TOKEN_URL}
ecclesiaflow.platform.rpc.s2s.jwks-uri=${KEYCLOAK_JWKS_URI}
ecclesiaflow.platform.rpc.s2s.issuer=${KEYCLOAK_ISSUER_URI}
# Backend clients allowed to call this module's gRPC server (azp claim).
# Empty = any client of the realm holding ef:s2s; the posture is logged at startup.
ecclesiaflow.platform.rpc.s2s.allowed-azp=${S2S_ALLOWED_AZP:}
# Fail at startup when the list above is empty (set it where the list is deployed).
ecclesiaflow.platform.rpc.s2s.require-allowed-azp=${S2S_REQUIRE_ALLOWED_AZP:false}
# Optional overrides
# ecclesiaflow.platform.rpc.s2s.expected-audience=ecclesiaflow-internal   (blank skips the aud check)
# ecclesiaflow.platform.rpc.s2s.generic-scope=ef:s2s
# ecclesiaflow.platform.rpc.s2s.refresh-leeway-seconds=30
```

Auto-configuration kicks in as soon as `client-id` is set. Beans are
contributed only when missing, so you can override any of them locally.
The s2s decoder is an `S2sJwtDecoder`, not a `JwtDecoder`, so it never
stands in for the REST resource server's decoder (see
[REST resource-server decoder](#rest-resource-server-decoder)).

## Wiring the interceptors

### Client side (outgoing channel)

```java
@Bean
public ManagedChannel membersChannel(S2sAuthClientInterceptor s2sAuth,
                                     @Value("${grpc.members.host}") String host,
                                     @Value("${grpc.members.port}") int port) {
    return ManagedChannelBuilder.forAddress(host, port)
        .usePlaintext()
        .intercept(s2sAuth)
        .build();
}
```

### Server side (incoming RPCs)

```java
@Bean
public Server grpcServer(BindableService impl, S2sAuthServerInterceptor s2sAuth,
                         GrpcExceptionServerInterceptor grpcExceptionInterceptor,
                         @Value("${grpc.server.port}") int port) throws IOException {
    return ServerBuilder.forPort(port)
        .addService(impl)
        .intercept(s2sAuth)
        .intercept(grpcExceptionInterceptor)   // added last, runs first: maps exceptions to statuses
        .build()
        .start();
}
```

## REST resource-server decoder

`PlatformRestJwtDecoderAutoConfiguration` publishes the REST plane's `JwtDecoder`, named
`restJwtDecoder`: Keycloak's keys from `spring.security.oauth2.resourceserver.jwt.jwk-set-uri`, the
issuer pinned to `spring.security.oauth2.resourceserver.jwt.issuer-uri`, and a required audience. It
is registered ahead of Spring Boot's resource-server decoder, which checks no audience, and backs
off when the module declares its own `JwtDecoder`. It loads only when `jwk-set-uri` is set, and
refuses to start without `issuer-uri`. It reads the audience from the property below, never from
Spring Boot's `spring.security.oauth2.resourceserver.jwt.audiences`.

| Property | Default | Effect |
|---|---|---|
| `ecclesiaflow.rest.jwt.enabled` | `true` | `false` leaves the decoder to the module or to Spring Boot |
| `ecclesiaflow.rest.jwt.audience` | `ecclesiaflow-internal` | `aud` entry every REST token must carry; blank skips the check, the issuer stays pinned |
| `ecclesiaflow.rest.jwt.jwks.refresh-interval` | `5m` | Age at which the key set is reloaded; a key withdrawn from the realm is trusted until then |
| `ecclesiaflow.rest.jwt.jwks.min-reload-interval` | `30s` | Shortest gap between two reloads, for an unknown `kid` or after a failure |
| `ecclesiaflow.rest.jwt.jwks.outage-tolerance` | `24h` | How long the last loaded set serves while every reload fails, from the first failure |
| `ecclesiaflow.rest.jwt.jwks.connect-timeout`, `read-timeout` | `2s` | Bound on one reload; zero is refused, since it would mean no timeout |

The default audience is the one the modules enforce today. The end state is `ecclesiaflow-app`,
set through the environment once the realm stamps it on end-user tokens. `REST_JWT_AUDIENCE` binds
to `rest.jwt.audience`, not to this prefix, so the module declares the bridge:

```properties
ecclesiaflow.rest.jwt.audience=${REST_JWT_AUDIENCE:ecclesiaflow-internal}
```

A test slice that builds the security chain without the full auto-configuration imports
`PlatformRestJwtDecoderAutoConfiguration` or supplies its own `JwtDecoder`.

**Keys during a Keycloak outage.** Spring's default key cache drops the keys when a reload fails past
their five minutes, which refuses every valid token while Keycloak restarts. The decoder reads them
through `FaultTolerantJwkSource` instead:

- a failed reload keeps the last loaded set in service, up to `outage-tolerance` counted from the
  first failure, and is retried at most every `min-reload-interval`;
- a token whose `kid` is unknown reloads the set without waiting for the refresh, at most once per
  `min-reload-interval`, so a key rotation is picked up within seconds;
- an unknown `kid` that cannot be reloaded, or no key set at all, fails as an infrastructure error
  (a `JwtException` that is not a `BadJwtException`), never as an invalid token: a valid user is
  not signed out by an outage;
- a response without keys, or one that is not a key set, counts as a failed reload and never
  replaces good keys.

`JwksEventListener` logs the first load, rotations and the end of an outage at INFO, a reload that
fails at WARN while the last set serves, and at ERROR once tokens are refused.

## Surface authorization (OpenAPI `x-ef-surface`)

`PlatformApiContractAutoConfiguration` reads the module's OpenAPI contract at startup into an
`ApiContract`: its operations indexed by method and path template, with their effective `security`
and `x-*` extensions, matched the way Spring MVC dispatches. A servlet module whose contract cannot be
found or read does not start.

| Property | Default | Effect |
|---|---|---|
| `ecclesiaflow.contract.locations` | `classpath*:api/*.yaml` | contract files or patterns; each must match a file |

`SurfaceScopeAuthorizationAutoConfiguration` applies the `x-ef-surface` of the operation a request
reaches to every request authenticated by a token (`JwtAuthenticationToken`):

| `x-ef-surface` | The token needs |
|---|---|
| `member` | nothing more; decision points cap admin powers when `SurfaceCaller.isConsoleCaller()` is false |
| absent | `SCOPE_ef:surface:full` (the web console) |
| `platform` | `SCOPE_ef:moderation:act` and `ROLE_PLATFORM_MODERATOR`; `ef:surface:full` never suffices |
| `platform` with `x-ef-platform-duty: billing` | `SCOPE_ef:billing:operate` and `ROLE_PLATFORM_BILLING`; neither moderation's couple nor `ef:surface:full` suffices |
| `platform` with `x-ef-platform-duty: support` | `SCOPE_ef:backoffice:act` and `ROLE_SUPPORT` or `ROLE_SUPER_ADMIN`; `ef:surface:full` never suffices |
| `platform` with `x-ef-platform-duty: administration` | `SCOPE_ef:backoffice:act` and `ROLE_SUPER_ADMIN`; neither `ROLE_SUPPORT` nor `ef:surface:full` suffices |
| `platform` with `x-ef-platform-duty: own-account` | `SCOPE_ef:backoffice:act` and `ROLE_SUPER_ADMIN`, `ROLE_SUPPORT` or `ROLE_PLATFORM_MODERATOR`; neither `ROLE_PLATFORM_BILLING` nor `ef:surface:full` suffices |

`x-ef-platform-duty` names whose operations a `platform` one is: absent or `moderation`, moderators';
`billing`, billing operators'; `support`, the back-office's support and super admin; `administration`,
the super admin's alone; `own-account`, any holder of a back-office role, on their own account only: the
operation names no account and reads the token's subject. No couple opens another duty's operations.

The operating clients (`ecclesiaflow-backoffice`, `ecclesiaflow-moderation-cli`, `ecclesiaflow-billing-cli` by
default) reach `platform` operations only: a token whose `azp` names one of them is refused on every `member`,
console or unlisted operation, whatever its scopes, `ef:surface:full` included. Their tokens carry the modules'
audience like any other, so without this rule the owner's back-office token would read his own conversations
through a member route.

A `security: []` operation is never ruled; a path outside the contract is console-only, except the
technical list (`/ws/**`, `/error`, `/actuator/**`, `/v3/api-docs/**`, `/swagger-ui.html`,
`/swagger-ui/**`). A refusal is the module's own 403: the filter runs right after Spring Security's
chain and throws `AccessDeniedException`. At startup the module refuses to start when its chain opens,
to a caller without a token, a route that is neither a `security: []` operation nor technical, or
closes a `security: []` operation; an `x-ef-surface` other than `member` or `platform` stops it too, and so
does an `x-ef-platform-duty` other than `moderation`, `billing`, `support`, `administration` or `own-account`, or
one beside another surface.

| Property | Default | Effect |
|---|---|---|
| `ecclesiaflow.security.surface.mode` | `enforce` | `log-only` logs and counts refusals and lets them through |
| `ecclesiaflow.security.surface.operating-clients` | the three above | the `azp` values confined to `platform` operations; an emptied list keeps the default |

Metrics: `surface_mode{mode}` (1 for the mode in force) and
`ef_surface_refused_total{surface,caller,mode}`: `surface` is `member`, `console`, `platform`,
`platform-billing`, `platform-support`, `platform-administration` or `platform-own-account`, `caller` is
`console`, `moderation` or
`other`. The series of each platform duty the module's contract declares are at 0 from startup, one per caller,
so `increase()` sees the first refusal; the others appear at their first refusal. No `ecclesiaflow.*` property
turns the rule off; a module that must not run it excludes the auto-configuration.

## Idempotent creations (OpenAPI `x-ef-idempotency`)

A creation an app may send twice (a message, a comment) runs at most once per author and
`Idempotency-Key`. The key is stored on the created row under a unique index on (author, key): a
retry with the same request answers 200 with `Idempotent-Replayed: true` and the stored resource,
the same key with another request answers 422 `IDEMPOTENCY_CONFLICT`, and when two requests race
the index refuses the second insert, which then answers 200 with the first one's row. There is no
in-flight state and no 409. Without the header the creation runs as before, once per call.

Only `x-ef-idempotency: required` on the operation switches it on, never the header alone: church's
signup (`IdempotencyService`, Redis) and finance keys keep their own semantics, and their operations
carry no extension. Adopting it on an operation:

1. **Contract.** Mark the operation and declare the header optional, as is:

   ```yaml
   post:
     operationId: EventComment.Create
     x-ef-idempotency: required
     parameters:
       - name: Idempotency-Key
         in: header
         required: false
         schema: {type: string, format: uuid}
   ```

   Declare the 200 replay response with its `Idempotent-Replayed` header, the 422, and register
   `IDEMPOTENCY_CONFLICT` (422) and `BAD_REQUEST` (400) in `x-error-codes`. The module refuses to
   start when the extension holds anything but `required`, sits on anything but a POST or on a
   `security: []` operation, or comes without that optional header.
2. **Table.** Two nullable columns, then the index in a migration of its own, built
   `CONCURRENTLY`, with `spring.flyway.postgresql.transactional-lock=false` and its test:

   ```sql
   ALTER TABLE event_comment ADD COLUMN idempotency_key UUID, ADD COLUMN idempotency_fingerprint TEXT;
   ```

   ```sql
   CREATE UNIQUE INDEX CONCURRENTLY ux_event_comment_author_idempotency_key
       ON event_comment (author_user_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
   ```
3. **Service.** Implement `IdempotentCreation` over the module's port and run it through the
   `IdempotentCreator` bean, outside any transaction (`IllegalTransactionStateException`
   otherwise): the creator opens its own, and a lost race aborts the one it inserted in. In a
   service annotated `@Transactional`, `NOT_SUPPORTED` on the method suspends it:

   ```java
   @Transactional(propagation = Propagation.NOT_SUPPORTED)
   public CreationOutcome<EventComment> create(UUID author, NewEventComment command,
                                               Optional<IdempotencyKey> key) {
       return idempotentCreator.create(author, command, key, new IdempotentCreation<>() {
           public Optional<IdempotentRecord<EventComment>> find(UUID author, UUID key) {
               return comments.findByAuthorAndIdempotencyKey(author, key);
           }
           public String fingerprint(NewEventComment command) {
               return IdempotencyFingerprint.of(command.eventId(), command.parentId(), command.body());
           }
           public EventComment insert(UUID author, NewEventComment command, IdempotencyStamp stamp) {
               // the existing checks, then the row with stamp.key() and stamp.fingerprint()
           }
       });
   }
   ```

   - Access checks run before the creator, so a replay is authorized like a creation; checks of
     the resource's state stay in `insert`, since a creation made before the state changed still
     replays.
   - `find` returns the row as stored, even edited or hidden since, and never another author's.
   - `fingerprint` covers every field of the request, path parameters included.
     `IdempotencyFingerprint.of` refuses a part whose text could change between two identical
     requests (an unordered collection, a map, an object without its own `toString`).
   - `insert` writes both values as given, `null` without a key. What leaves the database goes
     through the outbox or after the commit: a lost race rolls the insert back.
4. **Delegate.** Take the key from `IdempotencyKeyResolver`, never from the generated
   `idempotencyKey` argument: the resolver hands one over only on a marked operation, and answers
   a value that is not one canonical UUID with 400.

   ```java
   CreationOutcome<EventComment> outcome = comments.create(author, command, idempotencyKeys.current());
   return IdempotentResponses.created(outcome, mapper::toResponse);
   ```

   `IdempotentResponses.status(outcome, createdStatus)` returns the builder for an operation that
   creates with another status or sets a `Location`.

The 422 and the 400 come from `PlatformRestExceptionHandler`; a module that turns it off maps
`IdempotencyKeyConflictException` and `InvalidIdempotencyKeyException` itself. Log lines
(`IDEMPOTENCY:`): a replay at DEBUG, a race settled by the index at INFO, a reused key at WARN.

## Recent sign-in before sensitive gestures (`@RecentAuthRequired`)

A stolen session must not be able to close an account, move it to another address or reactivate it.
`PlatformRecentAuthAutoConfiguration` guards a method annotated `@RecentAuthRequired(action = ...)`,
for every token, web and mobile alike; `RecentAuthPolicy.require(maxAge)` makes the same decision
where a gesture is conditional. The account decides, not the session:

| Account (from the module's `SignInMethodsClient`) | Answer |
|---|---|
| linked to an identity provider | 202 with the body the module's `PendingConfirmationIssuer` returns (`PendingConfirmation`: `status`, `sentTo`, `expiresAt`); `auth_time` is not looked at and the method does not run |
| not linked | the method runs if `auth_time` is at most `maxAgeSeconds` old (300 by default, 600 for a reactivation) and the token carries no `identity_provider`; else 403 `REAUTH_REQUIRED` |
| sign-in methods unreadable (any failure, an empty answer) | 503 `SERVICE_UNAVAILABLE`, never a pass |

A request with no authenticated token naming a subject is refused 403 `REAUTH_REQUIRED`. A linked
account goes out of band because the provider signs the user back in silently (Google ignores
`prompt=login`), so neither a fresh `auth_time` nor a missing `identity_provider` proves anything.

The module provides two beans: a `SignInMethodsClient`, its adapter to auth's `GetSignInMethods`
(with a deadline; a failure throws), and a `PendingConfirmationIssuer`, which holds the gesture
(`SensitiveAction`: the action's name, the subject, the method's arguments), sends the link to the
current address and returns the 202 body. The two refusals are answered in `ApiErrorResponse` by
`RecentAuthExceptionHandler`, ahead of a module catch-all and apart from the platform fallback, so
modules that guard nothing do not see these codes in their error registry.

The aspect runs at the lowest precedence, after the module's own aspects of the same order: a scope
check refuses a caller before auth is asked or a link is sent. The module does not start when an
annotated method would run unchecked or could not answer: no `SignInMethodsClient` or
`PendingConfirmationIssuer`, a private, static or final method, an annotation on an interface method
only, a bean that is not proxied (AOP off), a return type other than `ResponseEntity`, a blank
`action` or a non-positive `maxAgeSeconds`. A call from inside the same bean bypasses the aspect.

`RecentAuthEventListener` logs refusals and confirmations sent at INFO, unreadable sign-in methods
at WARN, with the subject masked.
`RecentAuthMetrics` counts every refusal in `ef_recent_auth_refusals_total{reason}`.

### Linked accounts confirmed by second factor or e-mail code (opt-in)

`@RecentAuthRequired(action = ..., linkedAccounts = LinkedAccountProof.SECOND_FACTOR_OR_EMAIL_CODE)`
replaces the link for the accounts linked to a provider; the default, `CONFIRMATION_LINK`, keeps the
table above, and an account without a link is judged as above in both modes. For a linked account,
in this order:

| Case | Answer |
|---|---|
| `auth_time` at most `maxAgeSeconds` old and `amr` holds `otp` or `recovery-code` | the method runs (Keycloak attests the second factor; an `identity_provider` note is no refusal here) |
| `GetSignInMethods` says `has_authenticator: true` | 403 `REAUTH_REQUIRED`, reason `SECOND_FACTOR_NOT_PRESENTED`: signing in again asks for the app's code |
| otherwise, `has_authenticator` false or absent (an older auth) | 202 `PendingConfirmation` `CODE_SENT`: a six-digit code went to the token's `email`, never a pass |
| sign-in methods unreadable | 503 `SERVICE_UNAVAILABLE` |

The request is replayed with `Reauth-Challenge` (the 202's `challengeId`) and `Reauth-Code`, same
body and same `Idempotency-Key`. The code is worth that request only: its keyed digest binds the
gesture, the `sub`, the key of an operation marked `x-ef-idempotency` and what the module's
`ConfirmableGestures.boundParts` returns. Answers: 400 `REAUTH_CODE_INVALID` (wrong code, counted;
malformed headers, not counted), 410 `REAUTH_CODE_EXPIRED` (unknown, another account's, lapsed,
replaced, worn out, voided or used; a challenge presented with another request is replaced), 429
`REAUTH_CODE_LOCKED` with `Retry-After`, 429 `RATE_LIMIT_EXCEEDED` with `Retry-After` for the
sending caps, 503 when the mail is refused (the challenge is voided and the send not counted).

| Closed limit (`EmailCodeLimits`, no property) | Value |
|---|---|
| Code / challenge lifetime | 10 minutes / 30 minutes |
| Delay before a new code | 60 s |
| Wrong codes | 5 per code; 10 per account in 24 sliding hours, then locked; nothing resets them |
| Codes sent per account | 3 per hour, 10 per 24 hours, resends included |
| Open challenges per account | 1: a new gesture replaces the open one |
| Retention | 7 days, by `EmailCodeService.purge()` |

The right code is consumed and committed before the method runs. Without an `Idempotency-Key` a
code passes once; with one, the same request with the same code passes again until the code
expires, and the idempotency primitive keeps a single effect.

A gesture checked in its delegate calls `RecentAuthGate.require(action, arguments...)` before any
effect: it returns when the gesture may run and throws `ConfirmationCodeSentException`, answered 202,
when a code went out. The resend operation calls `EmailCodeConfirmation.resend(challengeId)` and
answers its `PendingConfirmation` with 202.

The module provides, beside its `SignInMethodsClient` (mapping `has_authenticator`, `null` when
absent):

- `ecclesiaflow.security.reauth.email-code.enabled=true` and `.key`, 32 random bytes or more in
  base64, its own; a missing or short key refuses the startup.
- An `EmailCodeMailer`, which sends `EmailCodeDelivery` (address, code, closed gesture label,
  lifetime, locale) within its own deadline and throws on failure; its aspect logs the outcome only.
- A `ConfirmableGestures`: `actions()`, `boundParts(action)`, a read-only `precheck(action)` that
  refuses with the gesture's own exception before any code is sent, and `emailLabel(action)`.
- The tables of `db/reauth/reauth_email_code.sql`, copied unchanged into its next migration, unless
  it declares its own `EmailCodeStore`; and a scheduled job, under its own lock, calling `purge()`.
- On each operation of such a gesture, `x-ef-reauth-linked: email-code` beside `x-ef-reauth: recent`,
  the optional `Reauth-Challenge` (`format: uuid`) and `Reauth-Code` (`pattern: '^[0-9]{6}$'`)
  headers and the 202 `PendingConfirmation`; `REAUTH_CODE_INVALID` (400), `REAUTH_CODE_EXPIRED` (410)
  and `REAUTH_CODE_LOCKED` (429) in its `x-error-codes`, and `EmailCodeExceptionHandler` in its
  registry sweep.

It does not start when `ConfirmableGestures.actions()` and the contract's marked operations differ,
when a mark is misdeclared, when a gesture confirmed by code is unknown to them, or when the mailer,
the gestures or a single transaction manager is missing; a gesture confirmed by code needs no
`PendingConfirmationIssuer`. `EmailCodeEventListener` logs every decision with the subject and the
challenge masked, never a code, an address, a digest or a `Reauth-*` header; `EmailCodeMetrics`
counts `ef_reauth_email_codes_total{outcome}` (`sent`, `not_sent`, `verified`, `invalid`, `expired`,
`locked`, `superseded`).

## Moderation term filter

`TermFilter` refuses a text that holds a listed term. `PlatformTermFilterAutoConfiguration` publishes it
once `ecclesiaflow.moderation.terms-file` is present, so a module that has not adopted the filter is
untouched. The deploy mounts the list read-only and passes its path as `MODERATION_TERMS_FILE`, which
does not bind to the property on its own; the module bridges it:

```properties
ecclesiaflow.moderation.terms-file=${MODERATION_TERMS_FILE:}
```

Once bridged, the property is present even when the variable is unset, and its blank value stops the
startup: a deployment that forgot the list fails loudly instead of running unmoderated.

| Property | Default | Effect |
|---|---|---|
| `ecclesiaflow.moderation.terms-file` | absent | UTF-8 file, one term per line; blank lines are skipped and a line starting with `#` is a comment. Absent from the configuration, it creates no filter, so a module that injects one without declaring it fails on the missing bean |

The startup fails, naming the file and the property, when the path is blank, the file does not exist or
is a directory, it is not valid UTF-8, or a line holds no letter or digit and could never match. An
empty list is valid and logs a warning, since nothing is then rejected. The log line gives the number of
terms, never the terms.

```java
termFilter.requireClean("caption", request.getCaption());   // field names the property in the answer
termFilter.requireClean(message.getText());                 // or no field
boolean rejected = termFilter.rejects(text);                // when the caller decides what to do
```

- Case, accents (NFKD, plus `œ` and `æ`), full-width and ligature forms and invisible characters
  such as a zero-width space do not matter, on the text or on the term.
- A term matches only as whole words: a word is a run of letters and digits, so `heck` is found in
  `"oh, heck!"` and `"l'heck"` but not in `"check"` or `"heck2"`. A plural or a conjugation is a term
  of its own. A term of several words matches whatever punctuation or spacing separates them.
- A script written without spaces is matched only as one whole run of characters.

A rejection is `ContentRejectedException`, answered by `PlatformRestExceptionHandler` as 400
`CONTENT_REJECTED` in the usual `ApiErrorResponse`: a sober message, and `errors[0].path` when the
caller named a field. It is `INVALID_ARGUMENT` for the gRPC mapping. The exception carries neither the
text nor the matched term. A module registers `CONTENT_REJECTED` with status 400 in its contract's
`x-error-codes`, and keeps it out of any catch-all handler of its own.

## Text input guard

Every string a JSON request body carries goes through `TextInputGuard`, whatever object holds it. What hides
content or changes how a text is read or processed is dropped, never refused, so a pasted text, or a report
quoting an abusive one, always goes through: zero-width spaces, word joiners and the invisible math operators,
byte order mark, Hangul fillers, Unicode tags outside a subdivision flag, C0 and C1 controls other than tab, CR
and LF, bidirectional embeddings, overrides and isolates, unpaired surrogates, noncharacters and interlinear
annotations. The line and paragraph separators become line feeds. Joiners, the directional marks and variation
selectors stay: emoji sequences and right-to-left scripts need them.

`PlatformTextInputGuardAutoConfiguration` puts the guard in a copy of the mapper that only the MVC converters
use: what a module reads from Keycloak, its database or another service, older rows included, is never changed.

| Property | Default | Effect |
|---|---|---|
| `ecclesiaflow.platform.web.text-input-guard.enabled` | `true` | `false` reads request bodies as before |

## Trace id in the logs

`PlatformTraceparentAutoConfiguration` registers `TraceparentFilter` on a servlet module, ahead of Spring
Security's chain so the filters behind it log with the id too. It copies the trace id of a valid W3C
`traceparent` request header into the MDC under `traceId` and removes it when the request ends,
whether it succeeds or throws. A module's log pattern prints it with `%X{traceId}`.

A header is valid when it is the only `traceparent` of the request and reads
`00-<32 lowercase hex>-<16 lowercase hex>-<2 lowercase hex>`, with neither id all zeros. Anything
else is ignored and the request goes through: the id is a correlation aid, not a gate. The filter only
reads. It generates no id, forwards none to outgoing calls and keeps neither the parent id nor the
flags.

| Property | Default | Effect |
|---|---|---|
| `ecclesiaflow.platform.web.traceparent.enabled` | `true` | `false` removes the filter |

A `FilterRegistrationBean<TraceparentFilter>` the module declares replaces the one registered here.

## HTTP request metrics

`PlatformHttpObservationAutoConfiguration` adds to Spring Boot's `http.server.requests` what the back-office's
pulse reads, on every servlet module, with no code in the module.

**The calling application.** `RequestClientObservationFilter` puts a `client` tag on every request: the short
name of the Keycloak client the request's access token was issued to (its `azp`), from a closed list in
`RequestClients`. One series then carries the flow of each application to each module.

| `azp` | `client` |
|---|---|
| `ecclesiaflow-frontend` | `web` |
| `ecclesiaflow-mobile-ios` | `ios` |
| `ecclesiaflow-mobile-android` | `android` |
| `ecclesiaflow-backoffice` | `backoffice` |
| `ecclesiaflow-moderation-cli` | `moderation-cli` |
| `ecclesiaflow-billing-cli` | `billing-cli` |
| `ecclesiaflow-auth-backend`, `-members-backend`, `-church-backend`, `-communication-backend`, `-chat-backend`, `-billing-backend` | `auth`, `members`, `church`, `communication`, `chat`, `billing` |
| any other client, or a token without `azp` | `other` |
| no authenticated token: a public route, no token, a token the module could not read | `none` |

The tag never holds a value the caller chose, a person, a church or a client id: a new client reads `other` until
this list names it. The token is the one Spring Security authenticated for the request, read from the request
attribute its bearer filter saves it in, so a request refused by the chain's authorization or by the operation's
surface keeps its application.

**Latency buckets.** `ServerRequestsSloMeterFilter` gives `http.server.requests` six boundaries, 50 ms, 100 ms,
250 ms, 500 ms, 1 s and 2.5 s, so Prometheus computes a p95 per module or per application with
`histogram_quantile`. Each tag combination gains seven `_bucket` series, `+Inf` included, where Spring Boot's full
histogram would add about seventy on the Pi's single Prometheus. A healthy module answers within the first buckets
and a degraded one shows in the last; past 2.5 s the p95 reads "over 2.5 s". The filter runs before Spring Boot's
property filter, so a module that sets `management.metrics.distribution.slo.http.server.requests` replaces the six
boundaries with its own.

| Property | Default | Effect |
|---|---|---|
| `ecclesiaflow.platform.web.observation.client-tag.enabled` | `true` | `false` removes the tag |
| `ecclesiaflow.platform.web.observation.latency-buckets.enabled` | `true` | `false` removes the buckets |

A `RequestClientObservationFilter` or `ServerRequestsSloMeterFilter` bean the module declares replaces the one
registered here.

What Prometheus then holds, with the `module` label its scrape adds (`rate` over 2 minutes or more: the scrape is
every 30 seconds):

| Series | Labels |
|---|---|
| `http_server_requests_seconds_count`, `_sum` | `method`, `uri`, `status`, `outcome`, `exception`, `error`, `client` |
| `http_server_requests_seconds_max` | the same |
| `http_server_requests_seconds_bucket` | the same, plus `le`: `0.05`, `0.1`, `0.25`, `0.5`, `1.0`, `2.5`, `+Inf` |

```promql
# Requests per minute from each application to each module
sum by (module, client) (rate(http_server_requests_seconds_count{uri!~"/actuator.*"}[2m])) * 60
# Share of 5xx answers per module and application
sum by (module, client) (rate(http_server_requests_seconds_count{status=~"5..", uri!~"/actuator.*"}[5m]))
  / sum by (module, client) (rate(http_server_requests_seconds_count{uri!~"/actuator.*"}[5m]))
# p95 latency per module
histogram_quantile(0.95, sum by (le, module) (rate(http_server_requests_seconds_bucket{uri!~"/actuator.*"}[5m])))
```

## Actuator endpoints on the management port

`PlatformManagementSecurityAutoConfiguration` adds the filter chain `managementSecurityFilterChain`,
ordered first, for a servlet module that serves its actuator endpoints on their own port
(`management.server.port` different from `server.port`). It claims `/actuator/**` and:

- opens `/actuator/prometheus`, `/actuator/info`, `/actuator/health` and `/actuator/health/**` to
  callers with no token: the Prometheus container and the orchestrator's probes; and
  `/actuator/journalhead` and `/actuator/journalhead/{seq}`, positions and hashes of the journal, to the
  host's nightly anchoring;
- refuses every other actuator endpoint, `/actuator/metrics` included, since the chain has no
  login mechanism;
- creates no session, and has no CSRF, CORS, basic or form login.

The port, which the compose file never publishes, is the boundary. On a shared port the chain is
not loaded and the module's own chain answers the endpoints, so the scrape is never opened at the
edge. It needs `spring-boot-actuator-autoconfigure` and `spring-security-config`, which every
module with a management port already has.

| Property | Default | Effect |
|---|---|---|
| `ecclesiaflow.platform.management.security.enabled` | `true` | `false` removes the chain |

A module bean named `managementSecurityFilterChain` takes precedence. The chain needs
`management.server.port` different from `server.port` in every profile that runs, and
`management.endpoints.web.base-path` at its default, `/actuator`, the path it matches.

## gRPC and domain-event contracts

The canonical `.proto` files live in [`src/main/proto/ecclesiaflow`](src/main/proto/ecclesiaflow).
The build compiles them with `protoc` and `protoc-gen-grpc-java`, and the jar ships both the
generated classes and the `.proto` files.

| File | Owner (serves or publishes) | Java package |
|---|---|---|
| `auth/auth_service.proto` | auth (`AuthService`) | `com.ecclesiaflow.grpc.auth` |
| `church/church_service.proto` | church (`ChurchService`) | `com.ecclesiaflow.grpc.church` |
| `members/members_service.proto` | members (`MembersService`) | `com.ecclesiaflow.grpc.members` |
| `email/email_service.proto` | communication (`EmailService`, `EmailQueueMessage`) | `com.ecclesiaflow.grpc.email` |
| `billing/billing_credit_service.proto` | billing (`BillingCreditService`) | `com.ecclesiaflow.grpc.billing` |
| `billing/billing_entitlement_service.proto` | billing (`BillingEntitlementService`) | `com.ecclesiaflow.grpc.billing` |
| `payments/payments_service.proto` | payments (`PaymentsService`) | `com.ecclesiaflow.grpc.payments` |
| `appointments/appointments_notice_service.proto` | appointments (`AppointmentsNoticeService`) | `com.ecclesiaflow.grpc.appointments` |
| `appointments/appointments_admin_service.proto` | appointments (`AppointmentsAdminService`) | `com.ecclesiaflow.grpc.appointments` |
| `bible/bible_passage_service.proto` | bible (`BiblePassageService`) | `com.ecclesiaflow.grpc.bible` |
| `bible/bible_meaning_service.proto` | bible (`BibleMeaningService`) | `com.ecclesiaflow.grpc.bible` |
| `events/event_options.proto` | the `(ecclesiaflow.events.routing_keys)` option | `com.ecclesiaflow.grpc.events` |
| `events/auth/v1/domain_events.proto` | auth (`SetupTokenIssuedEvent`, `ExistingAccountNoticeEvent`, `TwoFactorRemovedEvent`, `AccountSessionsRevokedEvent`) | `com.ecclesiaflow.grpc.events.auth` |
| `events/church/v1/church_events.proto` | church (invitation, admission, removal, group events, `NotificationCreatedEvent`, `ChurchOwnershipTransferredEvent`, `ChurchActivatedEvent`, `MemberCapabilitiesChangedEvent`, `ChurchPublicIdentityChangedEvent`, `ChurchAppointmentSettingsChangedEvent`, `AnnouncementsRemovedEvent`) | `com.ecclesiaflow.grpc.events.church` |
| `events/church/v1/church_suspension_events.proto` | church (`ChurchSuspendedEvent`, `ChurchSuspensionLiftedEvent`) | `com.ecclesiaflow.grpc.events.church` |
| `events/church/v1/church_closure_events.proto` | church (`ChurchClosureRequestedEvent`, `ChurchClosureCancelledEvent`, `ChurchClosedEvent`, `ChurchClosedMemberNamesEvent`) | `com.ecclesiaflow.grpc.events.church` |
| `events/members/v1/members_events.proto` | members (`MemberProfileChangedEvent`, `MemberAnonymizedEvent`, `MemberContactsErasedEvent`, `MemberDeactivatedEvent`, `MemberReactivatedEvent`, `MemberSuspendedEvent`, `MemberSuspensionLiftedEvent`) | `com.ecclesiaflow.grpc.events.members` |
| `events/chat/v1/chat_events.proto` | chat (`ChatMessagePostedEvent`) | `com.ecclesiaflow.grpc.events.chat` |
| `events/moderation/v1/moderation_events.proto` | chat, church and members, each under its own key (`ContentReportedEvent`, `ModerationActionTakenEvent`) | `com.ecclesiaflow.grpc.events.moderation` |
| `events/billing/v1/billing_events.proto` | billing (`ChurchEntitlementChangedEvent`, `BillingNoticeEvent`) | `com.ecclesiaflow.grpc.events.billing` |
| `events/appointments/v1/appointments_events.proto` | appointments (`AppointmentBookedEvent`, `AppointmentConfirmedEvent`, `AppointmentMovedEvent`, `AppointmentCancelledEvent`, `AppointmentReminderDueEvent`, `AppointmentMoveRequestedEvent`, `CalendarDelegateAddedEvent`, `CalendarDelegateRemovedEvent`) | `com.ecclesiaflow.grpc.events.appointments` |
| `events/payments/v1/payments_events.proto` | payments (`MerchantAccountChangedEvent`, `PaymentSucceededEvent`, `PaymentFailedEvent`, `PaymentRefundedEvent`, `PaymentDisputedEvent`, `PayoutChangedEvent`, `ProviderStatusChangedEvent`, `PayoutHoldChangedEvent`) | `com.ecclesiaflow.grpc.events.payments` |

A module that calls or serves an RPC, or publishes or consumes an event, uses these classes. It
keeps no `.proto` of its own and needs no protobuf plugin. Consumers bring `grpc-protobuf`
themselves when they use a `*Grpc` stub; `protobuf-java` comes with this library.

Services are deployed one at a time, so the old version on the other side must still read what
the new one sends:

- add fields with new numbers; never renumber, retype or reuse an existing field or enum value,
  and `reserved` whatever is removed;
- never change a file's `package`, a service or RPC name (the s2s scope registry keys on
  `<package>.<Service>/<Rpc>`), nor the `java_package` or the name of a message sent over
  RabbitMQ: `ProtobufMessageConverter` stamps the Java class name on the `__TypeId__` header and
  the consumer loads that class.

Every top-level message under `events/` is a domain event:

- it opens with `string event_id = 1` (unique per producer, the consumers' dedup key) and
  `int64 occurred_at_epoch_ms = 2` (the instant of the fact); `ExistingAccountNoticeEvent`, whose
  `event_id` came later at number 3, is the one exception;
- it declares its exact routing keys with the repeated option `(ecclesiaflow.events.routing_keys)`,
  one per publishing module. A key belongs to one message and never changes; a new key reads
  `<module>.<aggregate>.<fact>.v1`, and the keys published before that rule keep their form;
- a vocabulary that grows (`reason`, `action`, a kind, a type) is an open string, never a proto enum;
- a helper type is nested in its event.

`com.ecclesiaflow.grpc.events.EventRoutes` holds one constant per key. Publishers and bindings use
it, never a literal, and a binding names one exact key, never a wildcard: the consumer of a message
with several producers binds each key.

```java
BindingBuilder.bind(queue).to(exchange).with(EventRoutes.MEMBERS_ACCOUNT_SUSPENDED_V1);
```

`ContractWireCompatibilityTest` pins all of the above, and fails on a `.proto` file it does not load.
When it fails, the change is on the wire: append the new field, RPC or key to its snapshot, never
edit a line already there. Release order: this library first, then the owner of the contract, then
its clients.

## Erased addresses

When a member is erased, the modules that keep something about them by user id find it from the
Keycloak sub on `MemberAnonymizedEvent`. A module that keeps addresses only, as communication keeps
sent mail and campaign recipients, gets `MemberContactsErasedEvent` instead, staged in the same
transaction: the sub, and one digest per address the member held.

`com.ecclesiaflow.platform.messaging.erasure.RecipientDigest` makes those digests: the SHA-256, in
lowercase hex, of the address as the platform writes it (an email trimmed and lowercased, a phone
number `+` and its digits). The address never travels in clear, so the event, the outbox row and a
dead-lettered copy tell nothing to whoever does not already hold the address. A PostgreSQL consumer
rebuilds the digest of a stored address with
`encode(sha256(convert_to(lower(btrim(address)), 'UTF8')), 'hex')`.

## Protobuf messages over RabbitMQ

`com.ecclesiaflow.platform.messaging.amqp.ProtobufMessageConverter` is the broker wire format of every
protobuf message: the serialized message as the body, `application/x-protobuf` as the content type,
and the Java class name on a `__TypeId__` header, which the consumer loads and parses.

```java
new ProtobufMessageConverter();                                   // strict
new ProtobufMessageConverter(MemberRemovedFromChurchEvent.class); // with a default type
```

The strict form refuses a message without the header, or naming a class the service does not have.
The other reads such a message as the default type, so it suits only a queue that carries a single
type: the church events share their field numbers, and a removal read as an admission parses
without error. Both refuse a class outside `com.ecclesiaflow.*` or one that is not a protobuf
message, before initializing it. A refusal is a `MessageConversionException`, which the listener
container rejects without requeue: the message parks in its dead-letter queue.

## Dead-letter queue depth

A subscription queue declared with `x-dead-letter-exchange` and `x-dead-letter-routing-key` parks
what its listener rejects in the queue bound under that key, and nothing consumes that queue.
`PlatformDeadLetterMetricsAutoConfiguration` finds those dead-letter queues among the module's
`Queue`, `Binding` and `Declarables` beans and publishes, for each one:

```
ecclesiaflow_domain_events_dlq_depth{queue="<dead-letter queue>"}
```

The value is the broker's count, read on each scrape, or `-1` when the broker cannot be asked or
does not know the queue. A subscription added later is measured without being listed anywhere.
The gauge is a `MeterBinder`, bound by the actuator; it needs `spring-rabbit` and Micrometer, and
`ecclesiaflow.events.dead-letter-metrics.enabled=false` turns it off. A queue that dead-letters
without an explicit routing key is not followed.

### Dead-lettering by policy

RabbitMQ never changes the arguments of a durable queue: a new dead-letter key on a queue that
declares one means deleting and recreating that queue. A broker policy carries the same keys and
changes in place, but an argument declared by the module overrides it. A subscription that moves to
a policy is declared without the two arguments, and the module declares a `DeadLetterRoute` bean
naming it and its dead-letter queue:

```java
@Bean
DeadLetterRoute setupTokenIssuedDeadLetterRoute() {
    return new DeadLetterRoute("comm.subscriber.setup-token-issued", "comm.subscriber.setup-token-issued.dlq");
}
```

The route gets the dead-letter queue measured like one found by its arguments; a module may mix both
while it moves. `DeadLetterQueues.policies(topology, routes)` turns the routes into the policies the
broker needs, one per subscription: its dead letters go to the exchange and key the dead-letter
queue is bound under, or through the default exchange when it is bound nowhere. Each
`DeadLetterPolicy` renders its `rabbitmqctl set_policy` arguments, applied to queues only. A route
whose dead-letter queue is not declared or is bound more than once has no policy, and the call
throws. The policies must be on the broker before the queue is declared without its arguments,
otherwise a rejected message is dropped.

## Transactional outbox for domain events (opt-in)

A domain event staged with `OutboxPublisher.append(...)` is written to the module's
`outbox_event` table inside the business transaction, then published by a relay that
waits for the broker's confirm and retries until it gets one. The event leaves if and
only if the business change commits; delivery is at least once.

Adopting it in a module:

1. Copy `src/main/resources/db/outbox/outbox_event.sql` (in this jar) into the module's
   next Flyway migration. The library ships no migration of its own.
2. Make the domain-events template reliable, otherwise the startup fails:
   `spring.rabbitmq.publisher-confirm-type=correlated`, `spring.rabbitmq.publisher-returns=true`,
   `template.setMandatory(true)`, `template.setReturnsCallback(returned -> { })`, and the
   `SigningMessagePostProcessor` registered when `ecclesiaflow.events.hmac-secret` is set.
3. Enable it and stage events where the business transaction runs:

```properties
ecclesiaflow.events.outbox.enabled=true
# ecclesiaflow.events.outbox.rabbit-template=domainEventsRabbitTemplate   (default)
```

```java
@Transactional
public void removeFromGroup(...) {
    // business change ...
    outbox.append(domainEventsExchange, EventRoutes.CHURCH_MEMBER_REMOVED_FROM_GROUP_V1, event);
}
```

Events staged under the same `aggregateKey` (the four-argument `append`) leave one at a time, in
staging order; an event without a key leaves as soon as it is due.

`append` outside a writable transaction on the primary DataSource throws
`IllegalTransactionStateException`. A message that fails at the broker `max-attempts` times
(10 by default, about half an hour) is parked, and holds back the later events of its key; an
unreachable broker parks nothing. Watch `ecclesiaflow_outbox_oldest_pending_age_seconds` and
`ecclesiaflow_outbox_parked`.

### Retention and erasure

A relayed row still carries the event's personal data, so the relay deletes it
`sent-retention` after the broker's confirm (`PT1H` by default), checking every
`purge-interval` (`PT5M`). Modules keep these defaults.

A module that erases a person calls `discardDelivered(aggregateKey)` in the erasure
transaction, before it stages the erasure events under the same key. It deletes the relayed
and parked rows of that key, so the person's past events leave the table and a parked one no
longer holds back the erasure events; pending rows stay and are relayed first. Like `append`,
it throws `IllegalTransactionStateException` outside a writable transaction.

### Parked rows

A parked row is never retried nor purged by age. Once its cause is fixed (no queue bound to
the routing key, a message the broker refuses), replay it, or drop it to let its key move on:

```sql
-- Replay: the relay picks it up on its next run.
UPDATE outbox_event
SET status = 'PENDING', parked_at = NULL, attempts = 0, next_attempt_at = now()
WHERE status = 'PARKED' AND id = <id>;

-- Drop: the event is lost; the later events of its key leave.
DELETE FROM outbox_event WHERE status = 'PARKED' AND id = <id>;
```

## Tamper-evident journal of platform gestures (opt-in)

Every gesture a platform operation serves, readings included, writes one line to the module's own journal, in
the gesture's transaction: a line that cannot be written means the gesture does not happen. A line holds ids and
codes only, never a name, an address, a phone number, a content or free text; `JournalEntry` refuses any other
value, without echoing it.

| Column | Holds |
|---|---|
| `seq` | the line's position in the module's single chain, set by the database |
| `occurred_at` | the module clock's instant, in microseconds |
| `actor_subject`, `actor_roles`, `actor_session` | the operator's `sub`, the platform roles of the token, sorted, and the SHA-256 of the Keycloak `sid` |
| `request_id` | the trace id |
| `gesture`, `outcome`, `refusal_code` | an open UPPER_SNAKE vocabulary; `DONE` or `REFUSED`, the code set exactly when refused |
| `target_kind`, `target_ref`, `case_ref`, `reason_code` | the target, the request or report the gesture belongs to, the motive's code |
| `details` | at most 16 flat pairs of ids or codes (a channel, a state before and after) |
| `prev_hash`, `row_hash` | SHA-256 of the previous hash (`0x00` for the first line) and of the line's canonical form |

What it holds to:

- One chain per module. The insert trigger takes the head's row lock, so concurrent gestures queue and never
  fork; `seq` is also the primary key, and a multi-row insert fails on it.
- The canonical form is frozen and mirrored in Java (`JournalCanonicalForm`): the verifier recomputes every
  hash itself, never trusting a function the schema's owner could redefine.
- `UPDATE`, `DELETE` and `TRUNCATE` are refused by triggers on the lines and on the head, whoever runs them.
  The head moves its end one position onto the line just written, or its start forward; never back, never onto
  a position no line holds.
- A rewritten line fails its hash (`LINE_REWRITTEN`); a rewritten and re-hashed one, or a removed one, breaks
  the next link (`LINK_BROKEN`); a removed tail leaves the head ahead of the lines (`TAIL_REMOVED`); a replaced
  head or last line no longer match (`HEAD_MISMATCH`).
- `platform_journal.purge_expired()` removes the longest run of oldest lines past 24 months (owner decision C3,
  written in the SQL, so no caller can name a later cut) and moves the head's start point onto the last line it
  removed, in the same transaction: the remaining chain verifies from there.
- The application role holds `INSERT` and `SELECT` on the lines and `EXECUTE` on `current_head()` and
  `purge_expired()`, nothing else. The module refuses to start when its role is a superuser, owns the schema or
  is a member of its owner, may create in it, or holds more (`JournalPrivilegeException`).

Adopting it in a module:

1. The pre-boot step creates a NOLOGIN owner role and the schema it owns:

   ```sql
   CREATE ROLE <module>_journal_owner NOLOGIN;
   CREATE SCHEMA platform_journal AUTHORIZATION <module>_journal_owner;
   ```

2. Copy `src/main/resources/db/journal/platform_journal.sql` (in this jar), unchanged, into the next migration
   of a Flyway line that runs as that owner (a migrator login that `SET ROLE`s to it, as church's finance line
   does), with the placeholder `journal_writer` set to the module's application role. The library ships no
   migration of its own.
3. Enable it, name the module, and expose the endpoint on the management port:

   ```properties
   ecclesiaflow.journal.enabled=true
   ecclesiaflow.journal.module=members
   management.endpoints.web.exposure.include=health,info,prometheus,journalhead
   ```

4. Write a line where the gesture runs, in its transaction, refusals included:

   ```java
   @Transactional
   public void suspend(JournalActor operator, String requestId, UUID accountId, String reasonCode) {
       // business change ...
       journal.append(JournalEntry.done(operator, requestId, "ACCOUNT_SUSPENDED", "ACCOUNT", accountId.toString())
               .withReason(reasonCode));
   }
   ```

   `JournalActor.of(sub, platformRoles, sid)` hashes the `sid` itself. `append` outside a writable transaction on
   the journal's DataSource throws `IllegalTransactionStateException`: a reading is journaled in a writable one.
5. Run `JournalIntegrity.verify()` and `JournalRetention.purgeExpired()` every night, under the module's
   scheduler lock. The walk covers the whole chain, from its start point to its head, in one snapshot.

| Bean | Does |
|---|---|
| `PlatformJournal` | `append(JournalEntry)`, in the caller's transaction; returns the line as stored |
| `JournalReader` | `list(JournalQuery)`: newest first, filtered by period, operator, target and gesture, opaque cursor, 1 to 200 lines |
| `JournalIntegrity` | `verify()`, `lastVerification()`, `head()`, `position(seq)` |
| `JournalRetention` | `purgeExpired()` |
| `JournalHeadEndpoint` | `/actuator/journalhead` (the head) and `/actuator/journalhead/{seq}` (the hash at a position: `LINE`, `START`, `PURGED` or `ABSENT`), read by the host's nightly anchoring |

Metrics: `ef_platform_journal_rows_total{module,gesture,outcome}` (counted after commit),
`ef_platform_journal_chain_breaks_total{module}` and `ef_platform_journal_verified_timestamp{module}`. A broken
chain is an ERROR line.

## Domain-event signing

With `ecclesiaflow.events.hmac-secret` set, `SigningMessagePostProcessor` stamps an HMAC-SHA256
signature on every published event (`x-ef-signature`, `x-ef-signed-at`,
`x-ef-signature-version`), and `VerifyingListenerAdvice` checks it before the listener converts
the message. Register the first with `addBeforePublishPostProcessors` on the domain-events template,
the second in the listener container factory's advice chain.

| Property | Default | Effect |
|---|---|---|
| `ecclesiaflow.events.hmac-secret` | blank | The same value in every module (`EVENTS_HMAC_SECRET`); blank signs nothing and accepts everything |
| `ecclesiaflow.events.verify-signatures` | `false` | `false` accepts a missing, invalid or stale signature with a warning; `true` rejects it without requeue, so it lands in the dead-letter queue |

A signature more than 5 minutes away from the consumer's clock is stale. Turn on
`verify-signatures` once `ecclesiaflow_domain_events_signature_total{decision="accept_unverified"}`
stays at zero on every consumer. The counter cannot reveal an unsigned fleet: with a blank secret
every message counts as `accept`.

## Delayed retries for consumers with an external effect (opt-in)

A consumer that calls Keycloak, sends a message or pushes to chat must outlast an outage of hours,
where the container's in-memory retry gives up in seconds. A `DelayedRetryTopology` bean opts one
queue in; the queue keeps its dead-letter route.

```java
@Bean
DelayedRetryTopology memberAccountStatusRetries() {
    return new DelayedRetryTopology("auth.subscriber.member-account-status"); // 1 min, 5 min, 30 min, 2 h
}

// In the listener container factory of those consumers:
factory.setAdviceChain(verifyingListenerAdvice, RetryInterceptorBuilder.stateless()
        .retryPolicy(policy)
        .backOffOptions(1000, 2.0, 10000)
        .recoverer(delayedRetryMessageRecoverer) // instead of new RejectAndDontRequeueRecoverer()
        .build());
```

`RabbitAdmin` declares one durable stage per delay (`<queue>.retry.1m` … `.retry.2h`); a stage's
messages expire back to the queue through the default exchange. Once the in-memory retries are spent,
`DelayedRetryMessageRecoverer` copies the delivery into its next stage, confirmed and mandatory,
before the original is acknowledged. The last stage's failure, an unreadable message, an explicit
`AmqpRejectAndDontRequeueException` and a copy the broker refuses go to the dead-letter queue. A queue
without a topology is dead-lettered at once, as with `RejectAndDontRequeueRecoverer`.

Each copy carries a hop (`x-ef-retry-*`, `x-ef-original-*`) and an HMAC stamp under a key derived from
`ecclesiaflow.events.hmac-secret`. With a topology declared, the auto-configured
`VerifyingListenerAdvice` checks a redelivery's signature against its original route and dates it by
the stamp: within its stage's delay plus 10 minutes. The broker's `x-death` header is never trusted:
RabbitMQ 3.13 takes it from any publisher. A redelivery arrives under the queue name, so a listener
never dispatches on the received routing key.

The startup fails when an opted-in queue has no dead-letter route, when the connection factory lacks
`spring.rabbitmq.publisher-confirm-type=correlated` or `spring.rabbitmq.publisher-returns=true`, or
when events are signed without a secret to stamp retries. `ecclesiaflow.events.delayed-retry.confirm-timeout`
(`PT5S`) bounds the wait for the broker's confirm.

Record `ProcessedDomainEvent` only after the effect succeeded: `ExternalEffectDeduplicator.applyOnce(type,
eventId, effect)` does it over the module's `ProcessedDomainEventStore`. Watch
`ecclesiaflow_domain_events_retry_depth{queue}` and
`ecclesiaflow_domain_events_retry_total{queue,outcome}` beside the dead-letter depth. The design, the
`x-death` findings and the `make dlq-replay` design are in [docs/delayed-retries.md](docs/delayed-retries.md).

## Sealed event fields

The signature proves who sent an event; it hides nothing. A secret an event must carry, such as the
setup token of `SetupTokenIssuedEvent`, is sealed by
`com.ecclesiaflow.platform.messaging.sealing.EventFieldSealer`: AES-256-GCM, a random 12-byte nonce,
the event id as associated data. The sealed bytes are the nonce, then the ciphertext and its tag;
the key id travels in its own field (`sealed_key_id`). A value moved into another event, altered,
or sealed under a key the consumer does not hold throws `SealedFieldUnreadableException` with its
`Reason`, and never the value.

`SealingKeyProperties` holds the keys of one sealed field. The module binds it under that field's
prefix and builds the sealer from it:

```java
@Bean
@ConfigurationProperties("ecclesiaflow.setup-token.sealing")
SealingKeyProperties setupTokenSealingKeys() {
    return new SealingKeyProperties();
}

@Bean
EventFieldSealer setupTokenSealer(SealingKeyProperties setupTokenSealingKeys) {
    return new EventFieldSealer(setupTokenSealingKeys.toKeyring());
}
```

| Property (under the field's prefix) | Default | Effect |
|---|---|---|
| `key-id` | blank | Sent beside every sealed value; a new key takes a new id |
| `key` | blank | Base64 of 32 random bytes (`openssl rand -base64 32`), shared by producer and consumer |
| `retired-keys.<id>` | none | Open-only keys, kept until no value they sealed can still be delivered |

`isConfigured()` is false while the key or its id is blank, and `toKeyring()` then refuses: the
module decides whether that stops its startup. To rotate, deploy the old key under
`retired-keys` with the new one current on every consumer first, then on the producer.

## Provider notifications: inbox and body bound (opt-in)

A provider (a card processor, a mobile-money aggregator) tells a module what happened through signed
notifications on an anonymous route. Two pieces take them in the same way in every module that receives
them; neither knows a provider.

**Body bound.** `WebhookBodyLimitFilter` runs ahead of Spring Security's chain on the routes it is given and
reads at most the bound: a declared `Content-Length` past it is refused unread, an undeclared body once a byte
past it arrives. It answers `413` with `errorCode` `PAYLOAD_TOO_LARGE` in the shared error body and closes the
connection; within the bound it hands the body on from memory. The route is matched by prefix on its decoded
and raw path alike.

```properties
ecclesiaflow.webhooks.body-limit.enabled=true
ecclesiaflow.webhooks.body-limit.path-prefixes=/payments/webhooks/
# ecclesiaflow.webhooks.body-limit.max-bytes=262144   (default, 256 KiB)
```

**Inbox.** `NotificationInbox.receive(verifier, body, headers)` checks the signature through the provider's
adapter before it takes a database connection, then records the notification once per (provider, account,
event id): its identifiers and the SHA-256 of its body, never the body. A notification of the other mode than
the deployment's is answered and not recorded; one about an account the module does not know is recorded
`UNMATCHED` and never handled until an operator replays it. A processor thread then hands each recorded
notification to the module's handler, outside any transaction, retries a failure after doubling delays (30
seconds to an hour) and parks it at its tenth failure. Two instances never handle the same notification at
once: a claim leases it, and a write after the lease ran out changes nothing.

The module provides, as beans:

| Bean | Does |
|---|---|
| one `NotificationVerifier` per endpoint (in the provider's adapter) | Checks the signature with the provider's SDK and returns an `InboundNotification`, or throws `InvalidNotificationException` (`badSignature`, `malformed`) |
| `NotificationAccountDirectory` | Says which provider accounts the module serves, from its own records |
| `InboundNotificationHandler` | Reads the object again from the provider and applies the state it reads; throws to be retried. It may meet a notification twice, in any order |

Adopting it:

1. Copy `src/main/resources/db/webhooks/inbound_notification.sql` (in this jar) into the module's next Flyway
   migration, and grant its application role only what the file's header lists. The library ships no
   migration of its own.
2. Enable it and state the deployment's mode; the startup fails without the mode, the directory or the handler:

```properties
ecclesiaflow.webhooks.inbox.enabled=true
ecclesiaflow.webhooks.inbox.live=false
```

```java
@PostMapping("/payments/webhooks/acme/accounts")
ResponseEntity<Void> receive(@RequestBody byte[] body, @RequestHeader Map<String, String> headers) {
    inbox.receive(accountsVerifier, body, headers);   // every verified notification answers 200
    return ResponseEntity.ok().build();
}
```

An `InvalidNotificationException` answers `400` through the shared error mapping (`INVALID_ARGUMENT`); the
module's own handler may give it its code. `replayParked()` and `replay(id)` make set-aside notifications due
again; the module traces the operator's act.

| Property (`ecclesiaflow.webhooks.inbox.`) | Default | Effect |
|---|---|---|
| `poll-interval` | `PT2S` | Delay between two processing runs that drained what was due |
| `batch-size`, `lease` | `10`, `PT5M` | Notifications claimed per run, and how long they stay out of reach of other instances; the lease outlasts a batch's handling |
| `max-attempts`, `initial-backoff`, `backoff-multiplier`, `max-backoff` | `10`, `PT30S`, `2.0`, `PT1H` | Retries before a notification is parked |

Watch `ecclesiaflow_webhooks_received_total{provider,endpoint,outcome}` (`outcome="rejected"` counts refused
signatures), `ecclesiaflow_webhooks_inbox_unmatched`, `ecclesiaflow_webhooks_inbox_parked` and
`ecclesiaflow_webhooks_inbox_oldest_pending_age_seconds`. Log lines name the inbox id, never the provider's
event id or account.

## Other building blocks

| Concern | Entry points | Configuration |
|---|---|---|
| Object storage | `ObjectStorage` port; `FilesystemObjectStorage`, `S3ObjectStorage` (Cloudflare R2) | `ecclesiaflow.object-storage.provider` = `filesystem` or `s3`; unset creates no adapter. Under the `prod` profile, `filesystem` requires `filesystem.base-path`. Keys under `s3.private-key-prefixes` (default `member-photos`) are written `Cache-Control: private, no-store` and get no public URL |
| Uploads | `ImageSanitizer` (real type sniffed, pixel count bounded, every image redrawn), `DocumentSanitizer` (CSV, XLSX), `TextUploadDecoder` (UTF-8 or Windows-1252) | `ecclesiaflow.platform.upload.image.max-concurrent-decodes`, `ecclesiaflow.platform.upload.image.decode-wait` |
| Rate limiting | `@RateLimited` on a handler, Redis fixed window, `RateLimitExceededException` | The module supplies `RateLimitRuleRegistry` and `RateLimitSubjectResolver`; startup fails when a `@RateLimited` handler would not be limited. `ecclesiaflow.rate-limit.enabled=false` is for tests without Redis |
| Error responses | `PlatformRestExceptionHandler` (lowest precedence, `ApiErrorResponse` with `errorCode`), `GrpcExceptionServerInterceptor`, `ExceptionClassifier` beans for module exceptions | `ecclesiaflow.platform.web.errors.enabled` |
| Clock | A UTC `Clock` bean, unless the module declares one | — |
| Architecture | `HexagonalArchitectureRules.check("<base package>")`, run from a module test with ArchUnit in test scope | — |

## Upgrading to 0.8.1

| Change in 0.8.1 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `BibleMeaningService` (`Embed`, scope `ef:bible:meaning:embed`, called by presentation) is new | None | — |
| `ChurchEntitlementChangedEvent` and `GetEntitlementResponse` say which modules are sold and open (`modules_sold`, `modules`) | None: `modules_sold` is false until billing sells one, and every module is open | — |
| The idempotency, rate-limit and e-mail code auto-configurations name Spring Boot's by name | None; a module without JPA or Redis on its class path no longer needs them to start | — |

## Upgrading to 0.8.0

0.8 is the line of Spring Boot 4.2 and Jackson 3. A module still on Spring Boot 3 stays on 0.7: neither jar runs under the
other.

| Change in 0.8.0 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| Built on Spring Boot 4.2.1, Spring Security 7, Jackson 3 (`tools.jackson`), Tomcat 11 | Does not compile under Spring Boot 3 | Move the module to Spring Boot 4.2 with this release |
| `InPlaceRetry.of(attempts, firstDelay, multiplier, maxDelay)` | None | Replace the module's own bounded retry; `attempts` counts every try, where Spring now counts the retries alone |
| `gRPC` and `protobuf` follow the versions Spring Boot manages | A module pinning an older `grpc.version` or `protobuf.version` refuses the generated contracts at runtime | Remove both pins |

## Upgrading to 0.7.8

| Change in 0.7.8 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `BiblePassageService` (`ResolvePassage`, scope `ef:bible:passage:read`) is new | None | — |

## Upgrading to 0.7.6

| Change in 0.7.6 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `ChurchClosedMemberNamesEvent` (`events/church/v1/church_closure_events.proto`), with its `EventRoutes` constant | None | — |

| Event | Key (`EventRoutes`) | Published by | Consumed by |
|---|---|---|---|
| `ChurchClosedMemberNamesEvent` | `CHURCH_CHURCH_CLOSED_MEMBER_NAMES_V1` (`church.church.closed-member-names.v1`) | church | chat alone |

It carries people's names: no other module binds its key. Chat keeps the names of the people of the church's direct
conversations, which stay readable once the directory is gone, and forgets one with its person's account.

## Upgrading to 0.7.5

| Change in 0.7.5 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `SendEmailRequest` carries an optional `church_id`, the church whose own address a payment's receipt may leave from | None: absent, the mail leaves from the platform's address | church names itself on the receipts it sends; communication reads it for those templates alone |

## Upgrading to 0.7.4

| Change in 0.7.4 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `CheckAccountClosureResponse.erasure_withheld` | None | — |

Church sets it while a legal hold covers a church the user owns. Members reads it before it erases a deactivated
account and leaves the account whole until the hold is released; a deactivation is never refused for it. An older church
leaves it false, so church is deployed before members for the hold to reach the account.

## Upgrading to 0.7.3

| Change in 0.7.3 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `ChurchClosureRequestedEvent`, `ChurchClosureCancelledEvent` and `ChurchClosedEvent` (`events/church/v1/church_closure_events.proto`), with three `EventRoutes` constants | None | — |
| `EmailTemplateType` 37 to 45 | A `switch` expression over the enum with no `default` no longer compiles | Add the cases, or a `default` that refuses a template the module has no mail for |
| `PaymentsService.GetPayoutHold` and `DecidePayoutHold` | The payments service alone: its s2s scope registry refuses an RPC without a scope, so it does not start | Annotate both in the same upgrade, implemented or as stubs that answer `UNIMPLEMENTED` |
| `PayoutHoldChangedEvent`, with its `EventRoutes` constant | None | — |

| Event | Key (`EventRoutes`) | Published by | Consumed by |
|---|---|---|---|
| `ChurchClosureRequestedEvent` | `CHURCH_CHURCH_CLOSURE_REQUESTED_V1` (`church.church.closure-requested.v1`) | church | chat, communication, appointments, billing |
| `ChurchClosureCancelledEvent` | `CHURCH_CHURCH_CLOSURE_CANCELLED_V1` (`church.church.closure-cancelled.v1`) | church | chat, communication, appointments, billing |
| `ChurchClosedEvent` | `CHURCH_CHURCH_CLOSED_V1` (`church.church.closed.v1`) | church | chat, communication, appointments, billing, members |

Church stages the three under one aggregate key, apart from the suspension events. A consumer keeps the latest per
church on `occurred_at_epoch_ms`, treats `ChurchClosedEvent` as final, and drops whatever else reaches it afterwards
about that church, since other events travel under other keys. It erases on `ChurchClosedEvent` alone, never on
`due_at_epoch_ms`. A closure and a suspension never lift one another.

| Value | `EmailTemplateType` | Sent by | To |
|---|---|---|---|
| 37 | `EMAIL_TEMPLATE_CHURCH_CLOSING_MEMBER` | church | each active member, when the closure is requested |
| 38 | `EMAIL_TEMPLATE_CHURCH_CLOSING_LEADERS` | church | the owner, the administrators and the finance holders, when the closure is requested |
| 39 | `EMAIL_TEMPLATE_CHURCH_CLOSING_REMINDER` | church | the owner and the finance holders, seven days before the end of the grace period |
| 40 | `EMAIL_TEMPLATE_CHURCH_REOPENED` | church | the members told of the closure and the administrators, when the owner reopens the church |
| 41 | `EMAIL_TEMPLATE_CHURCH_CLOSED` | church | the owner, the administrators and the finance holders, once the church is closed |

Adopting it: every consumer binds its keys by name, in production, before church publishes any of the three, and
communication ships the FR and EN templates of 37 to 41 before church sends any, since it refuses a template type it
has no mail for.

### Payout holds

The payments service holds a merchant's payouts back when their destination changes, until a person confirms it or a
delay passes. It knows no person: church tells the people, checks who may decide, and sends what they decided.

| RPC | Scope | Errors (gRPC status) |
|---|---|---|
| `GetPayoutHold` | `ef:payments:merchant:read` | `NOT_FOUND`, another caller's hold included |
| `DecidePayoutHold` | `ef:payments:merchant:write` | `NOT_FOUND`; `INVALID_ARGUMENT` on an unknown decision; `FAILED_PRECONDITION` on a released hold, another version or a status the decision does not start from: read the hold again |

| Decision | From | To |
|---|---|---|
| `EXTEND` | every open status, any version | the same, 7 days instead of 72 hours |
| `CONTEST` | `ACTIVE` or `CONTESTED`, any version | `CONTESTED`, version + 1 |
| `WITHDRAW_CONTEST` | `CONTESTED` | `ACTIVE` |
| `CONFIRM` | `ACTIVE` | `RELEASED`, `CONFIRMED` |
| `RECOGNIZE` | `CONTESTED`, `AWAITING_REPLACEMENT` | `RELEASED`, `RECOGNIZED` |
| `REJECT_DESTINATION` | `CONTESTED` | `AWAITING_REPLACEMENT` |

A decision whose outcome the hold already shows answers it unchanged, so a call left without an answer is replayed as
it was; `CONTEST` alone always grows the version, so a decision made before it is stale. `RELEASED` with `SUPERSEDED` does not resume the payouts: another hold took over.

| Event | Key (`EventRoutes`) | `event_id` | Aggregate key |
|---|---|---|---|
| `PayoutHoldChangedEvent` | `PAYMENTS_PAYOUT_HOLD_CHANGED_V1` (`payments.payout-hold.changed.v1`) | `pho:<payoutHoldId>:<version>` | `payout-hold:<merchantAccountId>` |

| Value | `EmailTemplateType` | Sent by | When |
|---|---|---|---|
| 42 | `EMAIL_TEMPLATE_CHURCH_ACCESS_CHANGED` | church | a finance right is given or lost, an administrator is removed, or the church is handed over |
| 43 | `EMAIL_TEMPLATE_PAYOUT_DESTINATION_CHANGED` | church | the bank account that receives the gifts changed |
| 44 | `EMAIL_TEMPLATE_PAYOUT_CHANGE_CONTESTED` | church | someone does not recognise that account |
| 45 | `EMAIL_TEMPLATE_PAYOUT_CHANGE_SETTLED` | church | the case is settled: the payouts resume, or the account must be corrected |

The four go to the owner, the administrators and the finance holders, and 42 also to the person it concerns. Whoever
lost one of these roles in the last 30 days gets the fact and its date alone.

Adopting it: church holds both scopes already, so auth changes nothing. Communication ships the FR and EN templates of
42 to 45 before church sends any. Church binds the key by name, in production, before payments publishes it, reads the
hold back with `GetPayoutHold` and applies it only above the version it holds.

## Upgrading to 0.7.0

0.7.0 moves the public classes into packages named after what they do and corrects the names that said something else.
Nothing else changes: no configuration key, bean, message, table nor line on the wire. A module changes its imports and
the names below, then compiles; a pointcut or an OpenAPI extension that spells a full class name is text, which the
compiler does not check.

| Renamed in 0.7.0 | Now |
|---|---|
| `logging.SecurityMaskingUtils` | `redaction.PiiMasker` for the `mask…` methods and their like; `redaction.LogTextSanitizer` for `rootMessage`, `sanitizeInfra`, `escapeControlChars` and `abbreviate` |
| `i18n.PlatformDefaults` | `i18n.DefaultLocale` |
| `upload.FileSanitizer`, `upload.FilePolicy` | `upload.document.DocumentSanitizer`, `upload.document.DocumentPolicy` |
| `rpc.autoconfigure.PlatformRpcAutoConfiguration` | `rpc.s2s.autoconfigure.PlatformS2sAutoConfiguration` |
| `rpc.logging.PlatformRpcLoggingAspect` | `rpc.s2s.logging.S2sTokenLoggingAspect` |
| `security.autoconfigure.PlatformSecurityAutoConfiguration` | `security.jwt.autoconfigure.PlatformJwtConverterAutoConfiguration` |

Packages, all under `com.ecclesiaflow.platform`:

| Before | Now | Classes |
|---|---|---|
| `events.amqp` | `messaging.amqp` | `ProtobufMessageConverter` |
| `events.deadletter` | `messaging.deadletter` | `DeadLetterPolicy`, `DeadLetterRoute` |
| `events.deadletter` | `messaging.deadletter.depth` | `DeadLetterQueueMetrics`, `DeadLetterQueues` |
| `events.deadletter.autoconfigure` | `messaging.deadletter.depth.autoconfigure` | `PlatformDeadLetterMetricsAutoConfiguration` |
| `events.dedup` | `messaging.deduplication` | `ExternalEffectDeduplicator`, `ProcessedDomainEventStore` |
| `events.erasure` | `messaging.erasure` | `RecipientDigest` |
| `events.outbox` | `messaging.outbox` | `OutboxMessage`, `OutboxProperties`, `OutboxPublisher` |
| `events.outbox.amqp` | `messaging.outbox.amqp` | `AmqpOutboxMessageMapper`, `RelayTemplateRequirements` |
| `events.outbox.autoconfigure` | `messaging.outbox.autoconfigure` | `PlatformOutboxAutoConfiguration` |
| `events.outbox.events` | `messaging.outbox.events` | `OutboxRelayEventListener`, `OutboxRelayEvents`, `OutboxRelayMetrics` |
| `events.outbox.jdbc` | `messaging.outbox.jdbc` | `HeadersJson`, `JdbcOutboxPublisher`, `JdbcOutboxRepository` |
| `events.outbox.relay` | `messaging.outbox.relay` | `ClaimedOutboxMessage`, `OutboxRelay`, `OutboxRelayScheduler`, `OutboxRepository`, `OutboxRetryPolicy`, `RelayBatchResult` |
| `events.retry` | `messaging.retry` | `DelayedRetryProperties`, `DelayedRetryQueue`, `DelayedRetrySchedule`, `DelayedRetryTopology` |
| `events.retry` | `messaging.retry.hop` | `DelayedRetryStamp`, `RetryHop` |
| `events.retry.amqp` | `messaging.retry.amqp` | `DelayedRetryMessageRecoverer`, `DelayedRetryPublisher`, `DelayedRetryTopologies`, `DelayedRetryVerifier`, `RetryPublishFailedException` |
| `events.retry.amqp` | `messaging.retry.depth` | `DelayedRetryQueueMetrics` |
| `events.retry.autoconfigure` | `messaging.retry.autoconfigure` | `PlatformDelayedRetryAutoConfiguration` |
| `events.retry.events` | `messaging.retry.events` | `DelayedRetryEventListener`, `DelayedRetryEvents`, `DelayedRetryMetrics` |
| `events.sealing` | `messaging.sealing` | `EventFieldSealer`, `SealedFieldUnreadableException`, `SealingKeyProperties`, `SealingKeyring` |
| `events.signing` | `messaging.signing` | `DomainEventSigner`, `DomainEventVerifier`, `EventSigningProperties` |
| `events.signing.amqp` | `messaging.signing.amqp` | `RedeliveryVerifier`, `SigningMessagePostProcessor`, `VerifyingListenerAdvice` |
| `events.signing.autoconfigure` | `messaging.signing.autoconfigure` | `PlatformEventSigningAmqpAutoConfiguration`, `PlatformEventSigningAutoConfiguration` |
| `idempotency` | `idempotency.creation` | `CreationOutcome`, `IdempotencyKeyConflictException`, `IdempotentCreation`, `IdempotentCreator`, `IdempotentRecord` |
| `idempotency` | `idempotency.key` | `IdempotencyFingerprint`, `IdempotencyKey`, `IdempotencyStamp` |
| `journal` | `journal.entry` | `InvalidJournalEntryException`, `JournalActor`, `JournalEntry`, `JournalOutcome`, `JournalValues` |
| `journal` | `journal.integrity` | `JournalCanonicalForm`, `JournalChainWalk`, `JournalIntegrity`, `JournalPosition` |
| `journal` | `journal.privilege` | `JournalPrivilegeException` |
| `journal` | `journal.query` | `InvalidJournalQueryException`, `JournalPage`, `JournalQuery`, `JournalReader` |
| `journal` | `journal.retention` | `JournalRetention` |
| `journal` | `journal.verdict` | `JournalVerdict`, `JournalVerification` |
| `journal.actuate` | `journal.anchor` | `JournalHeadEndpoint` |
| `journal.jdbc` | `journal.privilege` | `JournalPrivilegeCheck` |
| `logging` | `redaction` | `LogTextSanitizer`, `PiiMasker` |
| `ratelimit` | `ratelimit.redis` | `RedisRateLimiter` |
| `ratelimit` | `ratelimit.rule` | `RateLimitRule`, `RateLimitRuleRegistry`, `RateLimitScope`, `RateLimited` |
| `ratelimit` | `ratelimit.web` | `RateLimitInterceptor`, `RateLimitSubjectResolver`, `RateLimitedHandlerValidator` |
| `rpc.autoconfigure` | `rpc.s2s.autoconfigure` | `PlatformS2sAutoConfiguration` |
| `rpc.error` | `error.rpc` | `GrpcExceptionServerInterceptor`, `GrpcStatusMapper` |
| `rpc.error.autoconfigure` | `error.rpc.autoconfigure` | `PlatformRpcErrorAutoConfiguration` |
| `rpc.events` | `error.rpc.events` | `RpcCallFailed`, `RpcCallFailedListener` |
| `rpc.events` | `rpc.s2s.events` | `S2sAuthEventListener`, `S2sAuthEvents` |
| `rpc.logging` | `rpc.s2s.logging` | `S2sTokenLoggingAspect` |
| `rpc.s2s.interceptor` | `rpc.s2s.inbound` | `S2sAuthServerInterceptor`, `S2sAzpAllowList`, `S2sJwtDecoder`, `S2sScopeRegistry`, `S2sScopeRequired` |
| `rpc.s2s.interceptor` | `rpc.s2s.outbound` | `S2sAuthClientInterceptor` |
| `rpc.s2s.token` | `rpc.s2s.outbound` | `S2sToken`, `S2sTokenCache`, `S2sTokenClient`, `S2sTokenException`, `S2sTokenProvider` |
| `security` | `security.jwt` | `KeycloakJwtConverter`, `RestJwtProperties` |
| `security.autoconfigure` | `ratelimit.autoconfigure` | `PlatformSecurityCountersAutoConfiguration` |
| `security.autoconfigure` | `security.jwt.autoconfigure` | `PlatformJwtConverterAutoConfiguration`, `PlatformRestJwtDecoderAutoConfiguration` |
| `security.autoconfigure` | `security.management.autoconfigure` | `PlatformManagementSecurityAutoConfiguration` |
| `security.autoconfigure` | `security.reauth.autoconfigure` | `PlatformRecentAuthAutoConfiguration` |
| `security.autoconfigure` | `security.reauth.emailcode.autoconfigure` | `PlatformEmailCodeAutoConfiguration` |
| `security.autoconfigure` | `security.surface.autoconfigure` | `SurfaceScopeAuthorizationAutoConfiguration` |
| `security.reauth` | `security.reauth.confirmation` | `PendingConfirmation`, `PendingConfirmationIssuer`, `SensitiveAction` |
| `security.reauth` | `security.reauth.gate` | `RecentAuthAspect`, `RecentAuthGate`, `RecentAuthVerifier` |
| `security.reauth` | `security.reauth.policy` | `LinkedAccountProof`, `RecentAuthPolicy`, `RecentAuthRequired`, `RecentAuthVerdict` |
| `security.reauth` | `security.reauth.signin` | `SignInMethods`, `SignInMethodsClient`, `SignInMethodsUnavailableException` |
| `security.reauth` | `security.reauth.web` | `RecentAuthExceptionHandler` |
| `security.reauth.code` | `security.reauth.emailcode` | `ConfirmableGestures`, `EmailCodeProperties`, `EmailCodeService` |
| `security.reauth.code` | `security.reauth.emailcode.challenge` | `EmailCodeChallenge`, `EmailCodeLimits`, `EmailCodeOccurrence`, `EmailCodeStatus`, `EmailCodeStore` |
| `security.reauth.code` | `security.reauth.emailcode.delivery` | `AddressMask`, `EmailCodeDelivery`, `EmailCodeIssue`, `EmailCodeMailer`, `ReauthCodeNotSentException` |
| `security.reauth.code` | `security.reauth.emailcode.proof` | `InvalidReauthCodeException`, `ReauthCodeExpiredException`, `ReauthCodeLockedException`, `ReauthProof` |
| `security.reauth.code` | `security.reauth.emailcode.secret` | `EmailCodeSecrets` |
| `security.reauth.code` | `security.reauth.emailcode.web` | `ConfirmationCodeSentException`, `ReauthHeaders` |
| `security.reauth.code.events` | `security.reauth.emailcode.events` | `EmailCodeEventListener`, `EmailCodeEvents`, `EmailCodeMetrics` |
| `security.reauth.code.jdbc` | `security.reauth.emailcode.jdbc` | `JdbcEmailCodeStore` |
| `security.reauth.code.web` | `security.reauth.emailcode.web` | `EmailCodeConfirmation`, `EmailCodeExceptionHandler`, `ReauthLinkedIndex` |
| `security.surface` | `security.surface.anonymous` | `InvalidSurfaceConfigurationException`, `SurfaceRouteVerifier` |
| `security.surface` | `security.surface.routes` | `SurfaceIndex`, `TechnicalPaths` |
| `security.surface` | `security.surface.web` | `SurfaceAuthorizationFilter` |
| `storage` | `storage.filesystem` | `FilesystemObjectStorage` |
| `upload` | `upload.document` | `DocumentPolicy`, `DocumentSanitizer` |
| `upload` | `upload.image` | `ExifOrientation`, `ImageDecodeCapacityExceededException`, `ImagePolicy`, `ImageSanitizer` |
| `upload` | `upload.mediatype` | `MagicBytes` |
| `web.error` | `error.web` | `ApiErrorResponse`, `ApiValidationError`, `PlatformRestExceptionHandler` |
| `web.error.autoconfigure` | `error.web.autoconfigure` | `PlatformWebErrorAutoConfiguration` |
| `webhooks` | `webhooks.inbox` | `WebhookInboxProperties` |
| `webhooks` | `webhooks.inbox.processing` | `InboundNotificationHandler`, `RecordedNotification` |
| `webhooks` | `webhooks.inbox.reception` | `InboundNotification`, `InvalidNotificationException`, `NotificationAccountDirectory`, `NotificationInbox`, `NotificationReceipt`, `NotificationVerifier` |
| `webhooks.autoconfigure` | `webhooks.bodylimit.autoconfigure` | `PlatformWebhookBodyLimitAutoConfiguration` |
| `webhooks.autoconfigure` | `webhooks.inbox.autoconfigure` | `PlatformWebhookInboxAutoConfiguration` |
| `webhooks.events` | `webhooks.inbox.events` | `WebhookInboxEventListener`, `WebhookInboxEvents`, `WebhookInboxMetrics` |
| `webhooks.jdbc` | `webhooks.inbox.jdbc` | `JdbcInboxRepository`, `JdbcNotificationInbox` |
| `webhooks.processing` | `webhooks.inbox.processing` | `InboxProcessor`, `InboxRepository`, `InboxRetryPolicy`, `InboxScheduler`, `ProcessingBatchResult` |
| `webhooks.web` | `webhooks.bodylimit` | `WebhookBodyLimitFilter`, `WebhookBodyLimitProperties` |

## Upgrading to 0.6.23

| Change in 0.6.23 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| Four refusal series, from `PlatformSecurityCountersAutoConfiguration` | None: they appear on the module's `/actuator/prometheus` with the bump, nothing to configure | — |
| The `restJwtDecoder` bean is a `RejectionReportingJwtDecoder` around the `NimbusJwtDecoder` | None for a module that injects `JwtDecoder`; one that injects `NimbusJwtDecoder` by its class no longer finds the bean | Inject `JwtDecoder` |
| `ImageSanitizer` and `FileSanitizer` are advised by `UploadRejectionAspect` even with `ecclesiaflow.platform.upload.logging.enabled=false` | None: each refusal reaches the caller as the same exception | — |

| Series | Labels | Published when |
|---|---|---|
| `ef_rate_limit_refused_total` | `rule`: each rule of the module's `RateLimitRuleRegistry` | Redis answered the counter full; never while Redis is down (that is the `CounterUnavailable` WARN) |
| `ef_rest_token_rejected_total` | `reason`: `expired`, `not_yet_valid`, `signature`, `algorithm`, `unknown_key`, `issuer`, `audience`, `malformed`, `keys_unavailable`, `other` | the platform's REST decoder refused a bearer token |
| `ef_upload_rejected_total` | `reason`: `unsupported_type`, `too_large`, `too_many_pixels`, `unreadable`, `too_small` | `sanitize` or `sanitizeFile` threw `UploadRejectedException` |
| `ef_security_counters_info` | none, value 1 | always: it tells a module that carries the counters from one predating them, where no series means unmeasured, not zero |

Every listed label value is published at zero from startup, so `increase()` sees the first refusal; a module without
a `RateLimitRuleRegistry` has no rate-limit series until it publishes a refusal. No label carries an address, an
account, a church or a token. `signature` is a key the realm publishes on a signature it never made: a forgery,
where `unknown_key` is a kid the realm does not publish (a removed key, another realm). The decoder rethrows its own exception, so
what is accepted and refused, and the status answered, are unchanged; a failure to count never turns a refusal
into a 500. The counters need a `MeterRegistry` bean, which actuator provides; without one they are inert. A module
whose REST decoder is not the platform's (its own `JwtDecoder` bean, or `ecclesiaflow.rest.jwt.enabled=false`)
publishes the token series at zero without measuring it.

## Upgrading to 0.6.22

| Change in 0.6.22 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `ImagePolicy.minShortSide`, its last component, set by `withMinShortSide(int)`; the six-argument constructor stays and means no minimum | None: every existing policy keeps no minimum; a record pattern over `ImagePolicy` no longer compiles | Name the seventh component in the pattern |
| `UploadRejectedException.Reason.TOO_SMALL` | None until a policy sets a minimum; a `switch` over `Reason` with no `default` no longer compiles | Add the case |

`ImageSanitizer` refuses `TOO_SMALL` a source whose shorter side, read from the header, is under the policy's
minimum: after the pixel cap, before any decode. The stored size is judged, so an EXIF turn changes nothing; a
negative minimum fails where the policy is declared.

Adopting it: church gives its announcement, event and worship-service images
`ImagePolicy.contentImage().withMinShortSide(1200)` and answers `TOO_SMALL` with an error code of its contract.

## Upgrading to 0.6.21

| Change in 0.6.21 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `Surface.PLATFORM_OWN_ACCOUNT`, read from `x-ef-platform-duty: own-account` | None: no contract carries the value yet; a `switch` over `Surface` with no `default` no longer compiles | Add the case |

Adopting it: auth marks the operations on an operator's own account (`/ecclesiaflow/backoffice/auth/me`) with the
duty, and the back-office's relay learns the value before it lists them.

## Upgrading to 0.6.20

| Change in 0.6.20 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `EmailTemplateType` 33 to 35 | A `switch` expression over the enum with no `default` no longer compiles | Add the cases, or a `default` that refuses a template the module has no mail for |

Platform notices outside any church's quota, like 22.

| Value | `EmailTemplateType` | Sent by | To |
|---|---|---|---|
| 33 | `EMAIL_TEMPLATE_EMAIL_CHANGE_REQUESTED` | members | the address the account still holds, when a change to another address is requested, with a single-use link that cancels it |
| 34 | `EMAIL_TEMPLATE_PLATFORM_TEAM_CHANGE_PENDING` | auth | every other super admin who can sign in and the account the change strips, when a super admin's removal awaits a second approval |
| 35 | `EMAIL_TEMPLATE_PLATFORM_EVERYDAY_ACCOUNT_SET` | auth | the team member, when their everyday account is recorded |

Adopting it: communication ships the FR and EN templates of 33 to 35 before members or auth sends any, since it
refuses a template type it has no mail for.

## Upgrading to 0.6.19

| Change in 0.6.19 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `AuthService.GetPlatformRoles` is a new RPC, and `S2sScopeRegistry` lists every RPC of a bound service, implemented or not | auth does not start: `s2s scope registry is incomplete` | Override it with `@S2sScopeRequired("ef:auth:platform-roles:read")`, implemented or as a stub that answers `UNIMPLEMENTED` |

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| auth | Declares `ef:auth:platform-roles:read` in `provisioning/client-scopes.txt` and gives it to `ecclesiaflow-members-backend` only; implements `GetPlatformRoles` from the account's realm roles, composites resolved, plus any `realm-management` client role as `realm_admin`; `NOT_FOUND` for an account Keycloak does not know |
| members | Before any write of a suspension, refuses a target that holds a platform role or `realm_admin` (`PLATFORM_ACCOUNT_PROTECTED`, 409); refuses the gesture when auth does not answer |

## Upgrading to 0.6.18

| Change in 0.6.18 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `ModerationActionTakenEvent` gains `subject_user_id` (6): the account an `ACCOUNT_SUSPENDED` or `SUSPENSION_LIFTED` action was taken on | None: an older producer sends it empty | None |

Adopting it: members sets it on every account action; church then closes the report a members action cites only
when the subject is the reported account, and dates an action without a subject without closing its report.

## Upgrading to 0.6.17

| Change in 0.6.17 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `EmailTemplateType` 29 to 32 | A `switch` expression over the enum with no `default` no longer compiles | Add the cases, or a `default` that refuses a template the module has no mail for |
| `http.server.requests` gains a `client` tag ([HTTP request metrics](#http-request-metrics)) | Each series of the module splits by calling application; a query that sums by `module` reads the same totals | None; a query that matched a series by all its labels adds `client` or sums it away |
| `http.server.requests` gains six latency buckets | Seven `_bucket` series per tag combination on the scrape | None; a module that sets `management.metrics.distribution.slo.http.server.requests` keeps its own boundaries |
| `ef_surface_refused_total` of each platform duty the contract declares is at 0 from startup | Three series per duty on the scrape before any refusal | None |

The notices of the back-office's team screen (ARCHITECTURE-BACK-OFFICE.md §2), platform notices outside any
church's quota, like 22.

| Value | `EmailTemplateType` | Sent by | To |
|---|---|---|---|
| 29 | `EMAIL_TEMPLATE_PLATFORM_ROLE_GRANTED` | auth | the account, when a platform role is granted to it |
| 30 | `EMAIL_TEMPLATE_PLATFORM_ROLE_REVOKED` | auth | the account, when a platform role is withdrawn from it |
| 31 | `EMAIL_TEMPLATE_PLATFORM_TEAM_ROLE_GRANTED` | auth | every other super admin who can sign in, when a platform role is granted to someone |
| 32 | `EMAIL_TEMPLATE_PLATFORM_TEAM_ROLE_REVOKED` | auth | every other super admin who can sign in, when a platform role is withdrawn from someone |

Adopting it: communication ships the FR and EN templates of 29 to 32 before auth sends any, since it refuses a
template type it has no mail for.

## Upgrading to 0.6.14

Added only: a module that adopts nothing keeps its answers byte for byte.

| Change in 0.6.14 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `EmailTemplateType` 23 to 27 | A `switch` expression over the enum with no `default` no longer compiles | Add the cases, or a `default` that refuses a template the module has no mail for |

The mails of card gifts (ARCHITECTURE-PAIEMENTS.md §8.4), platform notices outside any church's quota. None names
the card or its digits; a link one carries is single-use and opens the church's page, never the provider's.

| Value | `EmailTemplateType` | Sent by | To |
|---|---|---|---|
| 23 | `EMAIL_TEMPLATE_GIFT_RESUME_LINK` | church | the member or the visitor who asked for a link while card payments were down |
| 24 | `EMAIL_TEMPLATE_GIFT_CONFIRMATION` | church | the donor, on the church's behalf, once the payment is read back paid |
| 25 | `EMAIL_TEMPLATE_RECURRING_GIFT_FAILED` | church | the donor, when a recurring gift's charge is refused |
| 26 | `EMAIL_TEMPLATE_GIFT_AUTHENTICATION_REQUIRED` | church | the donor, when the bank wants them to confirm a recurring gift |
| 27 | `EMAIL_TEMPLATE_GIFT_DISPUTE_OPENED` | church | the church's `MANAGE_FINANCES` holders |

Adopting it: communication ships the FR and EN templates of 23 to 27 before church sends any of them, since it
refuses a template type it has no mail for.

## Upgrading to 0.6.13

Added only: a module that adopts nothing keeps its answers byte for byte.

| Change in 0.6.13 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `PaymentsService` (`payments/payments_service.proto`, fourteen RPCs) is new | None | — |
| `MerchantAccountChangedEvent`, `PaymentSucceededEvent`, `PaymentFailedEvent`, `PaymentRefundedEvent`, `PaymentDisputedEvent`, `PayoutChangedEvent` and `ProviderStatusChangedEvent` are new, with seven `EventRoutes` constants | None | — |
| `ContractWireCompatibilityTest` accepts the `payments` module in a routing key | None | — |
| `PlatformWebhookBodyLimitAutoConfiguration` and `PlatformWebhookInboxAutoConfiguration` | Off until `ecclesiaflow.webhooks.body-limit.enabled` or `ecclesiaflow.webhooks.inbox.enabled` is `true` | See [provider notifications](#provider-notifications-inbox-and-body-bound-opt-in) |
| `InvalidNotificationException` resolves to `INVALID_ARGUMENT` | None: nothing raised it before | — |
| `AppointmentsNoticeService` (`GetNoticeDetails`) and `AppointmentsAdminService` (`SetSpaceChannels`) are new | None | — |
| The five existing booking events gain fields 30 to 35; `AppointmentMoveRequestedEvent`, `CalendarDelegateAddedEvent`, `CalendarDelegateRemovedEvent` and `ChurchAppointmentSettingsChangedEvent` are new, with four `EventRoutes` constants | None: an event read without the new fields reads as before | — |
| `actor` of a move or a cancellation gains `DELEGATE`, `reason_code` of a cancellation gains `OTHER` | A consumer that refuses an unknown value refuses those events once the appointments service sends them | Handle both values before the service that sends them is deployed |
| `SetChurchClaimsRequest.appointments_delegate = 8` (`optional bool`) | None: absent, auth keeps the value it stored | — |

The service knows no project and no provider in its contract: a merchant, a payer and every caller reference
are opaque strings, every amount is an integer in minor units beside its ISO 4217 currency, and every
vocabulary (statuses, phases, reason codes, kinds) is an open string. Every write is idempotent on the
caller's reference (`merchant_ref` at opening), so a call left without an answer is replayed as it was; the
same reference with other fields answers `ALREADY_EXISTS`. A merchant another `azp` opened answers
`NOT_FOUND`, like an unknown one.

| RPC | Scope | Errors (gRPC status, plan code) |
|---|---|---|
| `OpenMerchantAccount` | `ef:payments:merchant:write` | `FAILED_PRECONDITION` `COUNTRY_NOT_SUPPORTED`, `ALREADY_EXISTS` `IDEMPOTENCY_CONFLICT`, `UNAVAILABLE` `PROVIDER_UNAVAILABLE` |
| `CreateOnboardingSession` | `ef:payments:merchant:session` | `INVALID_ARGUMENT` on a component or feature outside the closed list |
| `GetMerchantAccount` | `ef:payments:merchant:read` | `NOT_FOUND` |
| `DisableMerchantAccount` | `ef:payments:merchant:write` | `NOT_FOUND` |
| `StartPayment` | `ef:payments:payment:write` | `FAILED_PRECONDITION` `MERCHANT_NOT_READY`, `INVALID_ARGUMENT` `AMOUNT_OUT_OF_RANGE`, `ALREADY_EXISTS` `IDEMPOTENCY_CONFLICT`, `UNAVAILABLE` `PROVIDER_UNAVAILABLE` |
| `ChargeSavedMethod` | `ef:payments:payment:write` | As `StartPayment`; a refused charge, `AUTHENTICATION_REQUIRED` included, is a `FAILED` payment with its `reason_code`, never an error |
| `StartMethodSetup` | `ef:payments:payment:write` | As `StartPayment`; replayed with the same reference, it reads the setup's outcome |
| `GetPayment` | `ef:payments:payment:read` | `NOT_FOUND` |
| `FindPaymentByReference` | `ef:payments:payment:read` | `NOT_FOUND`: nothing was ever recorded under the reference |
| `ListPayments` | `ef:payments:payment:read` | `INVALID_ARGUMENT` on a window over 31 days or a foreign cursor |
| `RefundPayment` | `ef:payments:refund:write` | `FAILED_PRECONDITION` `REFUND_EXCEEDS_PAYMENT`, `ALREADY_EXISTS` `IDEMPOTENCY_CONFLICT`, `UNAVAILABLE` `PROVIDER_UNAVAILABLE` |
| `ListPayoutLines` | `ef:payments:payout:read` | `FAILED_PRECONDITION` while the payout is not `PAID` |
| `GetProviderStatus` | `ef:payments:status:read` | `NOT_FOUND` for a provider the service does not run |
| `ErasePayer` | `ef:payments:payer:erase` | `UNAVAILABLE` `PROVIDER_UNAVAILABLE`; an unknown or erased key answers OK |

Every event carries the envelope and one exact key. An event never carries the authority to write money: the
signing secret is shared by every module, so a consumer reads the payment back with `GetPayment` and applies
only what that answer says. No event carries a person's data. The four payment events share fields 3 to 12
(`merchant_account_id`, `merchant_ref`, `payment_id`, `caller_reference`, `amount_minor`, `currency`,
`provider`, `provider_payment_ref`, `status`, `provider_status`); each adds its own from 13.

| Event | Key (`EventRoutes`) | `event_id` | Aggregate key |
|---|---|---|---|
| `MerchantAccountChangedEvent` | `PAYMENTS_MERCHANT_ACCOUNT_CHANGED_V1` (`payments.merchant-account.changed.v1`) | `mer:<merchantAccountId>:<version>` | `merchant:<merchantAccountId>` |
| `PaymentSucceededEvent` | `PAYMENTS_PAYMENT_SUCCEEDED_V1` (`payments.payment.succeeded.v1`) | `pay:<paymentId>:paid` | `payment:<paymentId>` |
| `PaymentFailedEvent` | `PAYMENTS_PAYMENT_FAILED_V1` (`payments.payment.failed.v1`) | `pay:<paymentId>:failed` | `payment:<paymentId>` |
| `PaymentRefundedEvent` | `PAYMENTS_PAYMENT_REFUNDED_V1` (`payments.payment.refunded.v1`) | `ref:<refundId>:succeeded` | `payment:<paymentId>` |
| `PaymentDisputedEvent` | `PAYMENTS_PAYMENT_DISPUTED_V1` (`payments.payment.disputed.v1`) | `dsp:<disputeId>:<phase>` | `payment:<paymentId>` |
| `PayoutChangedEvent` | `PAYMENTS_PAYOUT_CHANGED_V1` (`payments.payout.changed.v1`) | `pyo:<payoutId>:<status>` | `payout:<payoutId>` |
| `ProviderStatusChangedEvent` | `PAYMENTS_PROVIDER_STATUS_CHANGED_V1` (`payments.provider.status-changed.v1`) | `prv:<provider>:<occurredAtEpochMs>` | `provider:<provider>` |

Every documented `event_id` fits 64 characters with a UUID id.

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| auth | Declares the nine `ef:payments:*` scopes in `provisioning/client-scopes.txt`, gives them to `ecclesiaflow-church-backend` and updates `check-realm.reference.json`; no client for the payments service, which calls nobody |
| deploy | Lists `ecclesiaflow-church-backend` alone in the payments service's `S2S_ALLOWED_AZP`; sets the dead-letter policy of church's new queue, never bounded, before church's image declares it |
| church | Binds the payment keys it reads by name on a queue of its own, dedupes on `event_id`, reads the payment back with `GetPayment` before any write and checks its merchant is the church's; applies `MerchantAccountChangedEvent` only above the `version` it holds |
| payments | Serves every RPC annotated with its scope; adopts the body bound and the inbox on its notification routes; publishes through the outbox, in the transaction of the change, only once church's queue is bound: the relay parks an unrouted event and blocks its aggregate |

### Appointments: delegates, bookings for someone, notice channels

A host may let delegates manage their calendar; the host's side may book for a member or for a person
without an account; the host chooses which channels confirm and remind a booking, a paid one (SMS) only
once the space allows it. The appointments service still knows no project: delegates, guests and spaces
are opaque ids, every vocabulary an open string.

What a person without an account left (name, E.164 phone, e-mail, language) and a message the host wrote
to the booker never travel on the bus: outbox rows and dead-letter queues are read and replayed. The
service keeps them sealed and gives them to the sender of the notices at send time.

| RPC | Scope | Answers |
|---|---|---|
| `AppointmentsNoticeService.GetNoticeDetails(space_id, booking_id)` | `ef:appointments:notice:read` | `found`, `guest_name`, `guest_phone`, `guest_email`, `guest_locale`, `host_message`; `found` false, every field empty, for an unknown booking, one of another space, one erased, or one ended more than a day ago |
| `AppointmentsAdminService.SetSpaceChannels(space_id, allowed_channels)` | `ef:appointments:space:channels` | Empty; the whole set of paid channels the space allows, `INVALID_ARGUMENT` on a name the deployment does not list as paid. For a project whose events do not carry the consent: Ecclify never calls it |

The six booking events share a second block after their own fields, at the same numbers in each:

| Field | Meaning | Empty means |
|---|---|---|
| `booker_kind = 30` | `ACCOUNT`, or `GUEST` for a person without an account, whose `booker_subject` is a synthetic `guest:<uuid>` and whose `booker_display_name` is empty | `ACCOUNT` |
| `booked_by_subject = 31` | The host or delegate who booked on the booker's behalf | The booker booked for themselves |
| `actor_subject = 32` | The person whose gesture the event records | The system acted |
| `repeated notice_channels = 33` | The channels of the confirmation and the reminders at the instant of the fact: the booker's choice, bounded by what the space allowed then | The consumer's rule from before the field |
| `repeated delegate_subjects = 34` | The calendar's delegates at the instant of the fact | None |
| `has_host_message = 35` | The host's side wrote a message with this fact; `GetNoticeDetails` reads it | No message |

| Event | Key (`EventRoutes`) | `event_id` | Aggregate key |
|---|---|---|---|
| `AppointmentMoveRequestedEvent` (own field `move_expires_at_epoch_ms = 22`) | `APPOINTMENTS_BOOKING_MOVE_REQUESTED_V1` (`appointments.booking.move-requested.v1`) | `appt:<bookingId>:move-requested:<occurredAtEpochMs>` | `booking:<originBookingId>` |
| `CalendarDelegateAddedEvent` (`space_id`, `calendar_id`, `host_subject`, `delegate_subject`) | `APPOINTMENTS_CALENDAR_DELEGATE_ADDED_V1` (`appointments.calendar.delegate-added.v1`) | `appt:delegate:<designationId>:added` | `calendar:<calendarId>` |
| `CalendarDelegateRemovedEvent` (the same, and `cause`: `HOST` or `SYSTEM`) | `APPOINTMENTS_CALENDAR_DELEGATE_REMOVED_V1` (`appointments.calendar.delegate-removed.v1`) | `appt:delegate:<designationId>:removed` | `calendar:<calendarId>` |
| `ChurchAppointmentSettingsChangedEvent` (`church_id`, `sms_allowed`) | `CHURCH_APPOINTMENTS_SETTINGS_CHANGED_V1` (`church.appointments.settings-changed.v1`) | Unique per change | One per church |

A designation id is drawn at each designation, so a designation after a removal is never taken for a
duplicate, and every documented `event_id` fits 72 characters with UUID ids. The settings event carries
the church's whole setting: the latest one is the truth, and no event means no SMS.

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| deploy | Sets the dead-letter policies of the new queues (church's delegate queue, the appointments service's settings queue), never bounded, before the images declare them; lists `ecclesiaflow-communication-backend` alone in the appointments service's `S2S_ALLOWED_AZP` |
| auth | Reads field 8 and writes `church_appointments_delegate` with the other church attributes; declares `ef:appointments:notice:read` in `provisioning/client-scopes.txt`, gives it to `ecclesiaflow-communication-backend` and updates `check-realm.reference.json`; `ef:appointments:space:channels` goes to no client of the realm |
| church | Binds the two delegate keys by name, keeps a designation only for an active member of the space's church, and sends `appointments_delegate` in the call that sets `two_factor_required`; publishes `ChurchAppointmentSettingsChangedEvent` through the outbox, in the transaction of the change, only once the appointments service's queue is bound |
| communication | Binds the three new appointment keys on its appointment queue, reads `actor` `DELEGATE` and `reason_code` `OTHER`, routes confirmations and reminders by `notice_channels`, and reads a guest's details and the host's message with `GetNoticeDetails` under a short deadline, failing closed |
| appointments | Serves `GetNoticeDetails` annotated with its scope (it binds no `AppointmentsAdminService`); binds the settings key; publishes the new values and events only once communication's and church's queues are bound |

### Back-office foundations

Added only, like the rest of 0.6.13: what the back-office's lots (auth, members, church, chat, communication and the
appointments service) read and write, released before any of them.

| Change in 0.6.13 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `Surface.PLATFORM_SUPPORT` and `Surface.PLATFORM_ADMINISTRATION`, read from `x-ef-platform-duty: support` and `administration` | None: no contract carries the values yet | — |
| The operating clients' rule: a token whose `azp` is `ecclesiaflow-backoffice`, `ecclesiaflow-moderation-cli` or `ecclesiaflow-billing-cli` is refused on every `member`, console or unlisted operation | None for the command lines, which call platform operations only | A module test that sends such an `azp` to a member or console route expects 403 |
| `SurfaceAuthorizationFilter` takes the `OperatingClients`; `SurfaceAuthorizationEvents.ModeActive` carries their list | A module that builds either itself no longer compiles | None does; the auto-configuration builds both |
| `ChurchSuspendedEvent` and `ChurchSuspensionLiftedEvent` (`events/church/v1/church_suspension_events.proto`), with two `EventRoutes` constants | None | — |
| `EmailTemplateType` 19 to 22 | A `switch` expression over the enum with no `default` no longer compiles | Add the cases, or a `default` that refuses a template the module has no mail for |
| `ChurchService.GetMemberLeaders` is a new RPC, and `S2sScopeRegistry` lists every RPC of a bound service, implemented or not | church does not start: `s2s scope registry is incomplete` | Override it with `@S2sScopeRequired("ef:church:leaders:read")`, implemented or as a stub that answers `UNIMPLEMENTED` |
| `MemberContact.phone_since_epoch_ms` and `email_since_epoch_ms`, optional | None: absent means unknown | — |
| `PlatformJournalAutoConfiguration` | Off until `ecclesiaflow.journal.enabled` is `true` | See [the journal](#tamper-evident-journal-of-platform-gestures-opt-in) |
| `journalhead` joins the anonymous endpoints of the management chain | None: the endpoint exists only in a module that enables the journal and exposes it | — |

| RPC | Served by | Called by | Scope |
|---|---|---|---|
| `ChurchService.GetMemberLeaders` | church | auth | `ef:church:leaders:read` |

`GetMemberLeaders` answers, for a person's `sub`, each `ACTIVE` church they are an active member of, with the
`sub` of its owner and of its active administrators; the person may be among them and the caller leaves them out.

| Event | Key (`EventRoutes`) | Published by | Consumed by |
|---|---|---|---|
| `ChurchSuspendedEvent` | `CHURCH_CHURCH_SUSPENDED_V1` (`church.church.suspended.v1`) | church | chat, communication, appointments |
| `ChurchSuspensionLiftedEvent` | `CHURCH_CHURCH_SUSPENSION_LIFTED_V1` (`church.church.suspension-lifted.v1`) | church | chat, communication, appointments |

Both carry `event_id`, `occurred_at_epoch_ms`, `church_id` and an open `reason_code`; church stages a church's
suspension events under one aggregate key, and a consumer ignores one no newer than the last it applied. A
church suspension is not billing's: neither lifts the other.

| Value | `EmailTemplateType` | Sent by | To |
|---|---|---|---|
| 19 | `EMAIL_TEMPLATE_SUSPENSION_LIFTED` | members | the account |
| 20 | `EMAIL_TEMPLATE_CHURCH_SUSPENDED` | church | the owner and the administrators |
| 21 | `EMAIL_TEMPLATE_CHURCH_SUSPENSION_LIFTED` | church | the owner and the administrators |
| 22 | `EMAIL_TEMPLATE_TWO_FACTOR_RESET_REQUESTED` | auth | the account, when a reset is requested, before anything changes |

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| auth | Declares `ef:backoffice:act`, held by `ecclesiaflow-backoffice` alone, and `ef:church:leaders:read`, given with `ef:email:send` to `ecclesiaflow-auth-backend`; updates `check-realm.reference.json` |
| deploy | Sets the dead-letter policy of each new queue (communication, chat, appointments), never bounded, before the image that declares it |
| communication | Ships the FR and EN templates of 19 to 22; binds both church keys by name |
| chat, appointments | Bind both church keys by name, dedupe on `event_id`, keep the latest per church on `occurred_at_epoch_ms` |
| members | Fills the two dates of `MemberContact` |
| church | Annotates `GetMemberLeaders` in the upgrade that reaches this release; publishes the two events through the outbox only once every consumer's queue is bound |
| auth, members, church, chat | Adopt the journal: the owner role and the schema by the pre-boot step, the SQL in a Flyway line run as the owner, `journalhead` exposed on the management port |

## Upgrading to 0.6.12

Added only: a module that adopts nothing keeps its answers byte for byte.

| Change in 0.6.12 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `ChurchPublicIdentityChangedEvent` (`event_id = 1`, `occurred_at_epoch_ms = 2`, `church_id = 3`, `name = 4`, `street_address = 5`, `city = 6`, `postal_code = 7`, `country_code = 8`, `contact_email = 9`, `locale = 10`) is new, with `EventRoutes.CHURCH_PUBLIC_IDENTITY_CHANGED_V1` | None | — |
| `EmailTemplateType.EMAIL_TEMPLATE_CHURCH_CONTACT_EMAIL_CONFIRMATION = 17` and `EMAIL_TEMPLATE_EMAIL_CHANGED_NOTICE = 18` | A `switch` expression over the enum with no `default` no longer compiles | Add the case, or a `default` that refuses a template the module has no mail for |

The event carries a church's whole public identity, not the change: the latest one is the truth. Its
contact e-mail is only ever one its holder confirmed from a link; empty, the consumer forgets the one it
held. The address travels in its parts, and the consumer that prints it composes the line, in the
church's `locale` (empty: the platform default).

| Event | Key (`EventRoutes`) | Published by | Consumed by |
|---|---|---|---|
| `ChurchPublicIdentityChangedEvent` | `CHURCH_PUBLIC_IDENTITY_CHANGED_V1` (`church.public-identity.changed.v1`) | church | communication |

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| deploy | Sets the dead-letter policy of communication's new queue, never bounded, before communication's image declares it |
| communication | Ships the templates of both new types; binds `CHURCH_PUBLIC_IDENTITY_CHANGED_V1` on a queue of its own and keeps one row per church, replaced only by an event with a later `occurred_at_epoch_ms` |
| church | Publishes it through the outbox, in the transaction of the change, under one aggregate key per church and with strictly increasing instants per church, and once for every church that existed before; only once communication's queue is bound, since the relay parks an unrouted event |
| members | Sends the notice to the address an account left under `EMAIL_TEMPLATE_EMAIL_CHANGED_NOTICE`, once communication has its template |

## Upgrading to 0.6.10

Added only: a module that adopts nothing keeps its answers byte for byte.

| Change in 0.6.10 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `AppointmentBookedEvent`, `AppointmentConfirmedEvent`, `AppointmentMovedEvent`, `AppointmentCancelledEvent` and `AppointmentReminderDueEvent` are new, with five `EventRoutes` constants | None | — |
| `ContractWireCompatibilityTest` accepts the `appointments` module in a routing key | None | — |

The five events come from a service that knows no project of its own: a space, a host and a booker are
opaque ids. Fields 3 to 21 are the same in all of them (the booking, its two time zones, the type's
title, the place), and each adds its own from 22: `previous_booking_id`, `previous_starts_at_epoch_ms`,
`previous_ends_at_epoch_ms` and `actor` on a move, `actor` and `reason_code` on a cancellation, `offset`
on a reminder. A vocabulary (`status`, `actor`, `reason_code`, `location_kind`) is an open string. None of
them carries the reason a booker gave, an address, a phone number or a language: the consumer resolves
those from the subject.

| Event | Key (`EventRoutes`) | `event_id` | Published by |
|---|---|---|---|
| `AppointmentBookedEvent` | `APPOINTMENTS_BOOKING_BOOKED_V1` (`appointments.booking.booked.v1`) | `appt:<bookingId>:booked` | appointments |
| `AppointmentConfirmedEvent` | `APPOINTMENTS_BOOKING_CONFIRMED_V1` (`appointments.booking.confirmed.v1`) | `appt:<bookingId>:confirmed` | appointments |
| `AppointmentMovedEvent` | `APPOINTMENTS_BOOKING_MOVED_V1` (`appointments.booking.moved.v1`) | `appt:<newBookingId>:moved` | appointments |
| `AppointmentCancelledEvent` | `APPOINTMENTS_BOOKING_CANCELLED_V1` (`appointments.booking.cancelled.v1`) | `appt:<bookingId>:cancelled` | appointments |
| `AppointmentReminderDueEvent` | `APPOINTMENTS_BOOKING_REMINDER_DUE_V1` (`appointments.booking.reminder-due.v1`) | `appt:<bookingId>:reminder:<offset>` | appointments |

The publisher stages each of them under the aggregate key `booking:<origin_booking_id>`, so the events of
one booking chain reach a consumer in order and a parked one blocks that chain alone.

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| deploy | Sets the dead-letter policy of the consumer's new queue, never bounded, before its image declares it |
| a consumer | Binds the five constants by name on a queue of its own, dedupes on `event_id`, and reads the shared fields from 3 to 21 whatever the message |
| appointments | Publishes through the outbox, in the transaction of the change, only once a consumer's queue is bound: the relay parks an unrouted event |

## Upgrading to 0.6.9

Added only: a module that adopts nothing keeps its answers byte for byte.

| Change in 0.6.9 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `ChurchActivatedEvent` (`event_id = 1`, `occurred_at_epoch_ms = 2`, `church_id = 3`) is new | None | — |

| Event | Key (`EventRoutes`) | Published by | Consumed by |
|---|---|---|---|
| `ChurchActivatedEvent` | `CHURCH_CHURCH_ACTIVATED_V1` (`church.church.activated.v1`) | church | billing |

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| deploy | Sets the dead-letter policy of billing's new queue, never bounded, before billing's image declares it |
| billing | Binds `CHURCH_CHURCH_ACTIVATED_V1` on a queue of its own and starts the church's trial from `occurred_at_epoch_ms`, or from the opening of billing when that comes later |
| church | Publishes it through the outbox, in the transaction that activates the church, with the activation instant as `occurred_at_epoch_ms`. Only once billing's queue is bound: the relay parks an unrouted event |

## Upgrading to 0.6.8

Added only: a module that adopts nothing keeps its answers byte for byte.

| Change in 0.6.8 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `GetSignInMethodsResponse.has_authenticator = 3`, optional | None; auth fills it when it adopts | Map it into `SignInMethods(hasPassword, linkedProviders, hasAuthenticator)`, `null` when absent |
| `EmailTemplateType.EMAIL_TEMPLATE_SENSITIVE_ACTION_CODE = 16` | A `switch` expression over the enum with no `default` no longer compiles | Add the case, or a `default` that refuses a template the module has no mail for |
| `PendingConfirmation` gains `challengeId`, `channel`, `maskedAddress`, `resendAvailableAt` and the `CODE_SENT` status | None: the fields are left out when null, so a link's body keeps its three fields | — |
| `RecentAuthRequired.linkedAccounts()`, `RecentAuthVerdict.CONFIRM_BY_EMAIL_CODE`, `Reason.SECOND_FACTOR_NOT_PRESENTED` | None: the verdict is only answered in the new mode; a `switch` over either enum without `default` must add the value | Add the case |
| `RecentAuthMetrics` counts refusals | A new series, `ef_recent_auth_refusals_total{reason}` | — |
| `PlatformEmailCodeAutoConfiguration` | Off until `ecclesiaflow.security.reauth.email-code.enabled=true` | See [linked accounts](#linked-accounts-confirmed-by-second-factor-or-e-mail-code-opt-in) |

## Upgrading to 0.6.7

The contracts of the rebuilt billing service, added only: a module that has moved and one that has not still
talk to each other, and nothing changes for an existing caller.

| Change in 0.6.7 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `ChurchService.CheckBillingRight` and `ChurchService.GetBillingProfile` are new RPCs, and `S2sScopeRegistry` lists every RPC of a bound service, implemented or not | church does not start: `s2s scope registry is incomplete` | Override them with `@S2sScopeRequired("ef:church:billing-right:read")` and `@S2sScopeRequired("ef:church:billing-profile:read")`, implemented or as stubs that answer `UNIMPLEMENTED` |
| `BillingCreditService`, `BillingEntitlementService`, `ChurchEntitlementChangedEvent`, `BillingNoticeEvent` and `ChurchOwnershipTransferredEvent` are new | None | — |
| `x-ef-platform-duty` is read beside `x-ef-surface: platform` | None: absent, a `platform` operation keeps moderation's couple | — |

| RPC | Served by | Called by | Scope |
|---|---|---|---|
| `BillingCreditService.ReserveCredits`, `CommitCredits`, `ReleaseCredits` | billing | communication | `ef:billing:credit:reserve` |
| `BillingCreditService.GetCreditBalance` | billing | communication | `ef:billing:credit:read` |
| `BillingEntitlementService.GetEntitlement` | billing | church, communication | `ef:billing:entitlement:read` |
| `ChurchService.CheckBillingRight` | church | billing | `ef:church:billing-right:read` |
| `ChurchService.GetBillingProfile` | church | billing | `ef:church:billing-profile:read` |
| `AuthService.GetSignInMethods` (existing) | auth | billing | `ef:auth:sign-in-methods:read` |
| `EmailService.SendEmail` (existing) | communication | billing | `ef:email:send` |

| Event | Key (`EventRoutes`) | Published by | Consumed by |
|---|---|---|---|
| `ChurchEntitlementChangedEvent` | `BILLING_ENTITLEMENT_CHANGED_V1` | billing | church, communication |
| `BillingNoticeEvent` | `BILLING_NOTICE_RAISED_V1` | billing | church |
| `ChurchOwnershipTransferredEvent` | `CHURCH_OWNERSHIP_TRANSFERRED_V1` | church | billing |
| `MemberContactsErasedEvent` (existing) | `MEMBERS_CONTACTS_ERASED` | members | billing, besides its current consumers |

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| auth | Declares the five new s2s scopes and `ef:billing:operate` in `provisioning/client-scopes.txt`; creates `ecclesiaflow-billing-backend` (client credentials, secret on stdin) with `ef:s2s`, `ef:church:billing-right:read`, `ef:church:billing-profile:read`, `ef:auth:sign-in-methods:read` and `ef:email:send`; gives `ecclesiaflow-communication-backend` the three billing scopes and `ecclesiaflow-church-backend` `ef:billing:entitlement:read`; adds the realm role `PLATFORM_BILLING` and gives `ef:billing:operate` to the client of the operations script only; updates `check-realm.reference.json` |
| deploy | `S2S_ALLOWED_AZP`: billing's list holds communication and church; church's, auth's and communication's gain `ecclesiaflow-billing-backend` |
| church | Serves the two RPCs: `CheckBillingRight` reads the stored `MANAGE_BILLING` row only; `GetBillingProfile` counts active memberships only. Binds `BILLING_ENTITLEMENT_CHANGED_V1` and `BILLING_NOTICE_RAISED_V1`, applies a snapshot only above the version it holds, rebuilds a missing one with `GetEntitlement`. Publishes `CHURCH_OWNERSHIP_TRANSFERRED_V1` only once billing's queue is bound: the relay parks an unrouted event and blocks the church's later events behind it |
| communication | Binds `BILLING_ENTITLEMENT_CHANGED_V1` like church; reserves SMS and top-up e-mail credits before a send, one reference per send attempt, and refuses the send when billing does not answer |
| billing | Serves both services with every RPC annotated; publishes its two events through the outbox; binds `MEMBERS_CONTACTS_ERASED` and `CHURCH_OWNERSHIP_TRANSFERRED_V1`; marks its operations `x-ef-surface: platform` with `x-ef-platform-duty: billing` |

## Upgrading to 0.6.6

The contracts of the in-app signup, added only: a module that has moved and one that has not still talk
to each other, and nothing changes for an existing caller.

| Change in 0.6.6 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `AuthService.IssuePasswordSetupAction` is a new RPC, and `S2sScopeRegistry` lists every RPC of a bound service, implemented or not | auth does not start: `s2s scope registry is incomplete` | Override it with `@S2sScopeRequired("ef:auth:token:issue")`, implemented or as a stub that answers `UNIMPLEMENTED` |
| `EmailTemplateType` gains `EMAIL_TEMPLATE_APP_SIGNUP_CODE = 15` | A `switch` expression over the enum with no `default` no longer compiles | Add the case, or a `default` that refuses a template the module has no mail for |

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| communication | Writes the FR and EN mails of template 15 and lists it in `TemplateResolver`. The code is in the body only, never in the subject, and never in a log line |
| auth | Implements `IssuePasswordSetupAction`: finds the Keycloak user by its address, or creates it enabled, its address verified, without a password, with the names and locale of the request; mints the action token only when the user holds no password, bound to `client_id` and `dpop_jkt`, single use, 300 s; `INVALID_ARGUMENT` for a `client_id` other than the two mobile clients or a malformed `dpop_jkt`. The realm needs nothing: `ecclesiaflow-members-backend` already carries `ef:auth:token:issue` and is in auth's `S2S_ALLOWED_AZP` |
| members | Calls it from the in-app signup only, once the code is verified; links `keycloak_user_id` in its own transaction; reads `password_already_set` as a finished signup. Sends template 15 only once communication serves it |

Read in each module's `main` before 0.6.6 was cut, not run: communication's `TemplateResolver` ends on a
`default` that refuses the new value; auth's `AuthGrpcServiceImpl` must gain the annotated override in the
same upgrade; members and church only call `AuthService`, and a generated stub answers `UNIMPLEMENTED`
for an RPC a test double does not override; none of them switches over `EmailTemplateType`.

## Upgrading to 0.6.3

The contracts of the official donation receipts, added only: a module that has moved and one that has
not still talk to each other, and nothing changes for an existing caller.

| Change in 0.6.3 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `MembersService.GetDonorIdentities` is a new RPC, and `S2sScopeRegistry` lists every RPC of a bound service, implemented or not | members does not start: `s2s scope registry is incomplete` | Override it with `@S2sScopeRequired("ef:members:donor-identity:read")`, implemented or as a stub that answers `UNIMPLEMENTED` |
| `EmailTemplateType` gains `EMAIL_TEMPLATE_RECEIPT_AVAILABLE = 13` and `EMAIL_TEMPLATE_RECEIPT_REPLACED = 14` | A `switch` expression over the enum with no `default` no longer compiles | Add the two cases, or a `default` that refuses a template the module has no mail for |
| `GetMemberProfileResponse` gains `email_locale = 10` | None: a members build that does not fill it sends it empty | — |

Read in each module's `main` before 0.6.3 was cut, not run: members compiles and its unit tests pass
(none builds the registry over the real service), but its context does not start until the RPC is
annotated; communication's `TemplateResolver` already ends on a `default` that refuses both values,
and its tests expect every value outside its list refused; auth, church and chat only call
`MembersService`, and a generated stub answers `UNIMPLEMENTED` for an RPC a test double does not
override.

Adopting it, in deploy order (each step ships before the next one uses it):

| Module | Does |
|---|---|
| auth | Declares `ef:members:donor-identity:read` in `provisioning/client-scopes.txt`; gives it and `ef:email:send` to `ecclesiaflow-church-backend` in `client-scope-assignments.txt`; updates `check-realm.reference.json` |
| deploy | Adds `ecclesiaflow-church-backend` to communication's `S2S_ALLOWED_AZP`; members' list already holds it |
| communication | Writes the FR and EN mails of templates 13 and 14 and lists them in `TemplateResolver`. They carry a link to the member's receipts, never the PDF or an amount |
| members | Implements `GetDonorIdentities`: at most 500 ids (`INVALID_ARGUMENT` above), one entry per distinct id, `FOUND`, `ERASED` for an anonymised person or `NOT_FOUND`, the other fields filled only for `FOUND`; no filter on `caller_church_id`, which only feeds its log and `members_donor_identity_disclosed_total`; `INVALID_ARGUMENT` for a `purpose` other than `TAX_RECEIPT`; `legacy_address` only when no structured address is stored. Fills `email_locale` with the language of the member's emails |
| church | Calls `GetDonorIdentities` from the receipt batch preparation only, with `purpose` `TAX_RECEIPT` and only the member ids of its own ledger; reads any status but `FOUND` as no identity; passes `email_locale` as `SendEmailRequest.locale`, left unset when empty (French); sends templates 13 and 14 only once communication serves them |

## Upgrading to 0.6.2

- The text input guard drops unsafe characters instead of refusing the body: a request that 0.6.1 answered
  400 `VALIDATION_ERROR` (code `UnsafeCharacters`) now reaches the delegate cleaned. `UnsafeTextException`
  and `UnsafeTextInputException` are gone; a module that matched them in its own
  `HttpMessageNotReadableException` handler drops that branch.

## Upgrading to 0.6.1

- Request bodies are guarded (see [Text input guard](#text-input-guard)): nothing to wire.

## Upgrading to 0.6.0

Read this before a module's pom moves to `0.6.0` from 0.5.x (0.5.1 added only the two-factor
contracts). The wire contracts only grew, so an upgraded module and one that has not moved still
talk to each other; what changes is inside the module that upgrades. 0.6.0 is a minor release that
is not drop-in: before 1.0.0, a breaking change bumps the minor and comes with a section like this one.

### What a bump alone changes

**It can stop the build, the tests or the startup.** Fix these in the same upgrade:

| Change in 0.6.0 | Effect on a module that adopts nothing | Fix |
|---|---|---|
| `AuthService.GetSignInMethods` and `ChurchService.CanModerateGroupContent` are new RPCs, and `S2sScopeRegistry` lists every RPC of a bound service, implemented or not | The module that serves the service does not start: `s2s scope registry is incomplete` | Override the RPC with `@S2sScopeRequired("ef:auth:sign-in-methods:read")` (auth) or `@S2sScopeRequired("ef:church:group-moderation:read")` (church), implemented or as a stub that answers `UNIMPLEMENTED` |
| `EmailTemplateType` gains values 9 to 12 | A `switch` expression over the enum with no `default` no longer compiles | Add the four cases, or a `default` that refuses a template the module has no mail for |
| `PlatformRestExceptionHandler`, on unless `ecclesiaflow.platform.web.errors.enabled=false`, answers three more exceptions: `ContentRejectedException` with 400 `CONTENT_REJECTED`, `IdempotencyKeyConflictException` with 422 `IDEMPOTENCY_CONFLICT`, `InvalidIdempotencyKeyException` with 400 `BAD_REQUEST` | A test that raises every exception the handler handles and holds each answer to the contract's `x-error-codes` fails on the pairs the contract lacks | Register `CONTENT_REJECTED` (400) and `IDEMPOTENCY_CONFLICT` (422) in `x-error-codes`; every registry already holds `BAD_REQUEST` (400). `RecentAuthExceptionHandler`, which answers `REAUTH_REQUIRED`, is a separate advice: add it to the sweep when the module adopts `@RecentAuthRequired` |
| The startup check of [surface authorization](#surface-authorization-openapi-x-ef-surface), below | A module whose security chain opens, to a caller without a token, a route that is neither a `security: []` operation nor a technical path (`/ws/**`, `/error`, `/actuator/**`, `/v3/api-docs/**`, `/swagger-ui.html`, `/swagger-ui/**`), or closes a `security: []` operation, does not start, in `log-only` too | Make the chain and the contract agree; the exception lists every route |
| Surface authorization, in `enforce` | A test that boots the context and calls an operation without `x-ef-surface` with a token lacking `SCOPE_ef:surface:full` gets 403: a MockMvc `jwt()` (default scope `read`), or a real token from a realm that does not grant the scope | Give the test token `SCOPE_ef:surface:full`, or mark the operation `x-ef-surface: member` when it is meant for the app |

**It refuses every token until the realm grants `ef:surface:full`.** Set
`ecclesiaflow.security.surface.mode=log-only` in the same release as the bump (see the surface
paragraph below).

Known cases when 0.6.0 was cut, from each module's unit tests (`mvn test`, no Docker; the tests that
boot a context were not run, so the startup checks in this section are not measured):
communication does not compile (`TemplateResolver`, its two `switch` expressions on
`EmailTemplateType`); auth fails `GrpcServerConfigTest.configuredServerEnforcesS2s` and church
`ChurchServiceGrpcControllerTest.theScopeRegistryAcceptsTheService`, on the RPC without an
annotation; church and chat fail `ErrorCodeRegistryTest.everyAnswerIsRegistered`, church on
`CONTENT_REJECTED` and chat on `CONTENT_REJECTED` and `IDEMPOTENCY_CONFLICT`; members compiles and
its unit tests pass. Read in the code, not run: once it compiles, communication still does not start,
because `provider-callbacks.yaml` declares no `security` while its `SecurityConfig` opens
`/internal/providers/ses/notifications` (give that operation `security: []` in the same upgrade); in
`enforce`, auth's `SecurityConfigurationIntegrationTest` and its two-factor realm tests would get 403.

**It starts by itself on a module that has the classes it needs:**

| Component | Active when | After a bare bump |
|---|---|---|
| API contract index (`PlatformApiContractAutoConfiguration`) | a servlet application | **On.** Reads `classpath*:api/*.yaml` at startup. The module does not start when a location matches no file, a file cannot be parsed, a path item, a parameter or a parameter schema uses a `$ref` that is not local (`#/…`), a key is repeated or two operations share a method and path. `ecclesiaflow.contract.locations` points at a contract kept elsewhere |
| Surface authorization (`SurfaceScopeAuthorizationAutoConfiguration`) | a servlet application with `JwtAuthenticationToken`, `WebInvocationPrivilegeEvaluator` and `DispatcherServlet` on the classpath | **On, in `enforce` mode** (see below) |
| Idempotency (`PlatformIdempotencyAutoConfiguration`) | always; `IdempotentCreator` needs one `PlatformTransactionManager`, the key resolver a servlet application | On, inert. It acts on an operation marked `x-ef-idempotency` only, and refuses to start on a mark that is misdeclared. A contract without the mark is untouched |
| Recent sign-in (`PlatformRecentAuthAutoConfiguration`) | a servlet application with `JwtAuthenticationToken`, `DispatcherServlet` and AspectJ on the classpath | On, inert. Nothing is guarded until a method carries `@RecentAuthRequired`; the module then declares a `SignInMethodsClient` and a `PendingConfirmationIssuer`, or does not start |
| E-mail code (`PlatformEmailCodeAutoConfiguration`) | a servlet application with `JdbcTemplate`, `JwtAuthenticationToken` and `DispatcherServlet` on the classpath, and `ecclesiaflow.security.reauth.email-code.enabled=true` | Off until the property is set; then a key, an `EmailCodeMailer`, a `ConfirmableGestures`, one transaction manager and a contract that agrees are required, or the module does not start |
| JWKS cache (`FaultTolerantJwkSource`, in the REST decoder) | `spring.security.oauth2.resourceserver.jwt.jwk-set-uri` set, `ecclesiaflow.rest.jwt.enabled` not `false`, no module `JwtDecoder` bean | On for a module that uses the shared decoder; a module with its own `JwtDecoder` is unchanged. Keys are still reloaded every 5 minutes, but a failed reload now keeps the last set for up to 24 hours instead of refusing every token, an unknown `kid` reloads at once (at most every 30 seconds), and a reload waits at most 2 seconds to connect and 2 to read. No property is required; a zero or negative duration refuses the startup |
| Term filter (`PlatformTermFilterAutoConfiguration`) | `ecclesiaflow.moderation.terms-file` is present | Off until the property is set. Present but blank, or naming a missing file, refuses the startup: bridge `${MODERATION_TERMS_FILE:}` only where the deploy always sets the variable |
| Traceparent filter (`PlatformTraceparentAutoConfiguration`) | a servlet application, `ecclesiaflow.platform.web.traceparent.enabled` not `false` | On. A valid `traceparent` header puts its trace id in the MDC as `traceId`; nothing shows until the log pattern prints it, and nothing else changes |
| Delayed retries (`PlatformDelayedRetryAutoConfiguration`) | the module declares a `DelayedRetryTopology` bean | Off; the signing advice is unchanged |

**Surface authorization refuses requests from the first start.** An operation without
`x-ef-surface` is console-only: a request whose token does not carry `ef:surface:full` gets the
module's 403, and so does one for a path outside the contract that is not technical (`/ws/**`,
`/error`, `/actuator/**`, `/v3/api-docs/**`, `/swagger-ui.html`, `/swagger-ui/**`). Requests without
a token and `security: []` operations are never ruled. A contract gains `x-ef-surface` only when the
module adopts it, so after a bare bump every operation that is not `security: []` is console-only,
and only a token carrying `ef:surface:full` passes. When 0.6.0 was cut no client of the realm was
granted that scope, so in `enforce` every token is refused, the web console's included. Set
`ecclesiaflow.security.surface.mode=log-only` in the same release as the bump, and keep it until the
realm grants `ef:surface:full` to the web client and the refusal log shows no web token: refusals
are then logged (`SURFACE: ⚠ Would refuse`), counted (`ef_surface_refused_total`) and let through,
and the contract is still read and checked at startup. No `ecclesiaflow.*` property turns the rule
off; only excluding `SurfaceScopeAuthorizationAutoConfiguration` does.

### What a module opts into, and how

| To use | Do | Documented in |
|---|---|---|
| A surface per operation | `x-ef-surface: member` or `platform` on the operation | [Surface authorization](#surface-authorization-openapi-x-ef-surface) |
| An idempotent creation | `x-ef-idempotency: required` on a POST, the optional `Idempotency-Key` header, `IdempotentCreator` in the service | [Idempotent creations](#idempotent-creations-openapi-x-ef-idempotency) |
| A recent sign-in before a gesture | `@RecentAuthRequired` on the method, a `SignInMethodsClient` and a `PendingConfirmationIssuer` | [Recent sign-in](#recent-sign-in-before-sensitive-gestures-recentauthrequired) |
| A code by e-mail for linked accounts | `linkedAccounts = SECOND_FACTOR_OR_EMAIL_CODE`, the property and key, an `EmailCodeMailer`, `ConfirmableGestures`, the DDL, `x-ef-reauth-linked` | [Linked accounts](#linked-accounts-confirmed-by-second-factor-or-e-mail-code-opt-in) |
| The term filter | `ecclesiaflow.moderation.terms-file`, bridged from `MODERATION_TERMS_FILE` | [Moderation term filter](#moderation-term-filter) |
| Delayed retries of an external effect | a `DelayedRetryTopology` bean per queue and `DelayedRetryMessageRecoverer` in the listener's retry interceptor | [Delayed retries](#delayed-retries-for-consumers-with-an-external-effect-opt-in) |
| Exact bindings | the `EventRoutes` constant of each key, never a wildcard | [Contracts](#grpc-and-domain-event-contracts) |
| The trace id in the logs | `%X{traceId}` in the log pattern | [Trace id](#trace-id-in-the-logs) |
| Other key reload timings | `ecclesiaflow.rest.jwt.jwks.*` | [REST decoder](#rest-resource-server-decoder) |

## Consuming the library (downstream modules)

The artifact is published on **GitHub Packages**, in two flavours:

| Flavour | Coordinates | Published |
|---|---|---|
| **Release** | `com.ecclesiaflow:ecclesiaflow-platform-core:X.Y.Z` | From a `vX.Y.Z` tag. Immutable. |
| **Snapshot** | `com.ecclesiaflow:ecclesiaflow-platform-core:X.Y.Z-SNAPSHOT` | On every push to `main`, replacing the previous build. |

A module pins a released `X.Y.Z`; a `-SNAPSHOT` is for iterating locally (see
[Local development against an unreleased lib](#local-development-against-an-unreleased-lib)).
Publish this library before a module that needs a change in it: the module's build resolves the
pinned version from GitHub Packages.

### Maven settings (consumer side)

In the consumer's `pom.xml`:

```xml
<repositories>
  <repository>
    <id>github-platform-core</id>
    <name>GitHub Packages — ecclesiaflow-platform-core</name>
    <url>https://maven.pkg.github.com/GYOM15/ecclesiaflow-platform-core</url>
    <releases><enabled>true</enabled></releases>
    <snapshots><enabled>true</enabled></snapshots>
  </repository>
</repositories>

<dependencies>
  <dependency>
    <groupId>com.ecclesiaflow</groupId>
    <artifactId>ecclesiaflow-platform-core</artifactId>
    <version>X.Y.Z</version>  <!-- a released version (a vX.Y.Z tag); a -SNAPSHOT only while iterating locally -->
  </dependency>
</dependencies>
```

Authentication is via `~/.m2/settings.xml` (local builds) or via
`actions/setup-java` with `server-id: github-platform-core` (CI).
Required token scope: `read:packages`.

### Local development against an unreleased lib

When iterating on platform-core itself, use `mvn install` to publish to your
local `~/.m2`:

```bash
mvn -DskipTests install
```

Consumers then resolve the local snapshot before reaching GitHub Packages.

---

## Releasing the library (maintainers)

### Branch CI

`.github/workflows/ci.yml` runs `mvn -B verify` (unit tests, the Testcontainers integration tests
and the coverage gate) on every push to a `feature/**` or `fix/**` branch and on every pull request
to `main`. It publishes nothing. `main` itself is verified by `snapshot.yml` before it publishes.

### Snapshots (continuous integration)

Every push to `main` triggers `.github/workflows/snapshot.yml`, which publishes
the SNAPSHOT version currently declared in `pom.xml` to GitHub Packages.

Workflow:

1. Open a PR from a `feature/` or `fix/` branch → `main`
2. Merge to `main`
3. Snapshot is automatically published as `X.Y.Z-SNAPSHOT`
4. Consumers declaring that version pick it up on their next build

### Releases (tagged)

Releases are immutable, semver-pinned versions consumed by production code.

```bash
# 1. Make sure pom version is set to the release (no -SNAPSHOT)
mvn -B versions:set -DnewVersion=X.Y.Z -DgenerateBackupPoms=false
git commit -am "Release X.Y.Z"

# 2. Tag and push
git tag vX.Y.Z
git push origin vX.Y.Z      # triggers .github/workflows/release.yml

# 3. Bump pom back to the next SNAPSHOT for ongoing dev
mvn -B versions:set -DnewVersion=X.Y.(Z+1)-SNAPSHOT -DgenerateBackupPoms=false
git commit -am "Bump to X.Y.(Z+1)-SNAPSHOT"
git push origin main
```

`.github/workflows/release.yml` refuses a tag whose commit does not declare
that exact version in `pom.xml` (a SNAPSHOT pom included), and any version that
is not `X.Y.Z`. It also accepts a manual `workflow_dispatch` with a custom
`version` input if you need to publish out-of-band; that path sets the pom
version itself.

### Semver discipline

| Change kind | Bump |
|---|---|
| Bug fix, doc, internal refactor | patch (`0.3.0 → 0.3.1`) |
| New backward-compatible feature | minor (`0.3.0 → 0.4.0`) |
| Breaking change in any public API, before `1.0.0` | minor (`0.5.2 → 0.6.0`), with an Upgrading section in this README |
| Breaking change in any public API, from `1.0.0` | major (`1.2.0 → 2.0.0`) |

Public API = anything under `com.ecclesiaflow.platform.*` that consumers
import (interceptors, properties, beans declared by auto-configurations,
events records).

---

## Local build commands

```bash
mvn test                # unit tests, no Docker
mvn clean verify        # adds the *IntegrationTest classes and the 90% line and branch gate
mvn clean install       # verify + install to ~/.m2 (for local consumers)
mvn -DskipTests install # install without tests (when iterating on consumers)
```

The integration tests start PostgreSQL, Redis, RabbitMQ and SeaweedFS with Testcontainers, so
`verify` and `install` need Docker.

The build runs `protoc-gen-grpc-java`. For gRPC 1.65.1 its `osx-aarch_64` artifact is an x86_64
executable, so on Apple silicon it runs only under Rosetta 2 (`softwareupdate --install-rosetta`);
without it, `protoc` reports `protoc-gen-grpc-java: program not found or is not executable`.
`-DprotocPluginExecutable=<path>` points the build at another `protoc-gen-grpc-java` 1.65.1
executable instead. The modules compile no `.proto` and are not affected.

## License

MIT
