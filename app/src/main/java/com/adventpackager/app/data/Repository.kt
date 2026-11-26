package com.adventpackager.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.adventpackager.app.domain.*
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Entity(tableName = "calendars")
data class CalendarEntity(
    @PrimaryKey val calendarId: String, val creatorId: String, val mode: String, val title: String,
    val authorName: String, val year: Int, val daysCount: Int, val themeToken: String,
    val latestRevision: Int, val createdAtMs: Long, val updatedAtMs: Long,
)

@Entity(
    tableName = "tiles", primaryKeys = ["calendarId", "day"],
    foreignKeys = [ForeignKey(CalendarEntity::class, ["calendarId"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
)
data class TileEntity(
    val calendarId: String, val day: Int, val payloadType: String, val payloadJson: String,
    val teaserHint: String?, val updatedAtMs: Long, val lastExportedRevision: Int?,
)

@Entity(
    tableName = "tile_user_state", primaryKeys = ["calendarId", "day"],
    foreignKeys = [ForeignKey(CalendarEntity::class, ["calendarId"], ["calendarId"], onDelete = ForeignKey.CASCADE)],
)
data class UserStateEntity(
    val calendarId: String, val day: Int, val openedAtMs: Long?, val solvedAtMs: Long?,
    val redeemedAtMs: Long?, val interactionJson: String?,
)

@Dao
interface AdventDao {
    @Query("SELECT * FROM calendars ORDER BY updatedAtMs DESC") fun calendars(): Flow<List<CalendarEntity>>
    @Query("SELECT * FROM calendars WHERE calendarId = :id") suspend fun calendar(id: String): CalendarEntity?
    @Query("SELECT * FROM calendars WHERE calendarId = :id") fun observeCalendar(id: String): Flow<CalendarEntity?>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putCalendar(c: CalendarEntity)
    @Query("DELETE FROM calendars WHERE calendarId = :id") suspend fun deleteCalendar(id: String)
    @Query("SELECT * FROM tiles WHERE calendarId = :id") fun tiles(id: String): Flow<List<TileEntity>>
    @Query("SELECT * FROM tiles WHERE calendarId = :id") suspend fun tilesOnce(id: String): List<TileEntity>
    @Query("SELECT * FROM tiles WHERE calendarId = :id AND day = :day") suspend fun tile(id: String, day: Int): TileEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putTile(t: TileEntity)
    @Query("SELECT * FROM tile_user_state WHERE calendarId = :id") fun states(id: String): Flow<List<UserStateEntity>>
    @Query("SELECT * FROM tile_user_state WHERE calendarId = :id AND day = :day")
    suspend fun state(id: String, day: Int): UserStateEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putState(s: UserStateEntity)
    @Query("UPDATE tiles SET lastExportedRevision = :rev WHERE calendarId = :id AND day IN (:days)")
    suspend fun markExported(id: String, days: List<Int>, rev: Int)
}

@Database(entities = [CalendarEntity::class, TileEntity::class, UserStateEntity::class], version = 1, exportSchema = false)
abstract class AdventDb : RoomDatabase() { abstract fun dao(): AdventDao }

object ImageWebpCompressor {
    /** Max edge 1600px, WebP q80. Call off the main thread. */
    fun compress(context: Context, source: Uri, dest: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return false
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 3200) sample *= 2
        val bmp = context.contentResolver.openInputStream(source)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return false
        val scale = 1600f / maxOf(bmp.width, bmp.height)
        val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        dest.parentFile?.mkdirs()
        val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        return dest.outputStream().use { out.compress(fmt, 80, it) }
    }
}

data class StagedImport(val manifest: ManifestDto, val stagingDir: File, val isUpdate: Boolean)
data class TileView(val tile: CalendarTile?, val state: TileUserState?, val day: Int)

class AdventRepository(private val ctx: Context, private val clock: ClockProvider) {
    private val db = Room.databaseBuilder(ctx, AdventDb::class.java, "advent.db").build()
    private val dao = db.dao()
    private val root get() = File(ctx.filesDir, "calendars")
    fun mediaRoot(id: String) = File(root, id)

    private fun CalendarEntity.toDomain() = AdventCalendar(calendarId, creatorId, CalendarMode.valueOf(mode), title,
        authorName, year, daysCount, themeToken, latestRevision, createdAtMs, updatedAtMs)
    private fun TileEntity.toDomain() = CalendarTile(calendarId, day, ManifestSerializer.payloadFromString(payloadJson),
        teaserHint, updatedAtMs, lastExportedRevision)
    private fun UserStateEntity.toDomain() = TileUserState(calendarId, day, openedAtMs, solvedAtMs, redeemedAtMs)

    fun calendars(): Flow<List<AdventCalendar>> = dao.calendars().map { l -> l.map { it.toDomain() } }
    fun calendar(id: String): Flow<AdventCalendar?> = dao.observeCalendar(id).map { it?.toDomain() }
    fun tiles(id: String): Flow<List<CalendarTile>> = dao.tiles(id).map { l -> l.map { it.toDomain() } }
    fun states(id: String): Flow<List<TileUserState>> = dao.states(id).map { l -> l.map { it.toDomain() } }

    // ---------- import (stage, then commit) ----------
    suspend fun stageImport(uri: Uri): DomainResult<StagedImport> = withContext(Dispatchers.IO) {
        val staging = File(ctx.cacheDir, "staging/${UUID.randomUUID()}")
        try {
            val input = ctx.contentResolver.openInputStream(uri) ?: return@withContext DomainResult.Err(AppError.ArchiveCorrupt("cannot open"))
            when (val r = input.use { SafeZipUnpacker.unpack(it, staging) }) {
                is DomainResult.Err -> { staging.deleteRecursively(); r }
                is DomainResult.Ok -> DomainResult.Ok(StagedImport(r.value, staging, dao.calendar(r.value.calendarId) != null))
            }
        } catch (e: IOException) {
            staging.deleteRecursively()
            DomainResult.Err(AppError.StorageFull)
        }
    }

    fun discard(s: StagedImport) { s.stagingDir.deleteRecursively() }

    suspend fun commitImport(s: StagedImport) = withContext(Dispatchers.IO) {
        try {
            val m = s.manifest
            val existing = dao.calendar(m.calendarId)
            val now = System.currentTimeMillis()
            db.withTransaction {
                if (existing == null) {
                    dao.putCalendar(CalendarEntity(m.calendarId, m.creatorId, CalendarMode.RECEIVED.name, m.title,
                        m.authorName, m.year, m.daysCount, m.themeToken, m.revision, now, now))
                } else if (DeltaMergePolicy.shouldUpdateMetadata(m.revision, existing.latestRevision)) {
                    dao.putCalendar(existing.copy(title = m.title, authorName = m.authorName, themeToken = m.themeToken,
                        latestRevision = m.revision, updatedAtMs = now))
                }
                for (t in m.tiles) {
                    val old = dao.tile(m.calendarId, t.day)
                    if (!DeltaMergePolicy.shouldUpsertTile(t.updatedAtEpochMs, old?.updatedAtMs)) continue
                    for (p in SafeZipUnpacker.mediaPathsOf(t.payload)) {
                        val dest = File(mediaRoot(m.calendarId), p)
                        dest.parentFile?.mkdirs()
                        File(s.stagingDir, p).copyTo(dest, overwrite = true)
                    }
                    val payload = ManifestSerializer.payloadFromJson(t.payload)
                    dao.putTile(TileEntity(m.calendarId, t.day, t.payload["type"].toString().trim('"'),
                        ManifestSerializer.payloadToString(payload), t.teaserHint, t.updatedAtEpochMs, null))
                }
            }
        } finally {
            s.stagingDir.deleteRecursively()
        }
    }

    // ---------- viewer actions ----------
    suspend fun openTile(id: String, day: Int) {
        val cur = dao.state(id, day) ?: UserStateEntity(id, day, null, null, null, null)
        if (cur.openedAtMs == null) dao.putState(cur.copy(openedAtMs = System.currentTimeMillis()))
    }

    suspend fun submitRiddle(id: String, day: Int, answer: String): Boolean {
        val tile = dao.tile(id, day)?.toDomain()?.payload as? TilePayload.RiddleGate ?: return false
        if (!AnswerHasher.matches(tile.salt, answer, tile.answerHash)) return false
        val cur = dao.state(id, day) ?: UserStateEntity(id, day, System.currentTimeMillis(), null, null, null)
        dao.putState(cur.copy(solvedAtMs = System.currentTimeMillis()))
        return true
    }

    suspend fun redeem(id: String, day: Int) {
        val cur = dao.state(id, day) ?: UserStateEntity(id, day, System.currentTimeMillis(), null, null, null)
        dao.putState(cur.copy(redeemedAtMs = System.currentTimeMillis()))
    }

    suspend fun deleteCalendar(id: String) = withContext(Dispatchers.IO) {
        dao.deleteCalendar(id)
        mediaRoot(id).deleteRecursively()
    }

    // ---------- studio ----------
    suspend fun createDraft(title: String, author: String, year: Int, days: Int, creatorId: String): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        dao.putCalendar(CalendarEntity(id, creatorId, CalendarMode.DRAFT.name, title, author, year, days, "default", 1, now, now))
        return id
    }

    suspend fun saveTile(id: String, day: Int, payload: TilePayload, hint: String?) {
        val now = System.currentTimeMillis()
        dao.putTile(TileEntity(id, day, ManifestSerializer.payloadToJson(payload)["type"].toString().trim('"'),
            ManifestSerializer.payloadToString(payload), hint, now, null))
        dao.calendar(id)?.let { dao.putCalendar(it.copy(updatedAtMs = now)) }
    }

    suspend fun importPhoto(id: String, day: Int, source: Uri): String? = withContext(Dispatchers.IO) {
        val rel = "media/day_%02d.webp".format(day)
        if (ImageWebpCompressor.compress(ctx, source, File(mediaRoot(id), rel))) rel else null
    }

    suspend fun export(id: String, type: PackageType): File = withContext(Dispatchers.IO) {
        val cal = dao.calendar(id) ?: throw IOException("calendar missing")
        val all = dao.tilesOnce(id)
        val chosen = if (type == PackageType.FULL) all else all.filter { it.lastExportedRevision == null }
        val manifest = ManifestDto(1, type.name, cal.latestRevision, cal.calendarId, cal.creatorId, cal.title, cal.authorName,
            cal.year, cal.daysCount, cal.themeToken, System.currentTimeMillis(),
            chosen.sortedBy { it.day }.map {
                TileDto(it.day, it.updatedAtMs, it.teaserHint, ManifestSerializer.payloadToJson(ManifestSerializer.payloadFromString(it.payloadJson)))
            })
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val safeName = cal.title.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "calendar" }
        val file = File(dir, "${safeName}_${type.name.lowercase()}_r${cal.latestRevision}.advent")
        file.outputStream().use { SafeZipPacker.pack(manifest, mediaRoot(id), it) }
        db.withTransaction {
            dao.markExported(id, chosen.map { it.day }, cal.latestRevision)
            dao.putCalendar(cal.copy(latestRevision = cal.latestRevision + 1))
        }
        file
    }

    fun purgeExports() { File(ctx.cacheDir, "exports").deleteRecursively(); File(ctx.cacheDir, "staging").deleteRecursively() }

    /** (title, day) pairs that are openable today and not yet opened; used by the daily notification. */
    suspend fun readyToday(): List<Pair<String, Int>> {
        val today = clock.today()
        val out = mutableListOf<Pair<String, Int>>()
        for (c in dao.calendars().first()) {
            if (c.mode != CalendarMode.RECEIVED.name || today.year != c.year || today.monthValue != 12) continue
            val tile = dao.tile(c.calendarId, today.dayOfMonth)
            if (tile != null && dao.state(c.calendarId, today.dayOfMonth)?.openedAtMs == null) out += c.title to today.dayOfMonth
        }
        return out
    }
}
