package com.poixtig.pulso.data.api

import java.security.SecureRandom

/**
 * Pure Kotlin a_bogus signer (SM3 + custom descending-SBox RC4 + custom Base64).
 * Zero WebView overhead (<1ms per signature) and zero third-party crypto dependencies.
 */
object DouyinABogusSigner {
    private const val SALT = "dhzx"
    private const val S3 = "ckdp1h4ZKsUB80/Mfvw36XIgR25+WQAlEi7NLboqYTOPuzmFjJnryx9HVGDaStCe"
    private const val S4 = "Dkdpgh2ZmsQB80/MfvV36XI1R45-WUAlEixNLwoqYTOPuzKFjJnry79HbGcaStCe"
    private const val DEFAULT_BROWSER_INFO = "1920|947|1920|1032|1920|1032|1920|1080|Win32"
    private const val FORTNIGHT_EPOCH_MS = 1_721_836_800_000L
    private const val PAGE_ID = 6241
    private const val AID = 6383
    private const val PAYLOAD_KEY = 0xD3
    private const val ENV_FLAGS = 1
    private const val DETECT_FLAGS = 14
    private const val NR_FLAGS = 0x21
    private const val TRIPWIRE_LOCKED = 3
    private const val CALL_BUCKET = 6
    private const val TRIPWIRE_SET = 0xB2
    private const val TRIPWIRE_FREE = 0x4D

    private val NOISE_MASKS = intArrayOf(0x91, 0x42, 0x2C)
    private val DATA_MASKS = intArrayOf(0x6E, 0xBD, 0xD3)
    private val FIELD_ORDER = arrayOf(
        "L34", "L44", "L56", "L61", "L73", "L29", "L70", "L45", "L35", "L49",
        "L38", "L66", "L51", "L68", "L28", "L48", "L64", "L47", "L30", "L71",
        "L26", "L55", "L31", "L69", "L59", "L40", "L62", "L63", "L27", "L72",
        "L41", "L74", "L57", "L52", "L42", "L39", "L33", "L67", "L53", "L43",
        "L65", "L46", "L36", "L24", "L60", "L32", "L79", "L80", "L84", "L85"
    )
    private val SM3_IV = intArrayOf(
        0x7380166F, 0x4914B2B9, 0x172442D7, 0xDA8A0600.toInt(),
        0xA96F30BC.toInt(), 0x163138AA, 0xE38DEE4D.toInt(), 0xB0FB0E4E.toInt()
    )
    private val rng = SecureRandom()

    private fun rotl(v: Int, bits: Int): Int {
        val b = bits and 31
        return (v shl b) or (v ushr (32 - b))
    }

    private fun sm3Bytes(input: ByteArray): IntArray {
        val bitLen = input.size.toLong() * 8L
        val padLen = ((56 - (input.size + 1) % 64) + 64) % 64
        val padded = ByteArray(input.size + 1 + padLen + 8)
        System.arraycopy(input, 0, padded, 0, input.size)
        padded[input.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[padded.size - 1 - i] = ((bitLen ushr (i * 8)) and 0xFFL).toByte()
        }
        val state = SM3_IV.copyOf()
        val w = IntArray(68)
        val w1 = IntArray(64)
        var off = 0
        while (off < padded.size) {
            for (i in 0 until 16) {
                val base = off + i * 4
                w[i] = ((padded[base].toInt() and 0xFF) shl 24) or
                    ((padded[base + 1].toInt() and 0xFF) shl 16) or
                    ((padded[base + 2].toInt() and 0xFF) shl 8) or
                    (padded[base + 3].toInt() and 0xFF)
            }
            for (j in 16 until 68) {
                val x = w[j - 16] xor w[j - 9] xor rotl(w[j - 3], 15)
                val p1 = x xor rotl(x, 15) xor rotl(x, 23)
                w[j] = p1 xor rotl(w[j - 13], 7) xor w[j - 6]
            }
            for (j in 0 until 64) w1[j] = w[j] xor w[j + 4]
            var a = state[0]; var b = state[1]; var c = state[2]; var d = state[3]
            var e = state[4]; var f = state[5]; var g = state[6]; var h = state[7]
            for (j in 0 until 64) {
                val t = if (j < 16) 0x79CC4519 else 0x7A879D8A
                val a12 = rotl(a, 12)
                val ss1 = rotl(a12 + e + rotl(t, j), 7)
                val ss2 = ss1 xor a12
                val ff = if (j < 16) (a xor b xor c) else ((a and b) or (a and c) or (b and c))
                val gg = if (j < 16) (e xor f xor g) else ((e and f) or (e.inv() and g))
                val tt1 = ff + d + ss2 + w1[j]
                val tt2 = gg + h + ss1 + w[j]
                d = c; c = rotl(b, 9); b = a; a = tt1
                h = g; g = rotl(f, 19); f = e
                e = tt2 xor rotl(tt2, 9) xor rotl(tt2, 17)
            }
            state[0] = state[0] xor a; state[1] = state[1] xor b
            state[2] = state[2] xor c; state[3] = state[3] xor d
            state[4] = state[4] xor e; state[5] = state[5] xor f
            state[6] = state[6] xor g; state[7] = state[7] xor h
            off += 64
        }
        val out = IntArray(32)
        for (i in 0 until 8) {
            val v = state[i]
            out[i * 4] = (v ushr 24) and 0xFF
            out[i * 4 + 1] = (v ushr 16) and 0xFF
            out[i * 4 + 2] = (v ushr 8) and 0xFF
            out[i * 4 + 3] = v and 0xFF
        }
        return out
    }

    private fun sm3Str(s: String): IntArray = sm3Bytes(s.toByteArray(Charsets.UTF_8))

    private fun sm3Arr(arr: IntArray): IntArray {
        val b = ByteArray(arr.size) { arr[it].toByte() }
        return sm3Bytes(b)
    }

    private fun digestOf(text: String): IntArray = sm3Arr(sm3Str(text + SALT))

    private fun rc4(key: IntArray, data: IntArray): IntArray {
        val box = IntArray(256) { 255 - it }
        var j = 0
        for (i in 0 until 256) {
            j = (j * box[i] + j + key[i % key.size]) and 0xFF
            val tmp = box[i]; box[i] = box[j]; box[j] = tmp
        }
        val out = IntArray(data.size)
        var x = 0; var y = 0
        for (idx in data.indices) {
            x = (x + 1) and 0xFF
            y = (y + box[x]) and 0xFF
            val tmp = box[x]; box[x] = box[y]; box[y] = tmp
            out[idx] = (data[idx] xor box[(box[x] + box[y]) and 0xFF]) and 0xFF
        }
        return out
    }

    private fun encodeBase64(data: IntArray, table: String): String {
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val rem = minOf(3, data.size - i)
            val b0 = data[i] and 0xFF
            val b1 = if (rem > 1) data[i + 1] and 0xFF else 0
            val b2 = if (rem > 2) data[i + 2] and 0xFF else 0
            val block = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(table[(block ushr 18) and 0x3F])
            sb.append(table[(block ushr 12) and 0x3F])
            if (rem > 1) sb.append(table[(block ushr 6) and 0x3F])
            if (rem > 2) sb.append(table[block and 0x3F])
            i += 3
        }
        while (sb.length % 4 != 0) sb.append('=')
        return sb.toString()
    }

    private fun jsBytes(text: String): IntArray {
        val out = ArrayList<Int>(text.length)
        for (ch in text) {
            val code = ch.code
            if ((code and 0xFF00) != 0) out.add((code ushr 8) and 0xFF)
            out.add(code and 0xFF)
        }
        return out.toIntArray()
    }

    private fun userAgentDigest(ua: String): IntArray {
        val key = intArrayOf((ENV_FLAGS / 256) and 0xFF, ENV_FLAGS and 0xFF, DETECT_FLAGS and 0xFF)
        val sealed = rc4(key, jsBytes(ua.trim()))
        return sm3Str(encodeBase64(sealed, S3))
    }

    private fun canary(digest: IntArray, offset: Int, sentinel: Int, fallback: Int): Int {
        for (i in offset until digest.size) {
            if (digest[i] != sentinel) return digest[i]
        }
        return fallback
    }

    private fun maskPair(p0: Int, p1: Int, lowOpt: Int? = null, highOpt: Int? = null): IntArray {
        val n = rng.nextInt(65535)
        val low = (lowOpt ?: (n and 0xFF)) and 0xFF
        val high = (highOpt ?: ((n ushr 8) and 0xFF)) and 0xFF
        return intArrayOf(
            (low and 0xAA) or (p0 and 0x55),
            (low and 0x55) or (p0 and 0xAA),
            (high and 0xAA) or (p1 and 0x55),
            (high and 0x55) or (p1 and 0xAA)
        )
    }

    private fun expandNoise(body: IntArray): IntArray {
        val out = ArrayList<Int>((body.size * 4) / 3 + 4)
        var off = 0
        while (off < body.size) {
            val rem = body.size - off
            if (rem < 3) {
                out.add(body[off])
                if (rem > 1 && body[off + 1] != 0) out.add(body[off + 1])
                break
            }
            val g0 = body[off]; val g1 = body[off + 1]; val g2 = body[off + 2]
            val noise = rng.nextInt(1000) and 0xFF
            out.add((noise and NOISE_MASKS[0]) or (g0 and DATA_MASKS[0]))
            out.add((noise and NOISE_MASKS[1]) or (g1 and DATA_MASKS[1]))
            out.add((noise and NOISE_MASKS[2]) or (g2 and DATA_MASKS[2]))
            out.add((g0 and NOISE_MASKS[0]) or (g1 and NOISE_MASKS[1]) or (g2 and NOISE_MASKS[2]))
            off += 3
        }
        return out.toIntArray()
    }

    fun signQuery(query: String, body: String = "", userAgent: String = DouyinSessionManager.DESKTOP_USER_AGENT): String {
        val now = System.currentTimeMillis().coerceAtLeast(FORTNIGHT_EPOCH_MS + 1000L)
        val ink = now - 1L
        val fortnights = ((now - FORTNIGHT_EPOCH_MS) / (1000L * 60L * 60L * 24L * 14L)).toInt()
        val infoBytes = jsBytes(DEFAULT_BROWSER_INFO)
        val tailBytes = jsBytes("${((now + 3L) and 0xFFL).toInt()},")
        val qd = digestOf(query)
        val bd = digestOf(body)
        val ud = userAgentDigest(userAgent)

        val f = HashMap<String, Int>(64)
        f["L24"] = 41
        f["L26"] = fortnights and 0xFF
        f["L27"] = CALL_BUCKET
        f["L28"] = 3
        f["L35"] = ENV_FLAGS and 0xFF
        f["L36"] = (ENV_FLAGS / 256) and 0xFF
        f["L38"] = NR_FLAGS and 0xFF
        f["L39"] = (NR_FLAGS ushr 8) and 0xFF
        f["L66"] = TRIPWIRE_LOCKED
        f["L79"] = infoBytes.size and 0xFF
        f["L80"] = (infoBytes.size ushr 8) and 0xFF
        f["L84"] = tailBytes.size and 0xFF
        f["L85"] = (tailBytes.size ushr 8) and 0xFF

        for (i in 0 until 6) f["L${29 + i}"] = ((now ushr (8 * i)) and 0xFFL).toInt()
        for (i in 0 until 4) f["L${44 + i}"] = (DETECT_FLAGS ushr (8 * i)) and 0xFF
        for (i in 0 until 4) f["L${40 + i}"] = 0
        for (i in 0 until 6) f["L${60 + i}"] = ((ink ushr (8 * i)) and 0xFFL).toInt()
        for (i in 0 until 4) f["L${67 + i}"] = (PAGE_ID ushr (8 * i)) and 0xFF
        for (i in 0 until 4) f["L${71 + i}"] = (AID ushr (8 * i)) and 0xFF

        f["L48"] = qd[9]; f["L49"] = qd[18]; f["L51"] = canary(qd, 3, 11, 12)
        f["L52"] = bd[10]; f["L53"] = bd[19]; f["L55"] = canary(bd, 4, 8, 9)
        f["L56"] = ud[11]; f["L57"] = ud[21]; f["L59"] = canary(ud, 5, 12, 13)

        val probeVal = rng.nextInt(240)
        val probeNoise = if (probeVal > 109) probeVal + (probeVal % 2) + 1 else probeVal
        val tripNoise = (rng.nextInt(255) and TRIPWIRE_FREE) or TRIPWIRE_SET
        val v0 = maskPair(1, 0)
        val v1 = maskPair(1, 0, lowOpt = probeNoise, highOpt = tripNoise)
        val version = IntArray(8)
        System.arraycopy(v0, 0, version, 0, 4)
        System.arraycopy(v1, 0, version, 4, 4)

        var checksum = 0
        for (b in version) checksum = checksum xor b
        val bodyList = ArrayList<Int>(FIELD_ORDER.size + infoBytes.size + tailBytes.size + 1)
        for (name in FIELD_ORDER) {
            val v = (f[name] ?: 0) and 0xFF
            checksum = checksum xor v
            bodyList.add(v)
        }
        for (b in infoBytes) bodyList.add(b)
        for (b in tailBytes) bodyList.add(b)
        bodyList.add(checksum and 0xFF)

        val uaLower = userAgent.lowercase()
        val headerBase = when {
            "edg" in uaLower -> 125
            "huawei" in uaLower -> 170
            "firefox" in uaLower -> 40
            "chrome" in uaLower -> 0
            "safari" in uaLower -> 81
            else -> 210
        }
        val headerNoise = (headerBase + rng.nextInt(40)) and 0xFF
        val header = maskPair(3, 82, highOpt = headerNoise)
        val frame = expandNoise(bodyList.toIntArray())
        val toSeal = IntArray(version.size + frame.size)
        System.arraycopy(version, 0, toSeal, 0, version.size)
        System.arraycopy(frame, 0, toSeal, version.size, frame.size)
        val sealed = rc4(intArrayOf(PAYLOAD_KEY), toSeal)
        val full = IntArray(header.size + sealed.size)
        System.arraycopy(header, 0, full, 0, header.size)
        System.arraycopy(sealed, 0, full, header.size, sealed.size)
        return encodeBase64(full, S4)
    }
}
