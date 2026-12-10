package com.poixtig.pulso.data.api

import android.util.JsonReader
import android.util.JsonToken
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import java.io.Reader


import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextBoolOrIntSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextIntSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextLongSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.nextStringSafe
import com.poixtig.pulso.data.api.DouyinJsonReaderExt.readFirstUrlFromObj

internal object DouyinSearchAndProfileParser {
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
                                                    DouyinStreamParser.readAwemeItem(r, qPref, cPref)?.let { out.add(it) }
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
                                    DouyinStreamParser.readAwemeItem(r, qPref, cPref)?.let { out.add(it) }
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
