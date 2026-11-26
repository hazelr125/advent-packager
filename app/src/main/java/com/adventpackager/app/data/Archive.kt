package com.adventpackager.app.data

import com.adventpackager.app.domain.AppError
import com.adventpackager.app.domain.DomainResult
import com.adventpackager.app.domain.TilePayload
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class TileDto(
    val day: Int,
    val updatedAtEpochMs: Long,
    val teaserHint: String? = null,
    val payload: JsonObject,
)

@Serializable
data class ManifestDto(
    val schemaVersion: Int,
    val packageType: String,
    val revision: Int,
    val calendarId: String,
    val creatorId: String,
    val title: String,
    val authorName: String,
    val year: Int,
    val daysCount: Int,
    val themeToken: String = "default",
    val exportedAtEpochMs: Long = 0,
    val tiles: List<TileDto> = emptyList(),
)

object ManifestSerializer {
    const val SCHEMA_VERSION = 1
    val json = Json { ignoreUnknownKeys = true; classDiscriminator = "type"; encodeDefaults = true }

    fun encode(m: ManifestDto): String = json.encodeToString(ManifestDto.serializer(), m)
    fun decode(text: String): ManifestDto = json.decodeFromString(ManifestDto.serializer(), text)

    private val known = setOf("text_letter", "photo_note", "voucher", "riddle_gate")

    /** Unknown payload types fall back to UnsupportedTile instead of failing the import. */
    fun payloadFromJson(obj: JsonObject): TilePayload {
        val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: "unknown"
        if (type !in known) return TilePayload.UnsupportedTile(type)
        return json.decodeFromJsonElement(TilePayload.serializer(), obj as JsonElement)
    }

    fun payloadToJson(p: TilePayload): JsonObject =
        json.encodeToJsonElement(TilePayload.serializer(), p) as JsonObject

    fun payloadToString(p: TilePayload): String = payloadToJson(p).toString()
    fun payloadFromString(s: String): TilePayload =
        payloadFromJson(json.parseToJsonElement(s) as JsonObject)
}

/** Guards for untrusted archives. Every check fails closed. */
object ZipSecurityGuard {
    const val MAX_ENTRIES = 100
    const val MAX_MANIFEST_BYTES = 2L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 150L * 1024 * 1024
    val MEDIA_REGEX = Regex("^media/[a-zA-Z0-9_-]+\\.(webp|jpg|png|m4a|ogg|mp4)$")

    fun isAllowedName(name: String) = name == "manifest.json" || MEDIA_REGEX.matches(name)
    fun isValidMediaPath(path: String) = MEDIA_REGEX.matches(path)

    /** Zip Slip: the resolved file must stay inside the staging directory. */
    fun resolveSafely(staging: File, name: String): File? {
        val dest = File(staging, name)
        return if (dest.canonicalPath.startsWith(staging.canonicalPath + File.separator)) dest else null
    }
}

object SafeZipUnpacker {
    private fun violation(msg: String) = DomainResult.Err(AppError.ZipSecurityViolation(msg))
    private fun corrupt(msg: String) = DomainResult.Err(AppError.ArchiveCorrupt(msg))

    /** Extracts into [staging]. Caller deletes [staging] in a finally block. */
    fun unpack(input: InputStream, staging: File): DomainResult<ManifestDto> {
        staging.mkdirs()
        var entries = 0
        var total = 0L
        var manifestText: String? = null
        try {
            ZipInputStream(input.buffered()).use { zip ->
                var e: ZipEntry? = zip.nextEntry
                while (e != null) {
                    if (++entries > ZipSecurityGuard.MAX_ENTRIES) return violation("too many entries")
                    if (!e.isDirectory) {
                        if (!ZipSecurityGuard.isAllowedName(e.name)) return violation("entry not allowed: ${e.name}")
                        val dest = ZipSecurityGuard.resolveSafely(staging, e.name) ?: return violation("path escape")
                        dest.parentFile?.mkdirs()
                        val isManifest = e.name == "manifest.json"
                        var entryBytes = 0L
                        dest.outputStream().use { out ->
                            val buf = ByteArray(8192)
                            while (true) {
                                val n = zip.read(buf)
                                if (n < 0) break
                                entryBytes += n
                                total += n
                                if (total > ZipSecurityGuard.MAX_TOTAL_BYTES) return violation("archive too large")
                                if (isManifest && entryBytes > ZipSecurityGuard.MAX_MANIFEST_BYTES) return violation("manifest too large")
                                out.write(buf, 0, n)
                            }
                        }
                        if (isManifest) manifestText = dest.readText()
                    }
                    e = zip.nextEntry
                }
            }
        } catch (ex: java.io.IOException) {
            return corrupt(ex.message ?: "io error")
        }
        val text = manifestText ?: return corrupt("manifest.json missing")
        val manifest = try {
            ManifestSerializer.decode(text)
        } catch (ex: Exception) {
            return corrupt("bad manifest: ${ex.message}")
        }
        if (manifest.schemaVersion != ManifestSerializer.SCHEMA_VERSION) {
            return DomainResult.Err(AppError.UnsupportedSchemaVersion(manifest.schemaVersion))
        }
        if (manifest.daysCount != 12 && manifest.daysCount != 24) return corrupt("daysCount must be 12 or 24")
        for (t in manifest.tiles) {
            if (t.day !in 1..manifest.daysCount) return corrupt("day out of range: ${t.day}")
            for (p in mediaPathsOf(t.payload)) {
                if (!ZipSecurityGuard.isValidMediaPath(p)) return violation("bad mediaPath")
                if (!File(staging, p).isFile) return corrupt("missing media $p")
            }
        }
        return DomainResult.Ok(manifest)
    }

    fun mediaPathsOf(payload: JsonObject): List<String> =
        listOf("mediaPath", "revealMediaPath").mapNotNull { payload[it]?.jsonPrimitive?.contentOrNull }
}

object SafeZipPacker {
    fun pack(manifest: ManifestDto, mediaRoot: File, out: OutputStream) {
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(ManifestSerializer.encode(manifest).toByteArray())
            zip.closeEntry()
            val paths = manifest.tiles.flatMap { SafeZipUnpacker.mediaPathsOf(it.payload) }.distinct()
            for (p in paths) {
                val f = File(mediaRoot, p)
                if (!f.isFile) continue
                zip.putNextEntry(ZipEntry(p))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}
