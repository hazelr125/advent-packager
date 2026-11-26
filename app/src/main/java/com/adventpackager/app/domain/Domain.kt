package com.adventpackager.app.domain

import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class CalendarMode { RECEIVED, DRAFT }
enum class PackageType { FULL, DELTA }
enum class TileSlotStatus { LOCKED, UNLOCKABLE_TODAY, OPENED, COMING_SOON }

data class AdventCalendar(
    val id: String, val creatorId: String, val mode: CalendarMode, val title: String,
    val authorName: String, val year: Int, val daysCount: Int, val themeToken: String,
    val latestRevision: Int, val createdAtMs: Long, val updatedAtMs: Long,
)
data class CalendarTile(
    val calendarId: String, val day: Int, val payload: TilePayload, val teaserHint: String?,
    val updatedAtMs: Long, val lastExportedRevision: Int?,
)
data class TileUserState(
    val calendarId: String, val day: Int, val openedAtMs: Long? = null,
    val solvedAtMs: Long? = null, val redeemedAtMs: Long? = null,
)

@Serializable
sealed interface TilePayload {
    @Serializable @SerialName("text_letter")
    data class TextLetter(val title: String, val body: String) : TilePayload
    @Serializable @SerialName("photo_note")
    data class PhotoNote(val title: String, val body: String, val mediaPath: String? = null) : TilePayload
    @Serializable @SerialName("voucher")
    data class Voucher(val title: String, val body: String, val terms: String = "") : TilePayload
    @Serializable @SerialName("riddle_gate")
    data class RiddleGate(
        val title: String, val prompt: String, val salt: String, val answerHash: String,
        val revealBody: String, val revealMediaPath: String? = null,
    ) : TilePayload
    /** Written by newer app versions; shown as a friendly placeholder. */
    data class UnsupportedTile(val rawType: String) : TilePayload
}

sealed interface AppError {
    data class ArchiveCorrupt(val detail: String) : AppError
    data class ZipSecurityViolation(val detail: String) : AppError
    data class UnsupportedSchemaVersion(val version: Int) : AppError
    data object StorageFull : AppError
}
sealed interface DomainResult<out T> {
    data class Ok<T>(val value: T) : DomainResult<T>
    data class Err(val error: AppError) : DomainResult<Nothing>
}

fun interface ClockProvider { fun today(): LocalDate }
object SystemClockProvider : ClockProvider { override fun today(): LocalDate = LocalDate.now() }
class FixedClockProvider(var date: LocalDate) : ClockProvider { override fun today() = date }

object UnlockEvaluator {
    fun tileDate(year: Int, day: Int): LocalDate = LocalDate.of(year, 12, day)

    /** Catch-up friendly: any tile whose date has passed can be opened. */
    fun status(year: Int, day: Int, tile: CalendarTile?, state: TileUserState?, today: LocalDate): TileSlotStatus = when {
        tile == null -> TileSlotStatus.COMING_SOON
        state?.openedAtMs != null -> TileSlotStatus.OPENED
        !today.isBefore(tileDate(year, day)) -> TileSlotStatus.UNLOCKABLE_TODAY
        else -> TileSlotStatus.LOCKED
    }
}

object AnswerHasher {
    fun normalize(s: String) = s.trim().lowercase(Locale.ROOT).replace(Regex("\\\\s+"), " ")
    fun hash(salt: String, answer: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt:${normalize(answer)}".toByteArray())
            .joinToString("") { "%02x".format(it) }
    fun matches(salt: String, answer: String, expectedHex: String): Boolean =
        MessageDigest.isEqual(hash(salt, answer).toByteArray(), expectedHex.lowercase(Locale.ROOT).toByteArray())
}

object DeltaMergePolicy {
    fun shouldUpdateMetadata(incomingRevision: Int, latestRevision: Int) = incomingRevision >= latestRevision
    fun shouldUpsertTile(incomingUpdatedAt: Long, existingUpdatedAt: Long?) =
        existingUpdatedAt == null || incomingUpdatedAt >= existingUpdatedAt
}
