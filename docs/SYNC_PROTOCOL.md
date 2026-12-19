# DGS ZME PTW — Unified Offline-First Sync & Signed Dataset Protocol (Items 41 & 42)

This contract defines the single HTTPS server interface consumed identically by **Android (`app/`)** and **Web (`web/`)**.

## 1. Sync Endpoints (Item 41)

All requests require `https://` (loopback, private RFC1918, and link-local hosts are rejected by both clients).

### `GET /sync/pull?since=<epochMs>&deviceId=<id>`
Returns deltas modified after `since`:

```json
{
  "serverVersion": 42,
  "serverTimeMs": 1766120400000,
  "records": [
    {
      "id": "pmt_001",
      "entityType": "permit",
      "updatedAtMs": 1766120350000,
      "actorRole": "SUPERVISOR",
      "deviceId": "tablet-north-02",
      "deleted": false,
      "payloadJson": "{...}"
    }
  ]
}
```

### `POST /sync/push`
Submits local outbox deltas:

```json
{
  "deviceId": "android-ab12cd34",
  "baseVersion": 41,
  "records": [ ... ]
}
```

Response:

```json
{
  "accepted": 3,
  "serverVersion": 43,
  "serverTimeMs": 1766120405000
}
```

### Conflict Resolution (Deterministic LWW)
Implemented identically in `SecurityEngine.mergeSyncRecords` (Android) and `mergeSyncRecords` (Web):
1. Newer `updatedAtMs` wins (Last-Write-Wins).
2. Exact timestamp tie → higher role rank wins (`SUPERVISOR > EDITOR > VIEWER`).
3. Remaining tie → lexicographically greater `deviceId` wins.
4. Losing payloads are **never silently dropped**; they are appended to the client conflict log for Supervisor review.

---

## 2. Signed `plant_data.json` Manifest (Item 42)

Distributed via an `https://` endpoint or imported as an offline `.json` bundle:

```json
{
  "schemaVersion": "1.0.0",
  "datasetVersion": "1.1.0",
  "issuedAt": "2026-12-18T12:00:00Z",
  "payloadSha256": "<64 lowercase hex chars>",
  "signatureDerB64": "<Base64 ASN.1 DER ECDSA P-256 SHA-256 signature>",
  "payloadJson": "<raw JSON string matching plant_data.schema.json>"
}
```

Canonical signed message:
```
<schemaVersion>|<datasetVersion>|<issuedAt>|<lowercase payloadSha256>
```

Both clients verify:
1. Trusted X.509 SPKI ECDSA P-256 public key is configured by a Supervisor.
2. `datasetVersion >= currentDatasetVersion` (anti-downgrade).
3. `SHA-256(payloadJson) == payloadSha256`.
4. Valid `ECDSA P-256 / SHA-256` signature over the canonical message.
5. `payloadJson` passes `DatasetValidator` before application.

---

## 3. Interoperable Encrypted Backup Envelope (Item 43)

File extension: `.ptwenc` (JSON text), interchangeable between Android and Web:

```json
{
  "format": "dgs-zme-ptw-backup",
  "version": 1,
  "kdf": "PBKDF2-SHA256",
  "iterations": 100000,
  "saltB64": "<16 random bytes Base64>",
  "ivB64": "<12 random bytes Base64>",
  "cipherB64": "<AES-256-GCM ciphertext + 128-bit auth tag Base64>",
  "createdAtMs": 1766120400000
}
```
