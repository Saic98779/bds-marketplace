# BDS Marketplace: End-to-End Flow

This document describes how the BDS (Business Development Services) Marketplace works from start to finish: who uses it, how accounts are verified, how services are published, and how a purchaser goes from an RFQ to a completed and rated engagement.

All behaviour described here comes from `bds-backend` (a single Spring Boot application). Deployment is covered separately in [DEPLOYMENT.md](DEPLOYMENT.md).

## Contents

1. [The big picture](#1-the-big-picture)
2. [Actors, roles and permissions](#2-actors-roles-and-permissions)
3. [System architecture](#3-system-architecture)
4. [Registration and verification](#4-registration-and-verification)
5. [Login, sessions and passwords](#5-login-sessions-and-passwords)
6. [Service catalogue: listings and moderation](#6-service-catalogue-listings-and-moderation)
7. [Discovery: the public catalogue](#7-discovery-the-public-catalogue)
8. [RFQ (Request for Quotation)](#8-rfq-request-for-quotation)
9. [Quotations](#9-quotations)
10. [Evaluation and selection](#10-evaluation-and-selection)
11. [Work order and engagement](#11-work-order-and-engagement)
12. [Feedback and ratings](#12-feedback-and-ratings)
13. [Queries, grievances and disputes](#13-queries-grievances-and-disputes)
14. [Notifications and audit](#14-notifications-and-audit)
15. [Scheduled background jobs](#15-scheduled-background-jobs)
16. [Administrator functions](#16-administrator-functions)
17. [Reference numbers](#17-reference-numbers)
18. [API map](#18-api-map)

---

## 1. The big picture

The marketplace connects **purchasers** (MSMEs, startups, associations and others who need business services) with **service providers** (consultants, CA firms, legal firms, technology companies, training institutions and others). A **platform administrator** verifies participants, moderates content and handles escalations.

```mermaid
flowchart LR
    subgraph Onboarding
        A[Seller registers] --> B[Admin verifies seller]
        C[Buyer registers] --> D[Admin verifies buyer<br/>or auto-approve]
    end
    subgraph Catalogue
        B --> E[Seller creates service listing]
        E --> F[Admin moderates listing]
        F --> G[Listing visible in public catalogue]
    end
    subgraph Procurement
        D --> H[Buyer browses catalogue]
        G --> H
        H --> I[Buyer creates and publishes RFQ]
        I --> J[Invited sellers submit quotations]
        J --> K[Buyer compares and accepts one quotation]
        K --> L[Engagement created]
        L --> M[Work order issued and acknowledged]
        M --> N[Seller works and delivers]
        N --> O[Buyer confirms delivery]
        O --> P[Buyer rates the seller]
    end
    P -.updates rating.-> G
```

In one sentence: **verify → list → discover → RFQ → quote → select → work order → deliver → confirm → rate.**

---

## 2. Actors, roles and permissions

There are three roles (`common/security/Role.java`). Each role has a default set of fine-grained permissions (`common/security/Permission.java`). Administrators can add or remove permissions per user.

| Role | Who | Default permissions |
|---|---|---|
| **SELLER** | Service provider | `LISTING_PUBLISH` (create/publish listings), `RFQ_RESPOND` (view RFQs, submit quotations), `ENGAGEMENT_MANAGE` (work orders and engagements) |
| **BUYER** | Purchaser (MSME, startup, etc.) | `RFQ_CREATE`, `QUOTATION_EVALUATE` (compare/accept quotations), `FEEDBACK_SUBMIT` |
| **ADMIN** | Platform staff | Granted individually: `ADMIN_DASHBOARD`, `SELLER_VERIFY`, `BUYER_MANAGE`, `USER_ADMIN`, `CATALOG_MANAGE`, `LISTING_MODERATE`, `RFQ_MONITOR`, `GRIEVANCE_MANAGE`, `FEEDBACK_MANAGE`, `REPORT_VIEW`, `AUDIT_VIEW`, `SETTINGS_MANAGE` |

Permissions are carried in the JWT as `PERM_<NAME>` authorities, so revoking e.g. `LISTING_PUBLISH` from a seller immediately hides their listings from the catalogue (see [§4.5](#45-seller-to-catalogue-sync)).

---

## 3. System architecture

```mermaid
flowchart TB
    FE[bds-frontend<br/>React SPA behind nginx] -- /api --> EDGE
    subgraph bds-backend [bds-backend - one Spring Boot app]
        EDGE[EdgeSecurityFilter<br/>rate limit + headers] --> JWT[JwtAuthenticationFilter]
        JWT --> AUTH[auth module<br/>users, profiles, OTP,<br/>verification, documents]
        JWT --> CAT[catalog module<br/>categories, listings,<br/>moderation]
        JWT --> PROC[procurement module<br/>RFQ, quotations, engagements,<br/>work orders, queries, feedback]
        JWT --> NOTIF[notification module<br/>notifications, templates,<br/>audit log, settings]
        AUTH <-->|IdentityClient / CatalogClient| CAT
        PROC -->|clients| AUTH
        PROC -->|clients| CAT
        AUTH & CAT & PROC -->|NotificationClient| NOTIF
    end
    bds-backend --> DB[(Oracle DB)]
    bds-backend --> FS[(File storage<br/>BDS_STORAGE_ROOT)]
    NOTIF --> SMTP[SMTP server]
```

Key points:

- **Monolith with modules.** `auth`, `catalog`, `procurement` and `notification` are packages inside one app. They talk to each other through small client classes in `common/client` (`IdentityClient`, `CatalogClient`, `NotificationClient`). `ModuleCalls` runs each cross-module call in its own transaction (`REQUIRES_NEW`), so a failure in, say, sending a notification cannot roll back the business operation that triggered it.
- **Request pipeline.** `EdgeSecurityFilter` applies per-IP rate limits (default 60/min for `/api/v1/auth/**`, 1200/min for the rest) and sets security headers. Then the JWT filter authenticates the request, and `@PreAuthorize` / `CurrentUser.require(Permission)` enforce authorisation.
- **Public endpoints** (no token): `/api/v1/auth/public-key`, `otp/send`, `register/**`, `login`, `login/verify`, `refresh`, `password/forgot`, `password/reset`, `meta`, plus everything under `/api/v1/public/**`.
- **Data protection.** Email, mobile and PAN are encrypted at rest (`EncryptedStringConverter`) and looked up through keyed hashes ("blind indexes"), so uniqueness checks work without storing plaintext. Passwords can additionally be RSA-encrypted by the browser in transit (`TransportCrypto`, key from `/auth/public-key`).
- **Standard response envelope.** Every endpoint returns `ApiResponse` (`success`, `data`, `message`); errors go through `GlobalExceptionHandler`.

---

## 4. Registration and verification

### 4.1 Seller (service provider) self-registration

```mermaid
sequenceDiagram
    actor S as Seller
    participant API as bds-backend
    actor A as Admin (SELLER_VERIFY)

    S->>API: POST /auth/otp/send {target: email, purpose: REGISTRATION}
    API-->>S: OTP sent (5-minute expiry)
    S->>API: POST /auth/register/seller (multipart: profile + documents + emailOtp)
    Note over API: Checks: declaration accepted, password policy,<br/>OTP valid, email/mobile/PAN unique
    API->>API: Create User (SELLER, PENDING_VERIFICATION, ref SLR…)<br/>+ SellerProfile + stored documents
    API-->>S: "Application SLR… is pending verification"
    API->>A: Notification NEW_SELLER_APPLICATION
    A->>API: Review profile, download/verify documents
    alt Everything in order
        A->>API: POST /admin/users/{id}/approve
        API->>API: Status ACTIVE, default seller permissions,<br/>re-verification due in 12 months, sync to catalogue
        API-->>S: ACCOUNT_APPROVED
    else Something missing
        A->>API: POST /admin/users/{id}/request-info
        API-->>S: ACCOUNT_INFO_REQUESTED (status INFO_REQUESTED)
        S->>API: Upload documents / update profile / POST /sellers/me/verification/resubmit
    else Not eligible
        A->>API: POST /admin/users/{id}/reject
        API-->>S: ACCOUNT_REJECTED (cannot log in)
    end
```

The seller profile captures organisation name, constitution, PAN, GSTIN, Udyam number, address, provider type, service categories, expertise, industries, experience, team size, geographic coverage, delivery modes and an introduction.

**Mandatory documents** (checked when the admin approves a self-registered seller):

| Always | If provider type is *not* Individual Consultant | If Individual Consultant | If GSTIN given | If Udyam number given |
|---|---|---|---|---|
| PAN | Registration certificate | Professional credential | GST certificate | Udyam certificate |

If a mandatory document is missing, approval is blocked with "Mandatory documents missing … Request additional information from the applicant."

### 4.2 Buyer (purchaser) self-registration

Same OTP-first flow via `POST /auth/register/buyer` (JSON, no documents). The buyer profile captures organisation, constitution, purchaser type (Micro/Small/Medium/Startup/…), PAN, GSTIN, Udyam, industry sector and address.

- If `BDS_BUYER_AUTO_APPROVE=true`, the buyer becomes `ACTIVE` immediately with default buyer permissions.
- Otherwise the buyer is `PENDING_VERIFICATION` and admins with `BUYER_MANAGE` are notified to approve.

### 4.3 Admin-created accounts

Admins with `USER_ADMIN` can create sellers (`POST /admin/users/sellers`), buyers (`/buyers`) and other admins (`/admins`). These accounts:

- are `ACTIVE` immediately (sellers skip the document check),
- get a generated temporary password, emailed to the user and returned once to the admin,
- are flagged `mustChangePassword`.

### 4.4 Account status lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING_VERIFICATION: self-registration
    [*] --> ACTIVE: admin-created / buyer auto-approve
    PENDING_VERIFICATION --> ACTIVE: approve
    PENDING_VERIFICATION --> INFO_REQUESTED: request-info
    PENDING_VERIFICATION --> REJECTED: reject
    INFO_REQUESTED --> ACTIVE: approve
    INFO_REQUESTED --> REJECTED: reject
    ACTIVE --> SUSPENDED: suspend
    SUSPENDED --> ACTIVE: activate
    REJECTED --> ACTIVE: activate
    DEACTIVATED --> ACTIVE: activate
```

Every transition is written to `VerificationRecord` (who, when, from → to, remarks) and the audit log. Users in `REJECTED` or `DEACTIVATED` cannot log in; admins must be `ACTIVE` to log in. Pending sellers/buyers *can* log in to view status and complete their profile, but the permission checks keep them out of marketplace actions until approved.

### 4.5 Seller-to-catalogue sync

The catalogue keeps its own lightweight copy of each seller (`CatalogSeller`). Whenever a seller's status or permissions change, `SellerSyncService` pushes `active = (status == ACTIVE && has LISTING_PUBLISH)` to the catalogue. If that call fails, the user is marked `catalogSyncPending` and a job retries every minute. A listing is public **only if** it is `APPROVED` **and** its seller is active, so suspending a seller instantly hides all their services.

---

## 5. Login, sessions and passwords

```mermaid
sequenceDiagram
    actor U as User
    participant API as bds-backend
    U->>API: GET /auth/public-key (optional RSA key for password encryption)
    U->>API: POST /auth/login {username: email or mobile, password, portal}
    alt Wrong password
        API-->>U: 401 Invalid credentials (5 failures → locked 15 min)
    else Login OTP enabled (default)
        API-->>U: {otpRequired: true, challengeToken}
        U->>API: POST /auth/login/verify {challengeToken, otp}
        API-->>U: accessToken (30 min) + refreshToken (7 days) + profile
    else Login OTP disabled
        API-->>U: accessToken + refreshToken + profile
    end
    U->>API: Any API call with Authorization: Bearer <accessToken>
    U->>API: POST /auth/refresh {refreshToken} (rotates the refresh token)
    U->>API: POST /auth/logout {refreshToken}
```

- `portal` must match the user's role (a seller cannot sign in on the buyer portal).
- Refresh tokens are stored hashed and **rotated** on every refresh. Reusing an already-revoked refresh token revokes all of that user's sessions (theft detection).
- **Forgot password:** `POST /auth/password/forgot` → OTP by email → `POST /auth/password/reset`. This unlocks the account and revokes all sessions. The forgot endpoint answers the same way whether or not the user exists.
- **Change password:** `POST /auth/password/change` (must differ from the current one).
- Admins can reset a user's password (`/admin/users/{id}/reset-password`) or unlock an account (`/unlock`).
- `BDS_EXPOSE_OTP=true` returns the OTP in API responses for testing; it must be `false` in production once email works.

---

## 6. Service catalogue: listings and moderation

### 6.1 Taxonomy

Admins with `CATALOG_MANAGE` maintain **categories** and **subcategories** (`/admin/categories`). A category can declare extra mandatory listing fields (e.g. `experienceYears`, `indicativeFee`, `methodology`, `subcategory`) and can be activated or deactivated. Listings can only be created in active categories.

### 6.2 Creating a listing (seller)

An active seller with `LISTING_PUBLISH` creates a service via `POST /seller/services`:

- title, category/subcategory, short and full description, scope of work, deliverables, methodology,
- target industries, delivery mode (`ONLINE`, `ONSITE`, `HYBRID`), service locations/state/district,
- experience, estimated duration, indicative fee and pricing model (`FIXED_FEE`, `PER_DAY`, `PER_MONTH`, `PER_ASSIGNMENT`, `HOURLY`, `CUSTOM_QUOTATION`), tags,
- up to 10 attachments (brochures, samples).

The listing starts as `DRAFT` (ref `SVC…`). Submitting for approval (`/submit` or `submit: true`) validates that scope of work, deliverables, location (for non-online services) and the category's mandatory fields are filled in, then notifies admins with `LISTING_MODERATE`.

### 6.3 Listing lifecycle

```mermaid
stateDiagram-v2
    [*] --> DRAFT: seller creates
    DRAFT --> SUBMITTED: seller submits
    DRAFT --> [*]: seller deletes (drafts only)
    SUBMITTED --> UNDER_REVIEW: admin start-review
    SUBMITTED --> APPROVED: admin approve
    UNDER_REVIEW --> APPROVED: admin approve
    SUBMITTED --> REJECTED: admin reject
    UNDER_REVIEW --> REJECTED: admin reject
    SUBMITTED --> CORRECTION_REQUESTED: admin request-correction
    UNDER_REVIEW --> CORRECTION_REQUESTED: admin request-correction
    CORRECTION_REQUESTED --> SUBMITTED: seller edits and resubmits
    REJECTED --> SUBMITTED: seller resubmits
    APPROVED --> SUBMITTED: seller edits a live listing (re-moderation)
    APPROVED --> FLAGGED: admin flag
    FLAGGED --> APPROVED: admin approve
    FLAGGED --> CORRECTION_REQUESTED: admin request-correction
    APPROVED --> DEACTIVATED: seller or admin deactivate
    DEACTIVATED --> SUBMITTED: seller resubmits
```

Notes:

- **Editing an approved listing sends it back to `SUBMITTED`**, so every published change is re-moderated.
- An admin can approve only if the seller is active.
- Admins can also create a listing on behalf of an active seller (`POST /admin/services`) and approve it in one step, and can mark listings as **featured**.
- Every step is recorded in `ListingModeration` (history visible to the seller and admin) and the seller is notified (`LISTING_APPROVED`, `LISTING_REJECTED`, `LISTING_CORRECTION`, `LISTING_DEACTIVATED`).

---

## 7. Discovery: the public catalogue

No login is needed for these endpoints (`/api/v1/public/**`):

| What | Endpoint |
|---|---|
| Category tree | `GET /public/categories`, `/public/categories/{id}` |
| Search services (keyword, category, delivery mode, location, fee, …) | `GET /public/services` |
| Service detail (increments view count) | `GET /public/services/{id}` |
| Provider directory and profile | `GET /public/providers`, `/public/providers/{sellerId}` |
| Provider reviews and rating summary | `GET /public/reviews/sellers/{sellerId}`, `/summary` |
| Headline statistics | `GET /public/catalog/stats` |
| Public platform settings | `GET /public/settings` |

Only `APPROVED` listings from active sellers appear. A buyer who finds a service can start an RFQ directly from it (see `sourceListingId` below), which also counts as an **enquiry** on that listing.

---

## 8. RFQ (Request for Quotation)

### 8.1 Creating and publishing

An active buyer with `RFQ_CREATE` calls `POST /buyer/rfqs` with the title, category/subcategory, requirements, budget range, submission deadline, attachments and a **distribution mode**:

| Distribution mode | Who receives the RFQ |
|---|---|
| `SELECTED` | Providers the buyer picks (up to 25). If created from a listing (`sourceListingId`), that listing's seller is added automatically. |
| `RECOMMENDED` | The system invites active providers matching the category/subcategory (falls back to category only if the subcategory has no matches). |
| `ADMIN_ASSISTED` | The RFQ goes to admins (`RFQ_MONITOR`), who pick providers via `POST /admin/rfqs/{id}/invite`. |

Validation: min budget ≤ max budget; deadline at least 1 hour and at most 180 days away; at least one provider unless admin-assisted; only approved, active providers can be invited.

The RFQ starts as `DRAFT` (ref `RFQ…`, editable). On publish:

- `SELECTED` / `RECOMMENDED` → `PUBLISHED`, invited sellers get `RFQ_INVITATION`.
- `ADMIN_ASSISTED` → `SUBMITTED`; becomes `PUBLISHED` when an admin invites providers.

While open, the buyer can invite more providers, **extend the deadline**, add attachments, cancel or close.

### 8.2 RFQ lifecycle

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> PUBLISHED: publish (selected / recommended)
    DRAFT --> SUBMITTED: publish (admin-assisted)
    SUBMITTED --> PUBLISHED: admin invites providers
    PUBLISHED --> RESPONSES_RECEIVED: first quotation submitted
    PUBLISHED --> UNDER_EVALUATION: buyer opens a quotation
    RESPONSES_RECEIVED --> UNDER_EVALUATION: buyer opens a quotation / saves comparison / deadline passes
    PUBLISHED --> NO_RESPONSE: deadline passes with no quotations
    NO_RESPONSE --> PUBLISHED: deadline extended
    UNDER_EVALUATION --> RESPONSES_RECEIVED: deadline extended
    PUBLISHED --> PROVIDER_SELECTED: quotation accepted
    RESPONSES_RECEIVED --> PROVIDER_SELECTED: quotation accepted
    UNDER_EVALUATION --> PROVIDER_SELECTED: quotation accepted
    UNDER_EVALUATION --> EXPIRED: no selection 60 days after deadline
    PROVIDER_SELECTED --> CLOSED: delivery confirmed / buyer closes
    SUBMITTED --> CANCELLED
    PUBLISHED --> CANCELLED
    RESPONSES_RECEIVED --> CANCELLED
    UNDER_EVALUATION --> CANCELLED
    PUBLISHED --> CLOSED: buyer closes
    RESPONSES_RECEIVED --> CLOSED: buyer closes
    UNDER_EVALUATION --> CLOSED: buyer closes
```

Cancelling or closing an RFQ without a selection rejects all live quotations.

### 8.3 Seller side of an invitation

Each invitation has its own status: `INVITED` → `VIEWED` (when the seller opens it) → `RESPONDED` (quotation submitted) or `DECLINED` (`POST /seller/rfqs/{id}/decline`, buyer notified). Sellers see RFQs in their inbox at `GET /seller/rfqs`. Invited sellers who have not responded get a reminder 24 hours before the deadline.

---

## 9. Quotations

### 9.1 Preparing and submitting

```mermaid
sequenceDiagram
    actor S as Seller
    participant API as bds-backend
    actor B as Buyer
    S->>API: POST /seller/rfqs/{rfqId}/quotations (DRAFT)
    S->>API: PUT /seller/quotations/{id} (edit draft), POST …/attachments
    S->>API: POST /seller/quotations/{id}/submit
    Note over API: RFQ must be PUBLISHED/RESPONSES_RECEIVED<br/>and before the deadline
    API->>API: Quotation SUBMITTED (ref + version 1),<br/>invitation RESPONDED, RFQ → RESPONSES_RECEIVED
    API-->>B: QUOTATION_RECEIVED
```

A quotation contains line items or a professional fee, taxes and other expenses (total), validity date, timelines, terms, and any deviations from the requested scope (a description is required if there are deviations). One quotation per seller per RFQ.

### 9.2 Revisions and clarifications

- Before the deadline the seller can revise a submitted quotation; each revision needs a "what changed" note and creates a new `QuotationVersion`.
- The buyer can **request clarification** (`/buyer/quotations/{id}/request-clarification`). The seller may then revise **even after the deadline**, and the quotation becomes `REVISED`.
- Both parties can view the version history and download a **PDF** of the quotation.
- The seller can **withdraw** at any point before acceptance.

### 9.3 Quotation lifecycle

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> SUBMITTED: submit
    SUBMITTED --> UNDER_REVIEW: buyer opens it
    REVISED --> UNDER_REVIEW: buyer opens it
    SUBMITTED --> SUBMITTED: seller revises before deadline
    UNDER_REVIEW --> CLARIFICATION_REQUESTED: buyer asks
    CLARIFICATION_REQUESTED --> REVISED: seller revises
    UNDER_REVIEW --> SHORTLISTED: buyer shortlists
    SHORTLISTED --> UNDER_REVIEW: un-shortlist
    UNDER_REVIEW --> ACCEPTED: buyer accepts
    SHORTLISTED --> ACCEPTED: buyer accepts
    UNDER_REVIEW --> REJECTED: buyer rejects / another quote accepted / RFQ cancelled
    SHORTLISTED --> REJECTED
    DRAFT --> WITHDRAWN: seller withdraws
    UNDER_REVIEW --> WITHDRAWN: seller withdraws
    UNDER_REVIEW --> EXPIRED: validity lapses / RFQ expires
```

(Any "live" state — `SUBMITTED`, `UNDER_REVIEW`, `CLARIFICATION_REQUESTED`, `REVISED`, `SHORTLISTED` — can be accepted, rejected, withdrawn or expire; the diagram shows the main paths.)

Buyers never see `DRAFT` or `WITHDRAWN` quotations, and sellers never see each other's quotations.

---

## 10. Evaluation and selection

1. **List quotations** for an RFQ, sorted by total amount: `GET /buyer/rfqs/{id}/quotations`.
2. **Compare side by side**: `GET /buyer/rfqs/{id}/comparison` shows price breakdown, timelines, deviations, provider rating, version and shortlist status.
3. **Weighted scoring** (optional): `POST /buyer/rfqs/{id}/comparison` saves evaluation criteria (weights must total 100) and a score per quotation per criterion. This moves the RFQ to `UNDER_EVALUATION`.
4. **Export** the comparison as a report: `GET /buyer/rfqs/{id}/comparison/export`.
5. **Shortlist / reject / ask for clarification** on individual quotations.
6. **Accept** one quotation: `POST /buyer/quotations/{id}/accept`.

On acceptance (only if the RFQ is still evaluable, the quotation is still valid and the seller is still active):

- the quotation becomes `ACCEPTED`, the RFQ `PROVIDER_SELECTED`,
- all other live quotations become `REJECTED` and their sellers are notified,
- an **Engagement** is created in status `SELECTED`, and both parties get `ENGAGEMENT_CREATED`.

---

## 11. Work order and engagement

### 11.1 Work order

Before work starts, the buyer issues a formal **work order** (with reference number, start/end dates and optionally an uploaded PDF).

```mermaid
sequenceDiagram
    actor S as Seller
    participant API as bds-backend
    actor B as Buyer
    opt Seller asks for a work order
        S->>API: POST /seller/engagements/{id}/work-order-request
        API-->>B: WORK_ORDER_REQUESTED (work order REQUESTED)
        alt Buyer declines
            B->>API: POST /buyer/work-orders/{id}/decline
            API-->>S: WORK_ORDER_DECLINED
        end
    end
    B->>API: POST /buyer/work-orders/{id}/issue<br/>or POST /buyer/engagements/{id}/work-order (direct)
    API->>API: Work order ISSUED, engagement → ENGAGEMENT_INITIATED
    API-->>S: WORK_ORDER_ISSUED
    S->>API: POST /seller/work-orders/{id}/acknowledge
    API-->>B: WORK_ORDER_ACKNOWLEDGED
```

Work order statuses: `REQUESTED` → `ISSUED` → `ACKNOWLEDGED`, or `REQUESTED` → `DECLINED`. Only one issued work order per engagement.

### 11.2 Execution and delivery

```mermaid
sequenceDiagram
    actor S as Seller
    participant API as bds-backend
    actor B as Buyer
    S->>API: POST /seller/engagements/{id}/start
    API-->>B: ENGAGEMENT_STARTED (IN_PROGRESS)
    loop During the work
        S->>API: POST …/progress {percent, note} (cannot go backwards)
        API-->>B: ENGAGEMENT_PROGRESS
        S->>API: POST …/documents (either party can upload)
    end
    S->>API: POST /seller/engagements/{id}/deliver {message}
    API-->>B: ENGAGEMENT_DELIVERED (DELIVERED)
    B->>API: POST /buyer/engagements/{id}/confirm-delivery
    alt delivered = true
        API->>API: Engagement COMPLETED, RFQ CLOSED
        API-->>S: DELIVERY_CONFIRMED
        API-->>B: FEEDBACK_REQUESTED
    else delivered = false (remarks required)
        API->>API: Back to IN_PROGRESS (90%),<br/>HIGH-priority query ticket opened automatically
        API-->>S: DELIVERY_DISPUTED
    end
```

### 11.3 Engagement lifecycle

```mermaid
stateDiagram-v2
    [*] --> SELECTED: quotation accepted
    SELECTED --> ENGAGEMENT_INITIATED: work order issued
    ENGAGEMENT_INITIATED --> IN_PROGRESS: seller starts
    IN_PROGRESS --> DELIVERED: seller delivers
    DELIVERED --> COMPLETED: buyer confirms
    DELIVERED --> IN_PROGRESS: buyer does not accept delivery
    SELECTED --> DISPUTED: either party disputes
    ENGAGEMENT_INITIATED --> DISPUTED
    IN_PROGRESS --> DISPUTED
    DELIVERED --> DISPUTED
    DISPUTED --> IN_PROGRESS: resume (dispute settled)
    SELECTED --> CANCELLED: buyer cancels
    IN_PROGRESS --> CANCELLED: buyer cancels
    DISPUTED --> CANCELLED: buyer cancels
    COMPLETED --> [*]
```

Only the buyer (or an admin) can cancel; sellers cannot. Every status change, progress update, note and document is kept as an `EngagementUpdate` timeline.

---

## 12. Feedback and ratings

After an engagement is `COMPLETED` with delivery confirmed, the buyer submits feedback once: `POST /buyer/engagements/{id}/feedback`.

- An overall **star rating** plus answers to the active feedback questionnaire (`GET /buyer/feedback/questions`). Question types are `RATING`, `YES_NO` and `TEXT`; mandatory ones must be answered. Admins with `FEEDBACK_MANAGE` maintain the questions.
- The seller's **average rating and review count** are recalculated and pushed to both the identity module (provider profile) and the catalogue (listing cards, comparison screen).
- The seller is notified (`FEEDBACK_RECEIVED`) and can see reviews at `GET /seller/reviews`.
- Reviews are public at `/public/reviews/sellers/{id}`. Admins can hide a review (`PUT /admin/reviews/{id}/visibility`), which also recalculates the rating.

---

## 13. Queries, grievances and disputes

### 13.1 Queries (between buyer and seller)

Either party can raise a **query** tied to a specific context: an RFQ, quotation, work order or engagement (`POST /queries`). The other party is notified and the two exchange messages and attachments on the ticket.

```mermaid
stateDiagram-v2
    [*] --> OPEN: raised
    OPEN --> RESPONDED: other party replies
    RESPONDED --> OPEN: raiser replies
    OPEN --> RESOLVED: raiser marks resolved
    RESPONDED --> RESOLVED
    RESOLVED --> REOPENED: raiser reopens
    REOPENED --> RESOLVED
    OPEN --> ESCALATED: either party escalates
    RESPONDED --> ESCALATED
    REOPENED --> ESCALATED
    ESCALATED --> RESOLVED: admin resolves
    RESOLVED --> CLOSED: raiser closes
    ESCALATED --> CLOSED: admin closes
```

Admins only step in once a query is **escalated** (they are notified via `GRIEVANCE_MANAGE`).

### 13.2 Grievances (about the platform)

Sellers and buyers raise platform-level issues via `POST /grievances`. These start directly as `ESCALATED` and go straight to admins with `GRIEVANCE_MANAGE`.

### 13.3 Engagement disputes

Either party can mark an active engagement as `DISPUTED` with a reason; the other party is notified. Once settled, `resume` returns it to `IN_PROGRESS`. Rejecting a delivery automatically opens a high-priority query (see [§11.2](#112-execution-and-delivery)).

---

## 14. Notifications and audit

Every significant event calls `NotificationClient`:

- **In-app notifications** — stored per user with a category (`REGISTRATION`, `VERIFICATION`, `LISTING`, `RFQ`, `QUOTATION`, `WORK_ORDER`, `ENGAGEMENT`, `FEEDBACK`, `QUERY`, `SECURITY`) and a deep link (e.g. `/buyer/rfqs/42`). Users read them via `GET /notifications`, `/notifications/unread-count`, `POST /notifications/{id}/read`, `/read-all`.
- **Email** — sent if the template has email enabled, mail is configured (`BDS_MAIL_ENABLED`) and the user has not turned off email alerts (`PUT /auth/me/preferences`).
- **Templates** — each event code (e.g. `QUOTATION_RECEIVED`) maps to an editable `NotificationTemplate` with `{placeholders}`. Admins with `SETTINGS_MANAGE` edit or disable them at `/admin/notification-templates`.
- **Role broadcasts** — "notify all admins who hold permission X" (e.g. new listings go to everyone with `LISTING_MODERATE`).
- **Audit log** — logins, account changes, listing actions, RFQ/quotation/engagement actions, report exports and so on are written to `AuditLog`. Admins with `AUDIT_VIEW` can search and export it (`/admin/audit-logs`).

---

## 15. Scheduled background jobs

| Job | Frequency | What it does |
|---|---|---|
| RFQ deadline processing (`ProcurementScheduler.processDeadlines`) | every 5 min | Open RFQs past their deadline → `UNDER_EVALUATION` (if quotes exist) or `NO_RESPONSE`, buyer notified. RFQs still under evaluation 60 days after the deadline → `EXPIRED` and their live quotations expire. Quotations past their validity date → `EXPIRED`, seller notified. |
| Deadline reminders (`sendReminders`) | every 5 min | Invited sellers who haven't responded get `RFQ_DEADLINE_REMINDER` when the deadline is within 24 hours (once per invitation). |
| Seller catalogue sync retry | every 1 min | Retries pending seller status syncs to the catalogue. |
| Refresh-token purge | hourly | Deletes expired refresh tokens. |

---

## 16. Administrator functions

| Area | Permission | Endpoints (under `/api/v1/admin`) |
|---|---|---|
| Dashboard and stats | `ADMIN_DASHBOARD` | `/identity/stats`, `/catalog/stats`, `/procurement/stats`, `/system/health` |
| Seller verification | `SELLER_VERIFY` | `/users?role=SELLER`, `/users/{id}/approve`, `reject`, `request-info`, `suspend`, `activate`, document download/verify, featured providers |
| Buyer management | `BUYER_MANAGE` | Same user actions for buyers |
| User administration | `USER_ADMIN` | Create sellers/buyers/admins, edit permissions, reset password, unlock |
| Taxonomy | `CATALOG_MANAGE` | `/categories`, subcategories, activate/deactivate |
| Listing moderation | `LISTING_MODERATE` | `/services`, `start-review`, `approve`, `reject`, `request-correction`, `flag`, `deactivate`, `featured`, create on behalf |
| Procurement monitoring | `RFQ_MONITOR` | `/rfqs`, `/rfqs/{id}/invite` (admin-assisted), recommended sellers, comparison, `/quotations`, `/engagements` |
| Grievances | `GRIEVANCE_MANAGE` | `/queries` (escalated), reply, resolve, close |
| Feedback | `FEEDBACK_MANAGE` | `/feedback-questions`, `/reviews`, review visibility |
| Reports | `REPORT_VIEW` | Seller, buyer, service catalogue, RFQ, quotation, engagement and grievance reports (exportable) |
| Audit | `AUDIT_VIEW` | `/audit-logs`, `/audit-logs/export` |
| Settings | `SETTINGS_MANAGE` | `/notification-templates`, `/settings` |

An admin cannot suspend their own account or remove their own `USER_ADMIN` permission. On first startup, `BootstrapInitializer` creates the platform administrator (`BDS_ADMIN_EMAIL` / `BDS_ADMIN_PASSWORD`) and, if `BDS_DEMO_USERS=true`, demo sellers, buyers and listings.

---

## 17. Reference numbers

| Prefix | Entity |
|---|---|
| `SLR` | Seller account |
| `PUR` | Purchaser (buyer) account |
| `ADM` | Administrator account |
| `SVC` | Service listing |
| `RFQ` | Request for quotation |

Quotations, work orders and engagements also carry their own numbers (`quotationNumber`, `workOrderNumber`, `engagementNumber`) shown in notifications and PDFs.

---

## 18. API map

Base path `/api/v1`. Interactive docs: `/swagger-ui.html` (spec at `/v3/api-docs`).

| Prefix | Audience | Purpose |
|---|---|---|
| `/auth/**` | Everyone | OTP, register, login, refresh, logout, passwords, `me` |
| `/public/**` | Anonymous | Categories, services, providers, reviews, stats, settings |
| `/sellers/me/**` | Seller | Profile, verification status, documents |
| `/buyers/me/**` | Buyer | Profile |
| `/seller/services/**` | Seller | Own listings |
| `/seller/**` | Seller | Dashboard, RFQ inbox, quotations, work orders, engagements, reviews |
| `/buyer/**` | Buyer | Dashboard, RFQs, quotations, comparison, work orders, engagements, feedback |
| `/queries/**`, `/grievances` | Buyer, seller | Query tickets and grievances |
| `/notifications/**` | Any logged-in user | In-app notifications |
| `/services/{id}/attachments/**`, `/documents/**` | Authorised parties | File downloads |
| `/admin/**` | Admin | Everything in [§16](#16-administrator-functions) |

Ready-made request payloads for every step are in [`bds-backend/api-tests/payloads.md`](bds-backend/api-tests/payloads.md), and `bds-backend/api-tests/ui_flow_test.py` exercises the API calls behind every frontend page using the same payloads the React forms send.
