package com.example.feature.tools.drivechecker

import java.util.Locale

/**
 * Pure-Kotlin deterministic block generator, verifier, and FAT32-safe chunk planner.
 *
 * Uses a SplitMix64 counter hash keyed by (runSeed, chunkIndex, byteOffset) so that:
 * 1) Data is incompressible (defeats controllers that fake capacity with zero/repeat compression).
 * 2) Every offset in every chunk is unique (catches address wrap-around / mirroring).
 * 3) Every test file stays well below FAT32's 4 GiB (4,294,967,295 byte) single-file limit.
 */
object DrivePatternCodec {

    /** Strict upper bound strictly below FAT32's 4 GiB limit (128 MiB per test file). */
    const val MAX_CHUNK_BYTES: Long = 128L * 1024L * 1024L

    /** Hard ceiling so no chunk file can ever approach FAT32's 4 GiB - 1 limit. */
    const val FAT32_MAX_FILE_BYTES: Long = (4L * 1024L * 1024L * 1024L) - 1L

    /** Total target sample size for Quick Check (spread across multiple files). */
    const val QUICK_CHECK_TARGET_BYTES: Long = 256L * 1024L * 1024L

    /** Quick Check file size so samples span multiple allocation groups. */
    const val QUICK_CHUNK_BYTES: Long = 32L * 1024L * 1024L

    /** Leave a modest free reserve so drive metadata writes never lock up during full checks. */
    const val DEFAULT_SAFETY_RESERVE_BYTES: Long = 16L * 1024L * 1024L

    /** Minimum writable space required to run a meaningful test. */
    const val MIN_TEST_BYTES: Long = 1L * 1024L * 1024L

    const val IO_BUFFER_BYTES: Int = 1024 * 1024 // 1 MiB

    data class ChunkPlan(
        val index: Int,
        val fileName: String,
        val sizeBytes: Long
    )

    fun chunkFileName(index: Int): String =
        String.format(Locale.US, "check_%04d.bin", index + 1)

    /**
     * Plans numbered chunk files to cover free space without exceeding FAT32's 4 GiB file limit.
     * In QUICK mode, plans spread-sized sample files up to [QUICK_CHECK_TARGET_BYTES].
     */
    fun planChunks(
        availableBytes: Long,
        mode: CheckMode,
        safetyReserveBytes: Long = DEFAULT_SAFETY_RESERVE_BYTES,
        maxChunkBytes: Long = MAX_CHUNK_BYTES
    ): List<ChunkPlan> {
        if (availableBytes <= 0L) return emptyList()
        val effectiveReserve = if (availableBytes > safetyReserveBytes * 2L) safetyReserveBytes else 0L
        val usableBytes = (availableBytes - effectiveReserve).coerceAtLeast(0L)
        if (usableBytes < MIN_TEST_BYTES) return emptyList()

        val clampedMaxChunk = maxChunkBytes.coerceIn(MIN_TEST_BYTES, FAT32_MAX_FILE_BYTES)
        val totalTarget = when (mode) {
            CheckMode.QUICK -> usableBytes.coerceAtMost(QUICK_CHECK_TARGET_BYTES)
            CheckMode.FULL -> usableBytes
        }
        val chunkLimit = when (mode) {
            CheckMode.QUICK -> clampedMaxChunk.coerceAtMost(QUICK_CHUNK_BYTES)
            CheckMode.FULL -> clampedMaxChunk
        }

        val plans = ArrayList<ChunkPlan>()
        var remaining = totalTarget
        var index = 0
        while (remaining > 0L) {
            val size = remaining.coerceAtMost(chunkLimit)
            plans.add(ChunkPlan(index = index, fileName = chunkFileName(index), sizeBytes = size))
            remaining -= size
            index++
        }
        return plans
    }

    /**
     * Fills [buffer] (up to [length] bytes) with deterministic non-compressible pseudo-random bytes
     * uniquely tied to ([runSeed], [chunkIndex], [blockOffsetBytes]).
     */
    fun fillBlock(
        buffer: ByteArray,
        length: Int,
        runSeed: Long,
        chunkIndex: Int,
        blockOffsetBytes: Long
    ) {
        var pos = 0
        var wordIndex = blockOffsetBytes ushr 3
        val chunkSalt = chunkIndex.toLong() * -7046029254386353131L

        while (pos < length) {
            var z = runSeed xor chunkSalt xor (wordIndex * -4658895280553007687L)
            z = mix64(z)
            val remaining = length - pos
            if (remaining >= 8) {
                buffer[pos] = z.toByte()
                buffer[pos + 1] = (z ushr 8).toByte()
                buffer[pos + 2] = (z ushr 16).toByte()
                buffer[pos + 3] = (z ushr 24).toByte()
                buffer[pos + 4] = (z ushr 32).toByte()
                buffer[pos + 5] = (z ushr 40).toByte()
                buffer[pos + 6] = (z ushr 48).toByte()
                buffer[pos + 7] = (z ushr 56).toByte()
                pos += 8
            } else {
                var shift = 0
                while (pos < length) {
                    buffer[pos] = (z ushr shift).toByte()
                    shift += 8
                    pos++
                }
            }
            wordIndex++
        }
    }

    /**
     * Verifies [actual] bytes `[0, length)` against the deterministic pattern.
     * @return `-1` when all bytes match, or the 0-based index of the first mismatched byte.
     */
    fun verifyBlock(
        actual: ByteArray,
        length: Int,
        runSeed: Long,
        chunkIndex: Int,
        blockOffsetBytes: Long
    ): Int {
        var pos = 0
        var wordIndex = blockOffsetBytes ushr 3
        val chunkSalt = chunkIndex.toLong() * -7046029254386353131L

        while (pos < length) {
            val z = mix64(runSeed xor chunkSalt xor (wordIndex * -4658895280553007687L))
            val remaining = length - pos
            if (remaining >= 8) {
                if (actual[pos] != z.toByte()) return pos
                if (actual[pos + 1] != (z ushr 8).toByte()) return pos + 1
                if (actual[pos + 2] != (z ushr 16).toByte()) return pos + 2
                if (actual[pos + 3] != (z ushr 24).toByte()) return pos + 3
                if (actual[pos + 4] != (z ushr 32).toByte()) return pos + 4
                if (actual[pos + 5] != (z ushr 40).toByte()) return pos + 5
                if (actual[pos + 6] != (z ushr 48).toByte()) return pos + 6
                if (actual[pos + 7] != (z ushr 56).toByte()) return pos + 7
                pos += 8
            } else {
                var shift = 0
                while (pos < length) {
                    if (actual[pos] != (z ushr shift).toByte()) return pos
                    shift += 8
                    pos++
                }
            }
            wordIndex++
        }
        return -1
    }

    /**
     * Resolves the final user-facing outcome with strict honesty:
     * - Any mismatch always yields [DriveCheckOutcome.FAKE_OR_FAULTY].
     * - Quick check NEVER yields [DriveCheckOutcome.PASSED] (cannot prove drive is genuine).
     * - Cancelled / incomplete runs always yield [DriveCheckOutcome.INCOMPLETE].
     */
    fun resolveOutcome(
        mode: CheckMode,
        mismatchFound: Boolean,
        completedAllChunks: Boolean,
        cancelled: Boolean,
        hadError: Boolean
    ): DriveCheckOutcome = when {
        mismatchFound -> DriveCheckOutcome.FAKE_OR_FAULTY
        cancelled || hadError || !completedAllChunks -> DriveCheckOutcome.INCOMPLETE
        mode == CheckMode.QUICK -> DriveCheckOutcome.QUICK_NO_ISSUE
        else -> DriveCheckOutcome.PASSED
    }

    /**
     * Evaluates whether page-cache bypass could be guaranteed.
     * On Android SAF/FUSE, reads smaller than device RAM or without confirmed cache eviction
     * must be flagged as uncertain.
     */
    fun isReadCacheUncertain(
        mode: CheckMode,
        testedBytes: Long,
        deviceRamBytes: Long,
        fadviseSucceeded: Boolean
    ): Pair<Boolean, String?> {
        if (mode == CheckMode.QUICK) {
            return true to "Quick check writes a small sample that may stay in phone cache. Run Full check to verify real capacity."
        }
        if (!fadviseSucceeded) {
            return true to "Android storage access did not confirm cache eviction, so some reads may come from phone memory."
        }
        if (deviceRamBytes > 0L && testedBytes < deviceRamBytes) {
            return true to "Tested data is smaller than phone memory (${DriveFormatters.formatStorageSize(deviceRamBytes)}). Result may be uncertain if cached."
        }
        return false to null
    }

    private fun mix64(input: Long): Long {
        var z = input + -7046029254386353131L
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return z xor (z ushr 31)
    }
}
