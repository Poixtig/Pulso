package com.poixtig.pulso.data.api

import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import okhttp3.OkHttpClient

/**
 * Facade delegating to decoupled domain APIs:
 * - [DouyinExploreCore] (shared signing/request core)
 * - [DouyinSearchApi] (hot search, suggest, video & user search with fast anti-timeout fallback)
 * - [DouyinAuthorMixApi] (author profile/posts, mix episodes, single detail 403 recovery)
 * - [DouyinInteractApi] (danmaku, likes, rich comments & replies)
 */
object DouyinExploreApi {
    typealias SearchUsersResult = com.poixtig.pulso.data.api.SearchUsersResult

    fun cancelDanmakuRequests(client: OkHttpClient) = DouyinExploreCore.cancelDanmakuRequests(client)
    fun cancelExploreRequests(client: OkHttpClient) = DouyinExploreCore.cancelExploreRequests(client)

    suspend fun fetchDanmakuSegment(
        danmakuClient: OkHttpClient, sessionManager: DouyinSessionManager,
        awemeId: String, durationMs: Long, startMs: Long, endMs: Long
    ): StreamDanmakuSegment = DouyinInteractApi.fetchDanmakuSegment(danmakuClient, sessionManager, awemeId, durationMs, startMs, endMs)

    suspend fun fetchAuthorProfile(
        httpClient: OkHttpClient, webBridge: DouyinWebBridge, sessionManager: DouyinSessionManager, secUid: String
    ): AuthorProfileInfo? = DouyinAuthorMixApi.fetchAuthorProfile(httpClient, webBridge, sessionManager, secUid)

    suspend fun fetchAuthorVideos(
        httpClient: OkHttpClient, webBridge: DouyinWebBridge, sessionManager: DouyinSessionManager,
        secUid: String, maxCursor: Long = 0L,
        qPref: VideoQualityPref = VideoQualityPref.AUTO, cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ExplorePageResult = DouyinAuthorMixApi.fetchAuthorVideos(httpClient, webBridge, sessionManager, secUid, maxCursor, qPref, cPref)

    suspend fun fetchMixVideos(
        httpClient: OkHttpClient, webBridge: DouyinWebBridge, sessionManager: DouyinSessionManager,
        mixId: String, cursor: Long = 0L,
        qPref: VideoQualityPref = VideoQualityPref.AUTO, cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ExplorePageResult = DouyinAuthorMixApi.fetchMixVideos(httpClient, webBridge, sessionManager, mixId, cursor, qPref, cPref)

    suspend fun commitDigg(
        httpClient: OkHttpClient, webBridge: DouyinWebBridge, sessionManager: DouyinSessionManager,
        awemeId: String, digg: Boolean
    ): DiggResult = DouyinInteractApi.commitDigg(httpClient, webBridge, sessionManager, awemeId, digg)

    suspend fun fetchRichComments(
        httpClient: OkHttpClient, webBridge: DouyinWebBridge, sessionManager: DouyinSessionManager,
        awemeId: String, cursor: Int = 0, count: Int = 20
    ): StreamRichCommentsPage = DouyinInteractApi.fetchRichComments(httpClient, webBridge, sessionManager, awemeId, cursor, count)

    suspend fun fetchCommentReplies(
        httpClient: OkHttpClient, webBridge: DouyinWebBridge, sessionManager: DouyinSessionManager,
        awemeId: String, commentId: String, cursor: Int = 0, count: Int = 10
    ): StreamRichCommentsPage = DouyinInteractApi.fetchCommentReplies(httpClient, webBridge, sessionManager, awemeId, commentId, cursor, count)

    suspend fun fetchHotSearch(
        httpClient: OkHttpClient, sessionManager: DouyinSessionManager, webBridge: DouyinWebBridge? = null
    ): List<String> = DouyinSearchApi.fetchHotSearch(httpClient, sessionManager, webBridge)

    suspend fun fetchSearchSuggest(
        httpClient: OkHttpClient, sessionManager: DouyinSessionManager, keyword: String
    ): List<String> = DouyinSearchApi.fetchSearchSuggest(httpClient, sessionManager, keyword)

    suspend fun searchVideos(
        httpClient: OkHttpClient, webBridge: DouyinWebBridge, sessionManager: DouyinSessionManager,
        keyword: String, offset: Int = 0, tab: String = "video", sortType: Int = 0,
        qPref: VideoQualityPref = VideoQualityPref.AUTO, cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ExplorePageResult = DouyinSearchApi.searchVideos(httpClient, webBridge, sessionManager, keyword, offset, tab, sortType, qPref, cPref)

    suspend fun searchUsers(
        httpClient: OkHttpClient, webBridge: DouyinWebBridge, sessionManager: DouyinSessionManager,
        keyword: String, offset: Int = 0
    ): SearchUsersResult = DouyinSearchApi.searchUsers(httpClient, webBridge, sessionManager, keyword, offset)

    suspend fun fetchSingleVideoDetail(
        httpClient: OkHttpClient, webBridge: DouyinWebBridge, sessionManager: DouyinSessionManager,
        awemeId: String, qPref: VideoQualityPref = VideoQualityPref.AUTO, cPref: VideoCodecPref = VideoCodecPref.AUTO
    ): ShortVideoItem? = DouyinAuthorMixApi.fetchSingleVideoDetail(httpClient, webBridge, sessionManager, awemeId, qPref, cPref)
}
