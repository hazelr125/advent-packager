package com.adventpackager.app

import com.adventpackager.app.data.*
import com.adventpackager.app.domain.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class ArchiveTest {
    private fun zip(vararg e: Pair<String, ByteArray>): ByteArrayInputStream {
        val b = ByteArrayOutputStream()
        ZipOutputStream(b).use { z -> e.forEach { (n, d) -> z.putNextEntry(ZipEntry(n)); z.write(d); z.closeEntry() } }
        return ByteArrayInputStream(b.toByteArray())
    }
    private fun staging() = Files.createTempDirectory("stg").toFile()
    private fun manifest(schema: Int = 1, payload: String = """{"type":"text_letter","title":"a","body":"b"}""") =
        """{"schemaVersion":$schema,"packageType":"FULL","revision":1,"calendarId":"c","creatorId":"u","title":"T","authorName":"A",
        "year":2026,"daysCount":24,"tiles":[{"day":1,"updatedAtEpochMs":1,"payload":$payload}],"futureField":1}""".toByteArray()

    @Test fun validArchiveUnpacks() {
        val r = SafeZipUnpacker.unpack(zip("manifest.json" to manifest()), staging())
        assertTrue(r is DomainResult.Ok)
    }
    @Test fun zipSlipRejected() {
        val r = SafeZipUnpacker.unpack(zip("../evil.txt" to byteArrayOf(1)), staging())
        assertTrue((r as DomainResult.Err).error is AppError.ZipSecurityViolation)
    }
    @Test fun tooManyEntriesRejected() {
        val entries = (0..100).map { "media/f$it.png" to byteArrayOf(1) }.toTypedArray()
        val r = SafeZipUnpacker.unpack(zip("manifest.json" to manifest(), *entries), staging())
        assertTrue((r as DomainResult.Err).error is AppError.ZipSecurityViolation)
    }
    @Test fun oversizedManifestRejected() {
        val r = SafeZipUnpacker.unpack(zip("manifest.json" to ByteArray(3 * 1024 * 1024)), staging())
        assertTrue((r as DomainResult.Err).error is AppError.ZipSecurityViolation)
    }
    @Test fun badJsonAndSchema() {
        assertTrue((SafeZipUnpacker.unpack(zip("manifest.json" to "nope".toByteArray()), staging()) as DomainResult.Err).error is AppError.ArchiveCorrupt)
        assertTrue((SafeZipUnpacker.unpack(zip("manifest.json" to manifest(schema = 2)), staging()) as DomainResult.Err).error is AppError.UnsupportedSchemaVersion)
    }
    @Test fun unknownPayloadBecomesUnsupported() {
        val r = SafeZipUnpacker.unpack(zip("manifest.json" to manifest(payload = """{"type":"scratch_off","x":1}""")), staging())
        val p = ManifestSerializer.payloadFromJson((r as DomainResult.Ok).value.tiles.first().payload)
        assertEquals(TilePayload.UnsupportedTile("scratch_off"), p)
    }
    @Test fun roundTripFull() {
        val src = staging(); File(src, "media").mkdirs(); File(src, "media/day_01.webp").writeBytes(byteArrayOf(9, 9))
        val payload = ManifestSerializer.payloadToJson(TilePayload.PhotoNote("t", "b", "media/day_01.webp"))
        val m = ManifestDto(1, "FULL", 1, "c", "u", "T", "A", 2026, 24, "default", 0, listOf(TileDto(1, 1, null, payload)))
        val out = ByteArrayOutputStream(); SafeZipPacker.pack(m, src, out)
        val r = SafeZipUnpacker.unpack(ByteArrayInputStream(out.toByteArray()), staging())
        assertEquals(m.tiles.size, (r as DomainResult.Ok).value.tiles.size)
    }
    @Test fun mediaPathRegex() {
        assertTrue(ZipSecurityGuard.isValidMediaPath("media/day_01.webp"))
        assertFalse(ZipSecurityGuard.isValidMediaPath("media/../x.webp"))
        assertFalse(ZipSecurityGuard.isValidMediaPath("other/x.webp"))
    }
}
