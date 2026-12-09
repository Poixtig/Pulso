package com.poixtig.pulso.data.api

import android.util.JsonReader
import android.util.JsonToken
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import java.io.Reader

data class StreamAwemePage(
    val statusCode: Int,
    val items: List<ShortVideoItem>,
    val nextCursor: Long,
    val hasMore: Boolean
)

data class CommentItem(
    val cid: String,
    val text: String,
    val userNickname: String,
    val avatarUrl: String = "",
    val diggCount: Long = 0L,
    val createTimeSec: Long = 0L,
    val ipLabel: String = "",
    val isAuthor: Boolean = false,
    val isAuthorDigged: Boolean = false,
    val isTop: Boolean = false,
    val replyTotal: Int = 0,
    val imageThumbUrl: String = "",
    val imageFullUrl: String = "",
    val stickerUrl: String = ""
)

data class StreamRichCommentsPage(
    val statusCode: Int,
    val comments: List<CommentItem>,
    val nextCursor: Int = 0,
    val hasMore: Boolean = false,
    val total: Long = 0L
)

data class SearchUserItem(
    val secUid: String,
    val nickname: String,
    val avatarUrl: String = "",
    val followerCount: Long = 0L,
    val signature: String = ""
)

data class StreamSearchUsersPage(
    val statusCode: Int,
    val users: List<SearchUserItem>,
    val nextCursor: Int = 0,
    val hasMore: Boolean = false
)

data class StreamCommentsResult(
    val statusCode: Int,
    val comments: List<String>,
    val nextCursor: Int = 0,
    val hasMore: Boolean = false
)

data class TimelineDanmaku(
    val id: String,
    val offsetTimeMs: Long,
    val text: String
)

data class StreamDanmakuSegment(
    val statusCode: Int,
    val startMs: Long,
    val endMs: Long,
    val items: List<TimelineDanmaku>
)

/**
 * Low-memory streaming JSON parser built on Android SDK JsonReader.
 * Skips giant unused nodes (music, text_extra, share_info, anchors, suggest_words, etc.)
 * so 2MB+ Douyin JSON responses consume <1.5MB heap instead of 20-25MB DOM trees.
 */
object DouyinStreamParser {

    fun parseDanmakuSegment(reader: Reader, startMs: Long, endMs: Long): StreamDanmakuSegment {
        var sc = -1
        val out = ArrayList<TimelineDanmaku>(48)
        JsonReader(java.io.BufferedReader(reader, 16384)).use { r ->
            r.isLenient = true
            if (r.peek() != JsonToken.BEGIN_OBJECT) return StreamDanmakuSegment(-1, startMs, endMs, emptyList())
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "status_code" -> sc = nextIntSafe(r, -1)
                    "danmaku_list" -> {
                        if (r.peek() == JsonToken.BEGIN_ARRAY) {
                            r.beginArray()
                            while (r.hasNext()) {
                                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                    var id = ""
                                    var offMs = -1L
                                    var txt = ""
                                    r.beginObject()
                                    while (r.hasNext()) {
                                        when (r.nextName()) {
                                            "danmaku_id" -> id = nextStringSafe(r)
                                            "offset_time" -> offMs = nextLongSafe(r, -1L)
                                            "text" -> txt = nextStringSafe(r).trim()
                                            else -> r.skipValue()
                                        }
                                    }
                                    r.endObject()
                                    if (offMs >= 0L && txt.isNotBlank() && txt.length <= 56) {
                                        out.add(TimelineDanmaku(id, offMs, txt))
                                    }
                                } else r.skipValue()
                            }
                            r.endArray()
                        } else r.skipValue()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        out.sortBy { it.offsetTimeMs }
        return StreamDanmakuSegment(sc, startMs, endMs, out)
    }

    fun parseComments(reader: Reader): StreamCommentsResult {
        var sc = -1
        var nextCur = 0
        var hasMore = false
        val out = ArrayList<String>(24)
        JsonReader(java.io.BufferedReader(reader, 16384)).use { r ->
            r.isLenient = true
            if (r.peek() != JsonToken.BEGIN_OBJECT) return StreamCommentsResult(-1, emptyList())
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "status_code" -> sc = nextIntSafe(r, -1)
                    "cursor" -> nextCur = nextIntSafe(r, 0)
                    "has_more" -> hasMore = nextBoolOrIntSafe(r)
                    "comments" -> {
                        if (r.peek() == JsonToken.BEGIN_ARRAY) {
                            r.beginArray()
                            while (r.hasNext()) {
                                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                    r.beginObject()
                                    var text = ""
                                    while (r.hasNext()) {
                                        if (r.nextName() == "text") text = nextStringSafe(r).trim()
                                        else r.skipValue()
                                    }
                                    r.endObject()
                                    if (text.isNotBlank() && text.length <= 48) out.add(text)
                                } else r.skipValue()
                            }
                            r.endArray()
                        } else r.skipValue()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        return StreamCommentsResult(sc, out, nextCur, hasMore)
    }

    fun parseAuthorProfile(reader: Reader, secUid: String): AuthorProfileInfo? {
        var nick = "抖音创作者"
        var sig = ""
        var avatar = ""
        var followers = 0L
        var totalFav = 0L
        var awemeCount = 0
        var liveRoomId = ""
        var foundUser = false
        JsonReader(java.io.BufferedReader(reader, 16384)).use { r ->
            r.isLenient = true
            if (r.peek() != JsonToken.BEGIN_OBJECT) return null
            r.beginObject()
            while (r.hasNext()) {
                if (r.nextName() == "user" && r.peek() == JsonToken.BEGIN_OBJECT) {
                    foundUser = true
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "nickname" -> nextStringSafe(r).takeIf { it.isNotBlank() }?.let { nick = it }
                            "signature" -> sig = nextStringSafe(r).trim()
                            "follower_count" -> { val v = nextLongSafe(r, 0L); if (v > 0L) followers = v }
                            "mplatform_followers_count" -> { val v = nextLongSafe(r, 0L); if (followers == 0L && v > 0L) followers = v }
                            "total_favorited" -> totalFav = nextLongSafe(r, 0L)
                            "aweme_count" -> awemeCount = nextIntSafe(r, 0)
                            "avatar_medium" -> { val u = readFirstUrlFromObj(r); if (u.isNotBlank()) avatar = u }
                            "avatar_thumb" -> { val u = readFirstUrlFromObj(r); if (avatar.isBlank() && u.isNotBlank()) avatar = u }
                            "avatar_larger" -> { val u = readFirstUrlFromObj(r); if (avatar.isBlank() && u.isNotBlank()) avatar = u }
                            "room_id_str" -> nextStringSafe(r).takeIf { it.isNotBlank() && it != "0" }?.let { liveRoomId = it }
                            "room_id" -> { val rid = nextLongSafe(r, 0L); if (rid > 0L && liveRoomId.isBlank()) liveRoomId = rid.toString() }
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                } else r.skipValue()
            }
            r.endObject()
        }
        return if (foundUser) AuthorProfileInfo(secUid, nick, sig, followers, totalFav, awemeCount, avatar, liveRoomId) else null
    }

    fun parseAwemeListPage(
        reader: Reader,
        qualityPref: VideoQualityPref,
        codecPref: VideoCodecPref,
        cursorKey: String = "max_cursor"
    ): StreamAwemePage {
        var sc = -1
        var nextCur = 0L
        var hasMore = false
        val items = ArrayList<ShortVideoItem>(20)
        JsonReader(java.io.BufferedReader(reader, 16384)).use { r ->
            r.isLenient = true
            if (r.peek() != JsonToken.BEGIN_OBJECT) return StreamAwemePage(-1, emptyList(), 0L, false)
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "status_code" -> sc = nextIntSafe(r, -1)
                    cursorKey -> nextCur = nextLongSafe(r, 0L)
                    "cursor" -> if (nextCur == 0L) nextCur = nextLongSafe(r, 0L) else r.skipValue()
                    "has_more" -> hasMore = nextBoolOrIntSafe(r)
                    "aweme_list" -> {
                        if (r.peek() == JsonToken.BEGIN_ARRAY) {
                            r.beginArray()
                            while (r.hasNext()) {
                                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                    readAwemeItem(r, qualityPref, codecPref)?.let { items.add(it) }
                                } else r.skipValue()
                            }
                            r.endArray()
                        } else r.skipValue()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        return StreamAwemePage(sc, items, nextCur, hasMore)
    }

    private data class StreamCand(
        val urls: List<String>, val w: Int, val h: Int,
        val codec: VideoCodecPref, val codecLabel: String, val br: Long
    )

    private fun readAwemeItem(
        r: JsonReader,
        qualityPref: VideoQualityPref,
        codecPref: VideoCodecPref
    ): ShortVideoItem? {
        var awemeId = ""
        var desc = ""
        var createTime = 0L
        var isTop = false
        var authorName = "抖音创作者"
        var authorId = ""
        var authorUid = ""
        var authorAvatar = ""
        var liveRoomId = ""
        var followStatus = 0
        var likeCount = 0L
        var commentCount = 0L
        var collectCount = 0L
        var shareCount = 0L
        var mixId = ""
        var mixName = ""
        var mixCurEp = 0
        var mixTotalEp = 0

        var awemeType = 0
        val imagePostUrls = ArrayList<String>(12)
        var imagePostW = 1080
        var imagePostH = 1920
        var musicUrl = ""
        var durationMs = 0L
        var vWidth = 1080
        var vHeight = 1920
        var coverUrl = ""
        var playUri = ""
        var playUrls = emptyList<String>()
        var h264Uri = ""
        var h264Urls = emptyList<String>()
        var bitRates = emptyList<StreamCand>()
        var hasVideo = false

        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "aweme_id" -> awemeId = nextStringSafe(r)
                "aweme_type" -> awemeType = nextIntSafe(r, 0)
                "images" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                    r.beginArray()
                    while (r.hasNext()) {
                        if (r.peek() == JsonToken.BEGIN_OBJECT) {
                            var imgW = 0; var imgH = 0
                            var bestUrl = ""
                            r.beginObject()
                            while (r.hasNext()) {
                                when (r.nextName()) {
                                    "width" -> imgW = nextIntSafe(r, 0)
                                    "height" -> imgH = nextIntSafe(r, 0)
                                    "url_list" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                        r.beginArray()
                                        while (r.hasNext()) {
                                            val u = nextStringSafe(r)
                                            if (u.startsWith("http")) {
                                                if (bestUrl.isBlank() || ((bestUrl.contains(".heic", true) || bestUrl.contains(".avif", true)) && !u.contains(".heic", true) && !u.contains(".avif", true))) {
                                                    bestUrl = u
                                                }
                                            }
                                        }
                                        r.endArray()
                                    } else r.skipValue()
                                    else -> r.skipValue()
                                }
                            }
                            r.endObject()
                            if (bestUrl.isNotBlank()) {
                                if (imagePostUrls.isEmpty() && imgW > 0 && imgH > 0) { imagePostW = imgW; imagePostH = imgH }
                                imagePostUrls.add(bestUrl)
                            }
                        } else r.skipValue()
                    }
                    r.endArray()
                } else r.skipValue()
                "music" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "play_url" -> {
                                val u = readFirstUrlFromObj(r)
                                if (u.isNotBlank() && musicUrl.isBlank()) musicUrl = u
                            }
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                } else r.skipValue()
                "desc" -> desc = nextStringSafe(r).trim()
                "create_time" -> createTime = nextLongSafe(r, 0L)
                "is_top" -> isTop = nextIntSafe(r, 0) == 1
                "author" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "nickname" -> nextStringSafe(r).takeIf { it.isNotBlank() }?.let { authorName = it }
                            "sec_uid" -> authorId = nextStringSafe(r)
                            "uid" -> authorUid = nextStringSafe(r)
                            "follow_status" -> followStatus = nextIntSafe(r, 0)
                            "avatar_medium" -> { val u = readFirstUrlFromObj(r); if (u.isNotBlank()) authorAvatar = u }
                            "avatar_thumb" -> { val u = readFirstUrlFromObj(r); if (authorAvatar.isBlank() && u.isNotBlank()) authorAvatar = u }
                            "avatar_larger" -> { val u = readFirstUrlFromObj(r); if (authorAvatar.isBlank() && u.isNotBlank()) authorAvatar = u }
                            "room_id_str" -> nextStringSafe(r).takeIf { it.isNotBlank() && it != "0" }?.let { liveRoomId = it }
                            "room_id" -> { val rid = nextLongSafe(r, 0L); if (rid > 0L && liveRoomId.isBlank()) liveRoomId = rid.toString() }
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                } else r.skipValue()
                "statistics" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "digg_count" -> likeCount = nextLongSafe(r, 0L)
                            "comment_count" -> commentCount = nextLongSafe(r, 0L)
                            "collect_count" -> collectCount = nextLongSafe(r, 0L)
                            "share_count" -> shareCount = nextLongSafe(r, 0L)
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                } else r.skipValue()
                "mix_info" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "mix_id" -> mixId = nextStringSafe(r)
                            "mix_name" -> mixName = nextStringSafe(r)
                            "statis" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                r.beginObject()
                                while (r.hasNext()) {
                                    when (r.nextName()) {
                                        "current_episode" -> mixCurEp = nextIntSafe(r, 0)
                                        "updated_to_episode" -> mixTotalEp = nextIntSafe(r, 0)
                                        else -> r.skipValue()
                                    }
                                }
                                r.endObject()
                            } else r.skipValue()
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                } else r.skipValue()
                "video" -> if (r.peek() == JsonToken.BEGIN_OBJECT) {
                    hasVideo = true
                    val brList = ArrayList<StreamCand>(6)
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "duration" -> durationMs = nextLongSafe(r, 0L)
                            "width" -> vWidth = nextIntSafe(r, 1080)
                            "height" -> vHeight = nextIntSafe(r, 1920)
                            "cover" -> { val u = readFirstUrlFromObj(r); if (u.isNotBlank()) coverUrl = u }
                            "origin_cover" -> { val u = readFirstUrlFromObj(r); if (coverUrl.isBlank() && u.isNotBlank()) coverUrl = u }
                            "play_addr" -> {
                                val (u, list, w, h) = readAddrObj(r)
                                if (u.isNotBlank()) playUri = u
                                if (list.isNotEmpty()) playUrls = list
                                if (w > 0) vWidth = w
                                if (h > 0) vHeight = h
                            }
                            "play_addr_h264" -> {
                                val (u, list, _, _) = readAddrObj(r)
                                if (u.isNotBlank()) h264Uri = u
                                if (list.isNotEmpty()) h264Urls = list
                            }
                            "bit_rate" -> if (r.peek() == JsonToken.BEGIN_ARRAY) {
                                r.beginArray()
                                while (r.hasNext()) {
                                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                        readBitRateCand(r, vWidth, vHeight)?.let { brList.add(it) }
                                    } else r.skipValue()
                                }
                                r.endArray()
                            } else r.skipValue()
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                    bitRates = brList
                } else r.skipValue()
                else -> r.skipValue()
            }
        }
        r.endObject()

        if (awemeId.isBlank()) return null
        if ((awemeType == 68 || awemeType == 2 || awemeType == 150 || !hasVideo) && imagePostUrls.isNotEmpty()) {
            val firstCover = coverUrl.ifBlank { imagePostUrls.first() }
            return ShortVideoItem(
                awemeId = awemeId, desc = desc, authorName = authorName, authorId = authorId, authorUid = authorUid, authorAvatarUrl = authorAvatar, liveRoomId = liveRoomId,
                videoUrl = musicUrl, backupUrls = emptyList(), coverUrl = firstCover,
                durationMs = durationMs.coerceAtLeast(imagePostUrls.size * 3800L), width = imagePostW, height = imagePostH,
                codecLabel = if (musicUrl.isNotBlank()) "BGM" else "纯图",
                resolutionLabel = "图文 ${imagePostUrls.size}P",
                likeCount = likeCount, commentCount = commentCount, collectCount = collectCount, shareCount = shareCount,
                createTimeSec = createTime, followStatus = followStatus,
                mixId = mixId, mixName = mixName, mixCurrentEpisode = mixCurEp, mixTotalEpisodes = mixTotalEp,
                h264FallbackUrl = "", isTop = isTop,
                isImagePost = true, imageUrls = imagePostUrls, musicUrl = musicUrl
            )
        }
        if (!hasVideo) return null
        val sel = selectStream(bitRates, playUrls, vWidth, vHeight, qualityPref, codecPref) ?: return null
        val finalUri = playUri.ifBlank { h264Uri }
        val playRedirectUrl = if (finalUri.isNotBlank()) {
            DouyinEndpoints.apiUrl("/aweme/v1/play/")
                .addQueryParameter("video_id", finalUri)
                .addQueryParameter("ratio", "1080p")
                .addQueryParameter("line", "0")
                .build().toString()
        } else ""
        val nonPrimeUrls = (sel.urls + h264Urls).filter { !it.contains("v3-web-prime") }.distinct()
        val primaryUrl = playRedirectUrl.ifBlank { nonPrimeUrls.firstOrNull() ?: sel.urls.first() }
        val h264Fallback = playRedirectUrl.ifBlank { h264Urls.firstOrNull { it != primaryUrl }.orEmpty() }
        val allBackups = (nonPrimeUrls + sel.urls + h264Urls).distinct().filter { it != primaryUrl }

        return ShortVideoItem(
            awemeId = awemeId, desc = desc, authorName = authorName, authorId = authorId, authorUid = authorUid, authorAvatarUrl = authorAvatar, liveRoomId = liveRoomId,
            videoUrl = primaryUrl, backupUrls = allBackups, coverUrl = coverUrl,
            durationMs = durationMs, width = sel.w, height = sel.h, codecLabel = sel.codecLabel,
            resolutionLabel = when {
                minOf(sel.w, sel.h) >= 2160 || maxOf(sel.w, sel.h) >= 3840 -> "4K"
                minOf(sel.w, sel.h) >= 1440 -> "2K"
                minOf(sel.w, sel.h) >= 1080 -> "1080P"
                minOf(sel.w, sel.h) >= 720 -> "720P"
                else -> "540P"
            },
            likeCount = likeCount, commentCount = commentCount, collectCount = collectCount, shareCount = shareCount,
            createTimeSec = createTime, followStatus = followStatus,
            mixId = mixId, mixName = mixName, mixCurrentEpisode = mixCurEp, mixTotalEpisodes = mixTotalEp,
            h264FallbackUrl = h264Fallback, isTop = isTop
        )
    }

    private data class AddrInfo(val uri: String, val urls: List<String>, val w: Int, val h: Int)

    private fun readAddrObj(r: JsonReader): AddrInfo {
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

    private fun readBitRateCand(r: JsonReader, defW: Int, defH: Int): StreamCand? {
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

    private fun selectStream(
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

    private fun readFirstUrlFromObj(r: JsonReader): String {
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

    private fun nextStringSafe(r: JsonReader): String = when (r.peek()) {
        JsonToken.STRING -> r.nextString()
        JsonToken.NUMBER -> r.nextString()
        JsonToken.BOOLEAN -> r.nextBoolean().toString()
        JsonToken.NULL -> { r.nextNull(); "" }
        else -> { r.skipValue(); "" }
    }

    private fun nextIntSafe(r: JsonReader, def: Int): Int = when (r.peek()) {
        JsonToken.NUMBER -> runCatching { r.nextInt() }.getOrElse { runCatching { r.nextDouble().toInt() }.getOrDefault(def) }
        JsonToken.STRING -> r.nextString().toIntOrNull() ?: def
        JsonToken.BOOLEAN -> if (r.nextBoolean()) 1 else 0
        JsonToken.NULL -> { r.nextNull(); def }
        else -> { r.skipValue(); def }
    }

    private fun nextLongSafe(r: JsonReader, def: Long): Long = when (r.peek()) {
        JsonToken.NUMBER -> runCatching { r.nextLong() }.getOrElse { runCatching { r.nextDouble().toLong() }.getOrDefault(def) }
        JsonToken.STRING -> r.nextString().toLongOrNull() ?: def
        JsonToken.NULL -> { r.nextNull(); def }
        else -> { r.skipValue(); def }
    }

    private fun nextBoolOrIntSafe(r: JsonReader): Boolean = when (r.peek()) {
        JsonToken.BOOLEAN -> r.nextBoolean()
        JsonToken.NUMBER -> runCatching { r.nextInt() != 0 }.getOrDefault(false)
        JsonToken.STRING -> { val s = r.nextString(); s == "1" || s.equals("true", true) }
        JsonToken.NULL -> { r.nextNull(); false }
        else -> { r.skipValue(); false }
    }

    fun parseRichComments(reader: Reader): StreamRichCommentsPage {
        var sc = -1
        var nextCur = 0
        var hasMore = false
        var total = 0L
        val out = ArrayList<CommentItem>(24)
        JsonReader(java.io.BufferedReader(reader, 16384)).use { r ->
            r.isLenient = true
            if (r.peek() != JsonToken.BEGIN_OBJECT) return StreamRichCommentsPage(-1, emptyList())
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "status_code" -> sc = nextIntSafe(r, -1)
                    "cursor" -> nextCur = nextIntSafe(r, 0)
                    "has_more" -> hasMore = nextBoolOrIntSafe(r)
                    "total" -> total = nextLongSafe(r, 0L)
                    "comments" -> {
                        if (r.peek() == JsonToken.BEGIN_ARRAY) {
                            r.beginArray()
                            while (r.hasNext()) {
                                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                    readRichComment(r)?.let { out.add(it) }
                                } else r.skipValue()
                            }
                            r.endArray()
                        } else r.skipValue()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        return StreamRichCommentsPage(sc, out, nextCur, hasMore, total)
    }

    private fun readRichComment(r: JsonReader): CommentItem? {
        var cid = ""
        var text = ""
        var nick = ""
        var avatar = ""
        var digg = 0L
        var createTime = 0L
        var ipLabel = ""
        var isAuthor = false
        var isAuthorDigged = false
        var isTop = false
        var replyTotal = 0
        var imgThumb = ""
        var imgFull = ""
        var stickerUrl = ""
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "cid" -> cid = nextStringSafe(r)
                "text" -> text = nextStringSafe(r).trim()
                "digg_count" -> digg = nextLongSafe(r, 0L)
                "create_time" -> createTime = nextLongSafe(r, 0L)
                "ip_label" -> ipLabel = nextStringSafe(r).trim()
                "is_author_digged" -> isAuthorDigged = nextBoolOrIntSafe(r)
                "stick_position" -> if (nextIntSafe(r, 0) > 0) isTop = true
                "reply_comment_total" -> replyTotal = nextIntSafe(r, 0)
                "label_text" -> {
                    val lt = nextStringSafe(r)
                    if (lt.contains("作者")) isAuthor = true
                }
                "user" -> {
                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                        r.beginObject()
                        while (r.hasNext()) {
                            when (r.nextName()) {
                                "nickname" -> nick = nextStringSafe(r)
                                "avatar_thumb" -> avatar = readFirstUrlFromObj(r)
                                else -> r.skipValue()
                            }
                        }
                        r.endObject()
                    } else r.skipValue()
                }
                "image_list" -> {
                    if (r.peek() == JsonToken.BEGIN_ARRAY) {
                        r.beginArray()
                        while (r.hasNext()) {
                            if (r.peek() == JsonToken.BEGIN_OBJECT && imgThumb.isBlank()) {
                                r.beginObject()
                                while (r.hasNext()) {
                                    when (r.nextName()) {
                                        "medium_url" -> if (imgThumb.isBlank()) imgThumb = readFirstUrlFromObj(r) else r.skipValue()
                                        "origin_url" -> if (imgFull.isBlank()) imgFull = readFirstUrlFromObj(r) else r.skipValue()
                                        else -> r.skipValue()
                                    }
                                }
                                r.endObject()
                            } else r.skipValue()
                        }
                        r.endArray()
                    } else r.skipValue()
                }
                "sticker" -> {
                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                        r.beginObject()
                        while (r.hasNext()) {
                            when (r.nextName()) {
                                "static_url", "animate_url", "sticker_url" -> {
                                    val u = readFirstUrlFromObj(r)
                                    if (u.isNotBlank() && stickerUrl.isBlank()) stickerUrl = u
                                }
                                else -> r.skipValue()
                            }
                        }
                        r.endObject()
                    } else r.skipValue()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        if (imgThumb.isBlank() && imgFull.isNotBlank()) imgThumb = imgFull
        if (imgFull.isBlank() && imgThumb.isNotBlank()) imgFull = imgThumb
        if (cid.isBlank() && text.isBlank() && imgThumb.isBlank() && stickerUrl.isBlank()) return null
        return CommentItem(cid, text, nick, avatar, digg, createTime, ipLabel, isAuthor, isAuthorDigged, isTop, replyTotal, imgThumb, imgFull, stickerUrl)
    }

    fun parseSearchVideosPage(
        reader: Reader,
        qPref: VideoQualityPref,
        cPref: VideoCodecPref
    ): StreamAwemePage {
        var sc = -1
        var nextCur = 0L
        var hasMore = false
        val out = ArrayList<ShortVideoItem>(20)
        JsonReader(java.io.BufferedReader(reader, 16384)).use { r ->
            r.isLenient = true
            if (r.peek() != JsonToken.BEGIN_OBJECT) return StreamAwemePage(-1, emptyList(), 0L, false)
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "status_code" -> sc = nextIntSafe(r, -1)
                    "cursor" -> nextCur = nextLongSafe(r, 0L)
                    "has_more" -> hasMore = nextBoolOrIntSafe(r)
                    "data" -> {
                        if (r.peek() == JsonToken.BEGIN_ARRAY) {
                            r.beginArray()
                            while (r.hasNext()) {
                                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                    r.beginObject()
                                    while (r.hasNext()) {
                                        when (r.nextName()) {
                                            "aweme_info" -> {
                                                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                                    readAwemeItem(r, qPref, cPref)?.let { out.add(it) }
                                                } else r.skipValue()
                                            }
                                            else -> r.skipValue()
                                        }
                                    }
                                    r.endObject()
                                } else r.skipValue()
                            }
                            r.endArray()
                        } else r.skipValue()
                    }
                    "aweme_list" -> {
                        if (r.peek() == JsonToken.BEGIN_ARRAY) {
                            r.beginArray()
                            while (r.hasNext()) {
                                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                    readAwemeItem(r, qPref, cPref)?.let { out.add(it) }
                                } else r.skipValue()
                            }
                            r.endArray()
                        } else r.skipValue()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        return StreamAwemePage(sc, out, nextCur, hasMore)
    }

    fun parseSearchUsersPage(reader: Reader): StreamSearchUsersPage {
        var sc = -1
        var nextCur = 0
        var hasMore = false
        val out = ArrayList<SearchUserItem>(20)
        JsonReader(java.io.BufferedReader(reader, 16384)).use { r ->
            r.isLenient = true
            if (r.peek() != JsonToken.BEGIN_OBJECT) return StreamSearchUsersPage(-1, emptyList())
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "status_code" -> sc = nextIntSafe(r, -1)
                    "cursor" -> nextCur = nextIntSafe(r, 0)
                    "has_more" -> hasMore = nextBoolOrIntSafe(r)
                    "user_list" -> {
                        if (r.peek() == JsonToken.BEGIN_ARRAY) {
                            r.beginArray()
                            while (r.hasNext()) {
                                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                    r.beginObject()
                                    while (r.hasNext()) {
                                        when (r.nextName()) {
                                            "user_info" -> {
                                                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                                                    var secUid = ""
                                                    var nick = ""
                                                    var avatar = ""
                                                    var followers = 0L
                                                    var sig = ""
                                                    r.beginObject()
                                                    while (r.hasNext()) {
                                                        when (r.nextName()) {
                                                            "sec_uid" -> secUid = nextStringSafe(r)
                                                            "nickname" -> nick = nextStringSafe(r)
                                                            "signature" -> sig = nextStringSafe(r).trim()
                                                            "follower_count" -> followers = nextLongSafe(r, 0L)
                                                            "avatar_thumb" -> avatar = readFirstUrlFromObj(r)
                                                            else -> r.skipValue()
                                                        }
                                                    }
                                                    r.endObject()
                                                    if (secUid.isNotBlank()) out.add(SearchUserItem(secUid, nick, avatar, followers, sig))
                                                } else r.skipValue()
                                            }
                                            else -> r.skipValue()
                                        }
                                    }
                                    r.endObject()
                                } else r.skipValue()
                            }
                            r.endArray()
                        } else r.skipValue()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        return StreamSearchUsersPage(sc, out, nextCur, hasMore)
    }

}
