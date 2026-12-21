package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.sources.ShoutboxFetchResult
import com.tanos.inami.network.comments.OnlineCommentCandidate
import com.tanos.inami.network.comments.OnlineCommentService
import com.tanos.inami.network.comments.OnlineCommentsPage
import com.tanos.inami.network.comments.OnlineComment
import com.tanos.inami.data.CommentProvider
import com.tanos.inami.data.EnrichedComment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test

class CommunityCommentsFetcherTest {

    @Test
    fun `youtube tries matching second result when first has no comments`() {
        val gateway = FakeNewPipeGateway(
            searches = mapOf(
                OnlineCommentService.YOUTUBE to listOf(
                    candidate("unrelated", "Something Else", "Someone"),
                    candidate("matching", "Creep (Official Audio)", "Radiohead"),
                ),
            ),
            pages = mapOf("matching" to page(comment("found on youtube"))),
        )

        val result = fetcher(gateway).fetchNow("Radiohead", "Creep")

        assertTrue(result.completed)
        assertEquals("Community", result.source)
        assertEquals(listOf("unrelated", "matching"), gateway.fetchedUrls)
    }

    @Test
    fun `youtube skips second result below seventy percent then uses soundcloud title match`() {
        val timestamped = comment("timed comment", positionMs = 42_000L)
        val gateway = FakeNewPipeGateway(
            searches = mapOf(
                OnlineCommentService.YOUTUBE to listOf(
                    candidate("youtube-1", "No comments", "Uploader"),
                    candidate("youtube-2", "A Different Song", "Another Artist"),
                ),
                OnlineCommentService.SOUNDCLOUD to listOf(
                    candidate("soundcloud-1", "Creep", "Unrelated uploader name"),
                ),
            ),
            pages = mapOf("soundcloud-1" to page(timestamped)),
        )

        val result = fetcher(gateway).fetchNow("Radiohead", "Creep")

        assertEquals("Community", result.source)
        assertEquals(setOf("youtube-1", "soundcloud-1"), gateway.fetchedUrls.toSet())
        assertEquals(2, gateway.fetchedUrls.size)
        assertEquals(42_000L, result.comments.single().streamPositionMs)
    }

    @Test
    fun `stream youtube url is attempted before search results`() {
        val gateway = FakeNewPipeGateway(
            pages = mapOf("https://youtu.be/exact" to page(comment("stream comment"))),
        )

        val result = fetcher(gateway).fetchNow(
            artist = "Radiohead",
            title = "Creep",
            sourceUrl = "https://youtu.be/exact",
        )

        assertEquals(listOf("https://youtu.be/exact"), gateway.fetchedUrls)
        assertEquals(listOf(OnlineCommentService.SOUNDCLOUD), gateway.searchedServices)
        assertEquals("stream comment", result.comments.single().text)
    }

    @Test
    fun `youtube and soundcloud comments are merged`() {
        val gateway = FakeNewPipeGateway(
            searches = mapOf(
                OnlineCommentService.YOUTUBE to listOf(candidate("youtube", "Creep", "Radiohead")),
                OnlineCommentService.SOUNDCLOUD to listOf(candidate("soundcloud", "Creep", "Radiohead")),
            ),
            pages = mapOf(
                "youtube" to page(comment("youtube comment")),
                "soundcloud" to page(comment("soundcloud comment")),
            ),
        )

        val result = fetcher(gateway).fetchNow("Radiohead", "Creep")

        assertEquals(listOf("youtube comment", "soundcloud comment"), result.comments.map { it.text })
        assertEquals(listOf("youtube comment"), result.providerComments[CommentProvider.YOUTUBE]?.map { it.text })
        assertEquals(listOf("soundcloud comment"), result.providerComments[CommentProvider.SOUNDCLOUD]?.map { it.text })
        assertFalse(CommentProvider.LAST_FM in result.providerComments)
    }

    @Test
    fun `soundcloud and lastfm comments are merged`() {
        val gateway = FakeNewPipeGateway(
            searches = mapOf(
                OnlineCommentService.SOUNDCLOUD to listOf(candidate("soundcloud", "Creep", "Radiohead")),
            ),
            pages = mapOf("soundcloud" to page(comment("soundcloud comment"))),
        )
        val lastFmComment = EnrichedComment("Last.fm", "lastfm-user", "lastfm comment", "", "")

        val result = fetcher(
            gateway,
            ShoutboxFetchResult(listOf(lastFmComment), completed = true),
        ).fetchNow("Radiohead", "Creep")

        assertEquals(listOf("soundcloud comment", "lastfm comment"), result.comments.map { it.text })
        assertEquals(listOf("soundcloud comment"), result.providerComments[CommentProvider.SOUNDCLOUD]?.map { it.text })
        assertEquals(listOf("lastfm comment"), result.providerComments[CommentProvider.LAST_FM]?.map { it.text })
        assertFalse(CommentProvider.YOUTUBE in result.providerComments)
    }

    @Test
    fun `duplicate comments from different providers are removed`() {
        val gateway = FakeNewPipeGateway(
            searches = mapOf(
                OnlineCommentService.YOUTUBE to listOf(candidate("youtube", "Creep", "Radiohead")),
                OnlineCommentService.SOUNDCLOUD to listOf(candidate("soundcloud", "Creep", "Radiohead")),
            ),
            pages = mapOf(
                "youtube" to page(comment("Duplicate comment")),
                "soundcloud" to page(comment("duplicate comment ")), // casing and whitespace
            ),
        )

        val result = fetcher(gateway).fetchNow("Radiohead", "Creep")

        assertEquals(1, result.comments.size)
        assertEquals("Duplicate comment", result.comments.single().text)
    }

    @Test
    fun `all empty providers mark comments failed and log all services`() {
        val gateway = FakeNewPipeGateway()

        val result = fetcher(gateway).fetchNow("Radiohead", "Creep")

        assertFalse(result.completed)
        assertTrue(result.comments.isEmpty())
        assertEquals(
            listOf(
                CommunityCommentsFetcher.YOUTUBE_SERVICE,
                CommunityCommentsFetcher.SOUNDCLOUD_SERVICE,
                CommunityCommentsFetcher.LAST_FM_SERVICE,
            ),
            result.attempts.map { it.service },
        )
        assertTrue(result.attempts.none { it.worked })
    }

    @Test
    fun `initial fetch exposes continuation and loadMore follows it once`() = runBlocking {
        val gateway = FakeNewPipeGateway(
            searches = mapOf(OnlineCommentService.YOUTUBE to listOf(candidate("video", "Creep", "Radiohead"))),
            pages = mapOf("video" to page(comment("page one"), continuation = "token-1")),
            morePages = mapOf("token-1" to page(comment("page two"))),
        )
        val comments = fetcher(gateway)

        val first = comments.fetchNow("Radiohead", "Creep")
        assertEquals(listOf("page one"), first.comments.map { it.text })
        assertEquals("token-1", first.continuations[CommentProvider.YOUTUBE])

        val second = runBlocking { comments.loadMore("Radiohead", "Creep") }
        assertEquals(listOf("page two"), second.comments.map { it.text })
        assertEquals(listOf(Triple("video", "token-1", CommunityCommentsFetcher.COMMENTS_PER_LOAD)), gateway.moreCalls)

        val third = runBlocking { comments.loadMore("Radiohead", "Creep") }
        assertTrue(third.comments.isEmpty())
        assertTrue(gateway.moreCalls.none { it.second == "token-2" })
    }

    @Test
    fun `loadMore on a song fetched from cache re-resolves and skips seen comments`() = runBlocking {
        val sameFirstPage = page(comment("cached one"), comment("cached two"), continuation = "token-1")
        val gateway = FakeNewPipeGateway(
            pages = mapOf(
                "https://youtu.be/exact" to sameFirstPage,
                "cached-first" to sameFirstPage,
            ),
            morePages = mapOf("token-1" to page(comment("fresh page two"))),
        )
        val comments = fetcher(gateway)

        val first = comments.fetchNow(
            artist = "Radiohead",
            title = "Creep",
            sourceUrl = "https://youtu.be/exact",
        )
        assertTrue(first.completed)

        val more = runBlocking { comments.loadMore("Radiohead", "Creep", sourceUrl = "https://youtu.be/exact") }
        assertEquals(listOf("fresh page two"), more.comments.map { it.text })
        assertTrue(more.completed)
    }

    @Test
    fun `providers race instead of waiting on each other`() {
        val soundCloudSearched = java.util.concurrent.CountDownLatch(1)
        val youtubeSawSoundCloud = java.util.concurrent.atomic.AtomicBoolean(false)
        val gateway = FakeNewPipeGateway(
            searches = mapOf(
                OnlineCommentService.YOUTUBE to listOf(candidate("yt", "Creep", "Radiohead")),
                OnlineCommentService.SOUNDCLOUD to listOf(candidate("sc", "Creep", "Radiohead")),
            ),
            pages = mapOf("yt" to page(comment("from youtube")), "sc" to page(comment("from soundcloud"))),
            onSearch = { service ->
                when (service) {
                    OnlineCommentService.SOUNDCLOUD -> soundCloudSearched.countDown()
                    OnlineCommentService.YOUTUBE ->
                        youtubeSawSoundCloud.set(soundCloudSearched.await(2, java.util.concurrent.TimeUnit.SECONDS))
                }
            },
        )

        val result = fetcher(gateway).fetchNow("Radiohead", "Creep")

        assertTrue(youtubeSawSoundCloud.get())
        assertEquals(listOf("from youtube", "from soundcloud"), result.comments.map { it.text })
        assertEquals(setOf(CommentProvider.YOUTUBE, CommentProvider.SOUNDCLOUD), result.providerComments.keys)
    }

    @Test
    fun `interactive fetch asks each source for its first page only`() {
        val gateway = FakeNewPipeGateway(
            searches = mapOf(OnlineCommentService.YOUTUBE to listOf(candidate("yt", "Creep", "Radiohead"))),
            pages = mapOf("yt" to page(comment("first page"))),
        )

        runBlocking {
            fetcher(gateway).fetch("Radiohead", "Creep", commentTarget = CommunityCommentsFetcher.FIRST_PAGE_TARGET)
        }

        assertEquals(setOf(CommunityCommentsFetcher.FIRST_PAGE_TARGET), gateway.fetchTargets.toSet())
    }

    private fun fetcher(
        gateway: FakeNewPipeGateway,
        lastFmResult: ShoutboxFetchResult = ShoutboxFetchResult(
            emptyList(),
            completed = false,
            diagnostic = "no Last.fm comments",
        ),
    ) = CommunityCommentsFetcher(
        online = gateway,
        lastFm = LastFmCommentGateway { _, _ -> lastFmResult },
    )

    private fun CommunityCommentsFetcher.fetchNow(artist: String, title: String, sourceUrl: String? = null) =
        runBlocking { fetch(artist, title, sourceUrl) }

    private fun candidate(url: String, title: String, uploader: String) =
        OnlineCommentCandidate(title = title, uploader = uploader, url = url)

    private fun comment(text: String, positionMs: Long? = null) = OnlineComment(
        author = "listener",
        text = text,
        avatarUrl = "avatar",
        postedAt = "2026-06-20T10:00:00Z",
        streamPositionMs = positionMs,
    )

    private fun page(vararg comments: OnlineComment, continuation: String? = null) = OnlineCommentsPage(
        comments = comments.toList(),
        commentsDisabled = false,
        extractionErrors = emptyList(),
        continuation = continuation,
    )
}

private class FakeNewPipeGateway(
    private val searches: Map<OnlineCommentService, List<OnlineCommentCandidate>> = emptyMap(),
    private val pages: Map<String, OnlineCommentsPage> = emptyMap(),
    private val morePages: Map<String, OnlineCommentsPage> = emptyMap(),
    private val onSearch: (OnlineCommentService) -> Unit = {},
) : OnlineCommentGateway {
    val fetchedUrls: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
    val searchedServices: MutableList<OnlineCommentService> = java.util.Collections.synchronizedList(mutableListOf())
    val moreCalls: MutableList<Triple<String, String, Int>> = java.util.Collections.synchronizedList(mutableListOf())
    val fetchTargets: MutableList<Int> = java.util.Collections.synchronizedList(mutableListOf())

    override fun supports(service: OnlineCommentService): Boolean = true

    override fun search(
        service: OnlineCommentService,
        query: String,
        limit: Int,
    ): List<OnlineCommentCandidate> {
        searchedServices += service
        onSearch(service)
        return searches[service].orEmpty().take(limit)
    }

    override fun fetchComments(service: OnlineCommentService, url: String, maxComments: Int): OnlineCommentsPage {
        fetchedUrls += url
        fetchTargets += maxComments
        return pages[url] ?: OnlineCommentsPage(emptyList(), false, emptyList())
    }

    override fun fetchMoreComments(
        service: OnlineCommentService,
        url: String,
        continuation: String,
        maxComments: Int,
    ): OnlineCommentsPage {
        moreCalls += Triple(url, continuation, maxComments)
        return morePages[continuation] ?: OnlineCommentsPage(emptyList(), false, emptyList())
    }
}
