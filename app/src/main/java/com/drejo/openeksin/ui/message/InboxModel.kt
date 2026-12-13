package com.drejo.openeksin.ui.message

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.drejo.openeksin.data.EksiRepository
import com.drejo.openeksin.data.model.MessageThread
import kotlinx.coroutines.CancellationException

/**
 * Inbox rows loaded so far plus the scroll position. It lives outside
 * [MessagesScreen], so returning from a conversation keeps both.
 * All functions must be called on the main thread.
 */
class InboxModel(private val repository: EksiRepository) {
    val threads = mutableStateListOf<MessageThread>()
    val listState = LazyListState()

    /** True once the first page has been shown. */
    var loaded by mutableStateOf(false)
        private set
    var hasMore by mutableStateOf(false)
        private set

    /** Why the first page could not be loaded; null while there is something to show. */
    var error by mutableStateOf<String?>(null)
        private set
    var loadMoreFailed by mutableStateOf(false)
        private set

    private var nextPage = 2
    private var loadingMore = false

    /** Loads the newest page and puts it on top of the older rows that are already loaded. */
    suspend fun refresh() {
        try {
            val first = repository.messages(1)
            val ids = first.threads.mapTo(HashSet()) { it.threadId }
            val older = threads.filter { it.threadId !in ids }
            val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            threads.clear()
            threads.addAll(first.threads.distinctBy { it.threadId } + older)
            hasMore = nextPage <= first.pageCount
            error = null
            loaded = true
            if (atTop) listState.scrollToItem(0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!loaded) error = e.message ?: "yüklenemedi"
        }
    }

    /**
     * Appends the next older page. Rows move between pages when conversations change, so
     * known rows are skipped and pages without any new row are passed over.
     */
    suspend fun loadMore() {
        if (loadingMore) return
        loadingMore = true
        loadMoreFailed = false
        try {
            var added = false
            while (hasMore && !added) {
                val page = repository.messages(nextPage)
                val known = threads.mapTo(HashSet()) { it.threadId }
                val new = page.threads.filter { known.add(it.threadId) }
                threads.addAll(new)
                added = new.isNotEmpty()
                nextPage++
                hasMore = nextPage <= page.pageCount
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadMoreFailed = true
        } finally {
            loadingMore = false
        }
    }

    /** Clears the unread badge of a conversation that is being opened. */
    fun markRead(thread: MessageThread) {
        val i = threads.indexOfFirst { it.threadId == thread.threadId }
        if (i >= 0) threads[i] = threads[i].copy(unreadCount = "")
    }

    /** Drops a deleted conversation; the last page is read again because rows moved up by one. */
    fun remove(thread: MessageThread) {
        if (threads.removeAll { it.threadId == thread.threadId } && nextPage > 2) {
            nextPage--
            hasMore = true
        }
    }
}
