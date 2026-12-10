package com.poixtig.pulso.data.api

import android.util.JsonReader
import android.util.JsonToken
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import java.io.Reader

import com.poixtig.pulso.data.api.DouyinJsonReaderExt.AddrInfo
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextBoolOrIntSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextIntSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextLongSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextStringSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.readAddrObj
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.readBitRateCand
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.readFirstUrlFromObj
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.selectStream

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

    fun parseDanmakuSegment(reader: Reader, startMs: Long, endMs: Long): StreamDanmakuSegment =
        DouyinDanmakuAndCommentParser.parseDanmakuSegment(reader, startMs, endMs)

    fun parseComments(reader: Reader): StreamCommentsResult =
        DouyinDanmakuAndCommentParser.parseComments(reader)

    fun parseRichComments(reader: Reader): StreamRichCommentsPage =
        DouyinDanmakuAndCommentParser.parseRichComments(reader)

    fun parseAuthorProfile(reader: Reader, secUid: String): AuthorProfileInfo? =
        DouyinSearchAndProfileParser.parseAuthorProfile(reader, secUid)

    fun parseSearchVideosPage(
        reader: Reader,
        qualityPref: VideoQualityPref = VideoQualityPref.AUTO,
        codecPref: VideoCodecPref = VideoCodecPref.AUTO,
    ): StreamAwemePage = DouyinSearchAndProfileParser.parseSearchVideosPage(reader, qualityPref, codecPref)

    fun parseSearchUsersPage(reader: Reader): StreamSearchUsersPage =
        DouyinSearchAndProfileParser.parseSearchUsersPage(reader)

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

    internal fun readAwemeItem(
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

}
