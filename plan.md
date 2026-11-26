# Plan: Offline `.advent` Packager

## Rules
1. Contract changes go into `spec.md` first, then code.
2. Each phase ends with passing `./gradlew testDebugUnitTest` (plus ktlint/detekt).
3. Write tests first for domain rules and security guards.
4. Phase 5 UI follows spec.md section 4.4 (UI spec supplied, gate satisfied).

## Phase 0: Scaffold
- [ ] Kotlin Android project (minSdk 26, targetSdk 35, Compose, Room+KSP, serialization, WorkManager, DataStore, Coil).
- [ ] `dependenciesInfo` off; ktlint + detekt; package skeleton; LICENSE; `fastlane/metadata/android/en-US/` stub.
- [ ] Manifest: no INTERNET, FileProvider, `.advent` VIEW filter.
- Gate: `assembleDebug ktlintCheck detekt` pass.

## Phase 1: Domain (TDD)
- [ ] Models: AdventCalendar, CalendarTile, TileUserState, CalendarMode, PackageType, TileSlotStatus.
- [ ] `TilePayload` sealed interface (4 types + UnsupportedTile).
- [ ] `DomainResult`/`AppError`; `ClockProvider` (System + Fixed).
- [ ] `UnlockEvaluator`, `AnswerHasher`, `DeltaMergePolicy`.
- [ ] Repository interfaces: CalendarReader, CalendarImporter, DraftEditor, ArchiveEngine.
- Gate: domain tests pass.

## Phase 2: Persistence
- [ ] Room entities, DAOs, `@Transaction` merge.
- [ ] DataStore: creatorId UUID, notification prefs.
- [ ] `LocalMediaStore` (staging-to-commit, cleanup on delete).
- [ ] Repository implementations.
- Gate: Room tests (cascade, merge keeps user state, idempotent import).

## Phase 3: Archive & media
- [ ] `ManifestSerializer` (ignoreUnknownKeys, polymorphic).
- [ ] `ZipSecurityGuard`, `SafeZipUnpacker`, `SafeZipPacker` (FULL/DELTA).
- [ ] `ImageWebpCompressor`.
- Gate: round-trip and security tests pass.

## Phase 4: Use cases, ViewModels, intents
- [ ] Import/Export/OpenTile/SubmitRiddle/RedeemVoucher/DeleteCalendar use cases.
- [ ] `AppContainer`; 5 ViewModels with UiState/UiEvent.
- [ ] MainActivity import intent, ShareSheetHelper, `DailyUnlockWorker`.
- Gate: ViewModel flow tests (create, export, import, unlock, delta, merge).

## Phase 5: UI (spec 4.4 supplied)
Theme, Library, CalendarGrid, TileViewer, CreatorStudio, TileEditor, ImportConfirmation. Gate: manual two-device run and accessibility check (48dp targets, font scaling).

## Phase 6: Release
- [ ] `assembleRelease`, APK < 10MB, no INTERNET, no trackers.
- [ ] Fastlane metadata, tag v1.0.0, submit to IzzyOnDroid and F-Droid.

## v1.1 backlog
VoiceNote, ShortVideo, ScratchOff, MiniQuiz, SideQuest, LocationPin, RecipeCard, SongDedication.

## Progress
| Phase | Status |
| :-- | :-- |
| 0 | Code written, needs first Gradle run |
| 1 | Code written, needs first Gradle run |
| 2 | Code written, needs first Gradle run |
| 3 | Code written, needs first Gradle run |
| 4 | Code written, needs first Gradle run |
| 5 | Code written, needs device check |
| 6 | Not started |
