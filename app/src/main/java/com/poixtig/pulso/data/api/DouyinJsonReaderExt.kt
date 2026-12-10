package com.poixtig.pulso.data.api

import android.util.JsonReader
import android.util.JsonToken
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import java.io.Reader


internal object DouyinJsonReaderExt {
    data class StreamCand(
        val urls: List<String>, val w: Int, val h: Int,
        val codec: VideoCodecPref, val codecLabel: String, val br: Long
    )

    data class AddrInfo(val uri: String, val urls: List<String>, val w: Int, val h: Int)

    fun readAddrObj(r: JsonReader): AddrInfo {
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return AddrInfo("", emptyList(), 0, 0) }
        var uri = ""
        val urls = ArrayList<String>(4)
        var w = 0; var h = 0
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "uri" -> uri = nextStringSafe(r)
                "width" -> w = nextIntSafe(r, 0)
                "height" -> h = nextIntSafe(r, 0)
                "url_list" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                    r.beginArray()
                    while (r.hasNext()) {
                        val u = nextStringSafe(r)
                        if (u.startsWith("http")) urls.add(u)
                    }
                    r.endArray()
                } else r.skipValue()
                else -> r.skipValue()
            }
        }
        r.endObject()
        return AddrInfo(uri, urls, w, h)
    }

    fun readBitRateCand(r: JsonReader, defW: Int, defH: Int): StreamCand? {
        var gear = ""
        var isH265 = 0; var isBytevc2 = 0
        var br = 0L
        var addr: AddrInfo? = null
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "gear_name" -> gear = nextStringSafe(r).lowercase()
                "is_h265" -> isH265 = nextIntSafe(r, 0)
                "is_bytevc2" -> isBytevc2 = nextIntSafe(r, 0)
                "bit_rate" -> br = nextLongSafe(r, 0L)
                "play_addr" -> addr = readAddrObj(r)
                else -> r.skipValue()
            }
        }
        r.endObject()
        val a = addr ?: return null
        if (a.urls.isEmpty()) return null
        val isHevc = isH265 == 1 || gear.contains("bytevc1") || gear.contains("hevc")
        val isAv1 = gear.contains("av1") || isBytevc2 == 1
        val (cPref, cLabel) = when {
            isAv1 -> VideoCodecPref.AV1 to "AV1"
            isHevc -> VideoCodecPref.H265 to "H.265"
            else -> VideoCodecPref.H264 to "H.264"
        }
        return StreamCand(a.urls, if (a.w > 0) a.w else defW, if (a.h > 0) a.h else defH, cPref, cLabel, br)
    }

    fun selectStream(
        list: List<StreamCand>,
        fallbackUrls: List<String>,
        vWidth: Int, vHeight: Int,
        qualityPref: VideoQualityPref,
        codecPref: VideoCodecPref
    ): StreamCand? {
        if (list.isEmpty()) {
            if (fallbackUrls.isEmpty()) return null
            return StreamCand(fallbackUrls, vWidth, vHeight, VideoCodecPref.H264, "H.264", 0L)
        }
        val hwSafe = list.filter { c ->
            when (c.codec) {
                VideoCodecPref.AV1 -> HardwareCodecProbe.supportsAv1Hw()
                VideoCodecPref.H265 -> HardwareCodecProbe.supportsHevcHw()
                else -> HardwareCodecProbe.supportsAvcHw()
            }
        }.ifEmpty { list }
        val byCodec = when (codecPref) {
            VideoCodecPref.AUTO -> hwSafe
            else -> hwSafe.filter { it.codec == codecPref }.ifEmpty { hwSafe }
        }
        val minDim: (StreamCand) -> Int = { minOf(it.w, it.h) }
        return when (qualityPref) {
            VideoQualityPref.P720 -> byCodec.filter { minDim(it) <= 720 }.maxByOrNull { it.br } ?: byCodec.minByOrNull { minDim(it) }
            VideoQualityPref.P1080 -> byCodec.filter { minDim(it) <= 1080 }.maxByOrNull { it.br } ?: byCodec.maxByOrNull { it.br }
            VideoQualityPref.ORIGINAL_4K, VideoQualityPref.AUTO -> byCodec.maxWithOrNull(compareBy<StreamCand> { minDim(it) }.thenBy { it.br })
        }
    }

    fun readFirstUrlFromObj(r: JsonReader): String {
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return "" }
        var first = ""
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() == "url_list" && r.peek() == JsonToken.BEGIN_ARRAY) {
                r.beginArray()
                while (r.hasNext()) {
                    val u = nextStringSafe(r)
                    if (first.isBlank() && u.startsWith("http")) first = u
                }
                r.endArray()
            } else r.skipValue()
        }
        r.endObject()
        return first
    }

    fun nextStringSafe(r: JsonReader): String = when (r.peek()) {
        JsonToken.STRING -> r.nextString()
        JsonToken.NUMBER -> r.nextString()
        JsonToken.BOOLEAN -> r.nextBoolean().toString()
        JsonToken.NULL -> { r.nextNull(); "" }
        else -> { r.skipValue(); "" }
    }

    fun nextIntSafe(r: JsonReader, def: Int): Int = when (r.peek()) {
        JsonToken.NUMBER -> runCatching { r.nextInt() }.getOrElse { runCatching { r.nextDouble().toInt() }.getOrDefault(def) }
        JsonToken.STRING -> r.nextString().toIntOrNull() ?: def
        JsonToken.BOOLEAN -> if (r.nextBoolean()) 1 else 0
        JsonToken.NULL -> { r.nextNull(); def }
        else -> { r.skipValue(); def }
    }

    fun nextLongSafe(r: JsonReader, def: Long): Long = when (r.peek()) {
        JsonToken.NUMBER -> runCatching { r.nextLong() }.getOrElse { runCatching { r.nextDouble().toLong() }.getOrDefault(def) }
        JsonToken.STRING -> r.nextString().toLongOrNull() ?: def
        JsonToken.NULL -> { r.nextNull(); def }
        else -> { r.skipValue(); def }
    }

    fun nextBoolOrIntSafe(r: JsonReader): Boolean = when (r.peek()) {
        JsonToken.BOOLEAN -> r.nextBoolean()
        JsonToken.NUMBER -> runCatching { r.nextInt() != 0 }.getOrDefault(false)
        JsonToken.STRING -> { val s = r.nextString(); s == "1" || s.equals("true", true) }
        JsonToken.NULL -> { r.nextNull(); false }
        else -> { r.skipValue(); false }
    }


}
