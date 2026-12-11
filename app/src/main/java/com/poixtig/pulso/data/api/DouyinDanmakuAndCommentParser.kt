package com.poixtig.pulso.data.api

import android.util.JsonReader
import android.util.JsonToken
import java.io.Reader


import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextBoolOrIntSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextIntSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextLongSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextStringSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.readFirstUrlFromObj

internal object DouyinDanmakuAndCommentParser {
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
        var replyToUserName = ""
        var replyToReplyId = ""
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "cid" -> cid = nextStringSafe(r)
                "text" -> text = nextStringSafe(r).trim()
                "digg_count" -> digg = nextLongSafe(r, 0L)
                "create_time" -> createTime = nextLongSafe(r, 0L)
                "ip_label" -> ipLabel = nextStringSafe(r).trim()
                "reply_to_username" -> replyToUserName = nextStringSafe(r).trim()
                "reply_to_reply_id" -> replyToReplyId = nextStringSafe(r).trim()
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
        val effectiveReplyTo = if (replyToUserName.isNotBlank() && (replyToReplyId.isBlank() || replyToReplyId != "0")) replyToUserName else ""
        return CommentItem(cid, text, nick, avatar, digg, createTime, ipLabel, isAuthor, isAuthorDigged, isTop, replyTotal, imgThumb, imgFull, stickerUrl, effectiveReplyTo)
    }


}
