# Spec: Offline `.advent` Packager (Android, F-Droid)

## 1. Overview
Offline, no-account, FOSS Android app to create, share, import and open 12/24-day Advent calendars as `.advent` files (ZIP with `manifest.json` + `media/`).
- **Viewer:** import calendars from several senders, browse the grid, unlock a tile when `deviceDate >= tileDate` (catch-up friendly).
- **Studio:** create a draft, fill days over time, preview on a simulated date, export FULL or DELTA `.advent` via Share Sheet.
- **Delta updates:** a delta file merges new/updated tiles into an existing calendar and never resets opened/solved/redeemed state.
- **v1.0 tiles:** `text_letter`, `photo_note`, `voucher`, `riddle_gate`. Schema is ready for v1.1 types, which fall back to `UnsupportedTile` when unknown.
- No `INTERNET` permission, no Play Services/Firebase/analytics, no broad storage permission.

## 2. Principles
- Clean Architecture: `domain/` is pure Kotlin (no `android.*`).
- Separate sender content (`tiles`) from recipient state (`tile_user_state`).
- `sealed interface TilePayload` (kotlinx.serialization, discriminator `type`).
- ViewModels expose `StateFlow<UiState>` and take `UiEvent` (UDF).
- Inject `ClockProvider` (never call `LocalDate.now()` in domain) and dispatchers.
- Imports are untrusted: fail closed, stage then commit atomically, idempotent.
- Typed errors: `DomainResult<T>` + `AppError` (`ArchiveCorrupt`, `ZipSecurityViolation`, `UnsupportedSchemaVersion`, `StorageFull`). No `!!`.

## 3. Packages
`com.adventpackager.app`: `domain/{model,repository,usecase,service}`, `data/{local/{db,prefs,storage},archive,media,repository}`, `worker/`, `di/` (manual AppContainer), `ui/{state,viewmodel,screens}`.

## 4. Contracts

### 4.1 Archive (schemaVersion 1)
```
x.advent (ZIP): manifest.json (<=2MB) + media/<name>.(webp|jpg|png|m4a|ogg|mp4)
```
```json
{"schemaVersion":1,"packageType":"FULL|DELTA","revision":1,
 "calendarId":"uuid","creatorId":"uuid","title":"","authorName":"",
 "year":2026,"daysCount":24,"themeToken":"default","exportedAtEpochMs":0,
 "tiles":[{"day":1,"updatedAtEpochMs":0,"teaserHint":null,
   "payload":{"type":"photo_note","title":"","body":"","mediaPath":"media/day_01.webp"}}]}
```
Payloads (v1.0):
- `text_letter`: title, body
- `photo_note`: title, body, mediaPath
- `voucher`: title, body, terms
- `riddle_gate`: title, prompt, salt, answerHash, revealBody, revealMediaPath?

Unknown `payload.type` becomes `UnsupportedTile(rawType)`. Unknown `schemaVersion` is rejected.

**Answer hashing:** normalize `trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")`, hash `SHA-256("$salt:$normalized")` as hex, compare with `MessageDigest.isEqual`.

### 4.2 Room DB
- `calendars`: calendar_id PK, creator_id, mode (RECEIVED|DRAFT), title, author_name, year, days_count (12|24), theme_token, latest_revision, created_at_ms, updated_at_ms.
- `tiles` PK(calendar_id, day), FK cascade: payload_type, payload_json, teaser_hint?, media_local_uri?, updated_at_ms, last_exported_revision?.
- `tile_user_state` PK(calendar_id, day), FK cascade: opened_at_ms?, solved_at_ms?, redeemed_at_ms?, interaction_json?.

**Merge rules:**
1. New calendarId: insert calendar and tiles.
2. Existing calendarId: update metadata only if `incoming.revision >= latest_revision`. Upsert a tile only if `incoming.updatedAt >= existing.updatedAt`, replacing only that tile's media.
3. Never touch `tile_user_state`. Missing days show `COMING_SOON`.
4. Re-importing the same file changes nothing.

Tile slot status: `LOCKED`, `UNLOCKABLE_TODAY`, `OPENED`, `COMING_SOON`.

### 4.3 Android
- `ACTION_VIEW` filter for `.advent` (content/file) plus an in-app Import button (`OpenDocument`).
- Export to `cacheDir/exports/`, share via `FileProvider` (`ACTION_SEND`), optional `CreateDocument` save. Purge cache on startup.
- `DailyUnlockWorker` (WorkManager, daily, opt-in `POST_NOTIFICATIONS`) posts "Day N is ready to open".
- Media stored in `filesDir/calendars/<id>/media/`; deleting a calendar removes DB rows and the folder.

### 4.4 UI
Reference: festive paper-cut Christmas style (red background, deep green accents, white rounded cards, script headings, doodle illustrations, snow, leaf cut-outs). Light theme only.

**Tokens**
| Token | Value |
| :-- | :-- |
| Red (background) | `#D9534F` |
| Red dark (labels, numbers) | `#C0392B` |
| Green (buttons, accents) | `#0F8A64` |
| Paper (sheet) / Card | `#F7F7F7` / `#FFFFFF` |
| Ink (text) | `#3A3A3A` |
| Glow (script highlight) | `#FFE8B0` |
| Card radius / Button | 20dp / fully rounded pill |
| Script font | Sacramento (OFL, bundled) |
| Body font | Montserrat (OFL, bundled) |

**Screens:** Onboarding (envelope + tree, "Start"), Library (import banner + 2-col calendar cards), CalendarGrid (3-col day cards, preview switch), TileViewer (white sheet, red section labels, green action), CreatorStudio (create form, fill days, share FULL/DELTA), TileEditor (type pills, fields, green Save), ImportConfirmation (dialog).

**Rules:** 48dp minimum touch targets, content descriptions on day cards and images, no network-loaded assets. ViewModels: `LibraryViewModel`, `CalendarGridViewModel` (preview date), `TileViewerViewModel`, `CreatorStudioViewModel`, `TileEditorViewModel`.

## 5. Dependencies
Kotlin 2.x, coroutines, kotlinx-serialization-json, Compose + Material3 + Navigation, Room (KSP), DataStore, Coil 3 (local only), WorkManager, JUnit, coroutines-test, Turbine. Set `dependenciesInfo { includeInApk=false; includeInBundle=false }`. minSdk 26, targetSdk 35.

## 6. Security limits
- **Zip Slip:** `dest.canonicalPath.startsWith(staging.canonicalPath + File.separator)`.
- **Zip bomb:** count bytes while streaming. Max 100 entries, manifest 2MB, 150MB total uncompressed.
- **mediaPath** must match `^media/[a-zA-Z0-9_-]+\.(webp|jpg|png|m4a|ogg|mp4)$`.
- **Photos:** max edge 1600px, WebP q80, off main thread.
- Target full archive < 30MB. Clean staging in `finally`.

## 7. Tests
- Domain: UnlockEvaluator (Nov 30, Dec 1, Dec 24/25, catch-up, preview clock), AnswerHasher, DeltaMergePolicy.
- Archive: round-trip FULL/DELTA, Zip Slip, zip bomb, bad JSON, bad schema, unknown payload.
- Room in-memory: cascade, delta merge keeps user state, idempotent import.
- ViewModels (Turbine): create, export, import, unlock, delta, merge.

## 8. Commands
`./gradlew assembleDebug` | `testDebugUnitTest` | `ktlintCheck detekt lintDebug` | `assembleRelease`

## 9. Standards
ktlint + detekt, KDoc on domain interfaces and security guards, Conventional Commits, never commit keystores. No Base64 media in JSON, no network libs, no telemetry.
