# KistGuard Security Specification (Phase 0 — Payload-First TDD)

## 1. Data Invariants

1. **Retailer Isolation (PII Protection)**: Every `/retailers/{retailerId}` and `/devices/{deviceId}` document contains PII (`customerName`, `customerPhone`, `imei1`, `supportPhone`). Only the verified authenticated owner (`request.auth.uid == ownerId && request.auth.token.email_verified == true`) may `get`, `list`, `create`, `update`, or `delete` their own documents.
2. **Master Gate for Subcollections**: `/devices/{deviceId}/payments/{paymentId}` and `/devices/{deviceId}/commands/{commandId}` MUST verify via `get()` that the parent `/devices/{deviceId}` exists and is owned by `request.auth.uid`.
3. **Terminal State Lock (NOC Released)**: Once a device reaches `policyStatus == 'released'` and `enrollmentStatus == 'released'`, no further lock/warning/restriction updates or new payments are permitted on that device or its synced `/devicePolicies/{policyToken}`.
4. **Immutable Ledger & Audit**: Payments and Commands subcollections are append-only (`allow update, delete: if false;`) so EMI financial records and lock audit trails cannot be tampered with.
5. **Temporal & Identity Integrity**: All `createdAt`, `paidAt`, `issuedAt` timestamps on create and `updatedAt` timestamps on update MUST equal `request.time`. `ownerId`, `id`, `activationKey`, `policyToken`, and `createdAt` are immutable after creation.
6. **Zero-PII Device Policy Sync**: `/devicePolicies/{policyToken}` contains NO customer PII. Single-document `get` requires a valid cryptographic `policyToken` (`size() >= 24 && size() <= 64`), `list` is strictly owner-scoped (`resource.data.ownerId == request.auth.uid`), and writes are strictly owner-only with schema validation and atomic parent verification (`existsAfter` / `exists`).

## 2. The "Dirty Dozen" Adversarial Payloads (Must Return PERMISSION_DENIED)

1. **Identity Spoofing on Device Create**: Attacker UID `attacker_1` writes `/devices/dev_1` with `ownerId: "victim_retailer"`.
2. **Shadow / Ghost Field Injection**: Owner writes `/devices/dev_1` including extra field `isAdminBypass: true`.
3. **Unverified Email Write**: Authenticated user with `email_verified: false` tries to create a `/retailers/{uid}` profile.
4. **Cross-Retailer PII Read**: Retailer B tries to `get` or `list` Retailer A's `/devices/{deviceId}`.
5. **ID Poisoning**: Owner tries to write `/devices/<1500-char-invalid-id>` with special characters.
6. **Client Timestamp Forgery**: Owner creates `/devices/dev_1` with backdated `createdAt` instead of `request.time`.
7. **Immutable Field Tampering**: Owner updates `/devices/dev_1` attempting to change `imei1` or `policyToken` or `ownerId`.
8. **Value Poisoning on Whitelisted Update**: Owner updates `/devices/dev_1` setting `policyStatus: "hacked_status"` or `lockMessage` > 280 chars.
9. **Terminal State Resurrection**: Owner attempts to lock a device whose `existing().policyStatus == 'released'`.
10. **Orphaned Payment Write**: Attacker attempts to create `/devices/nonexistent_dev/payments/pay_1` without a valid parent device owned by them.
11. **Audit Log Tampering**: Owner attempts to `update` or `delete` an existing `/devices/dev_1/commands/cmd_1` or `/payments/pay_1`.
12. **Blanket Scraping on Device Policies**: Unauthenticated user or Retailer B tries to `list` `/devicePolicies` without scoping to `ownerId == request.auth.uid`.
