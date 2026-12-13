package com.drejo.openeksin.data.scraper

import com.drejo.openeksin.data.model.InboxPage
import com.drejo.openeksin.data.model.Message
import com.drejo.openeksin.data.model.MessageThread
import org.jsoup.Jsoup

/** Raised when a message page does not have the expected layout (site change or expired session). */
class MessageLayoutException : Exception("mesaj sayfası okunamadı (site değişmiş veya oturum kapanmış olabilir)")

/**
 * Parses eksisozluk message pages (the "msg-v2" layout, live since December 2026):
 * the inbox is `.msg-list-page` with `li.msg-list-item` rows, a conversation is
 * `#msg-thread-body` with `.msg-row` bubbles (`from-them` / `from-me`) grouped
 * under `.msg-day-sep` day labels.
 */
object MessageScraper {

    /** Parses one inbox page; throws [MessageLayoutException] if this is not an inbox page. */
    fun parseInbox(html: String): InboxPage {
        val page = Jsoup.parse(html).selectFirst(".msg-list-page") ?: throw MessageLayoutException()
        val threads = page.select("li.msg-list-item").mapNotNull { item ->
            val link = item.attr("data-thread-url").ifEmpty {
                item.selectFirst("a.msg-list-thread-link")?.attr("href").orEmpty()
            }
            if (link.isEmpty()) return@mapNotNull null
            val time = item.selectFirst("time.msg-list-date")
            MessageThread(
                threadId = item.attr("data-thread-id").ifEmpty { link },
                link = link,
                nick = item.attr("data-nick").ifEmpty {
                    item.selectFirst(".msg-list-nick")?.text().orEmpty()
                }.trim(),
                unreadCount = item.attr("data-unread-count").takeIf { it != "0" }.orEmpty(),
                preview = item.selectFirst(".msg-list-preview")?.text()?.trim().orEmpty(),
                date = (time?.text()?.takeIf { it.isNotBlank() } ?: time?.attr("datetime")).orEmpty(),
            )
        }
        // The pager is missing when everything fits on one page.
        val pageCount = page.selectFirst(".msg-list-pager .pager")?.attr("data-pagecount")?.toIntOrNull()
        return InboxPage(threads, pageCount ?: 1)
    }

    /** Parses a conversation; each date is the day label plus the time of the message. */
    fun parseThread(html: String): List<Message> {
        val thread = Jsoup.parse(html).selectFirst("#msg-thread-body") ?: throw MessageLayoutException()
        var day = ""
        return thread.select(".msg-day-sep, .msg-row").mapNotNull { row ->
            if (row.hasClass("msg-day-sep")) {
                day = row.text().trim()
                return@mapNotNull null
            }
            val body = row.selectFirst(".msg-bubble-text")
            val segments = body?.let { HtmlSegmentParser.parse(it) }.orEmpty()
            val time = row.selectFirst(".msg-bubble-time time")?.text()?.trim().orEmpty()
            Message(
                incoming = !row.hasClass("from-me"),
                text = segments.joinToString("") { it.text }.trim(),
                segments = segments,
                date = "$day $time".trim(),
            )
        }
    }

    /**
     * The hidden fields of the reply form on a thread page (anti-forgery token,
     * recipient, thread id, reply flag), or null if the form is incomplete.
     */
    fun parseReplyFields(html: String): Map<String, String>? {
        val form = Jsoup.parse(html).selectFirst("#message-send-form") ?: return null
        val fields = form.select("input[type=hidden][name]").associate { it.attr("name") to it.attr("value") }
        val complete = listOf("__RequestVerificationToken", "To", "ThreadId").all { !fields[it].isNullOrEmpty() }
        return fields.takeIf { complete }
    }

    /** The new-message token from an entry/topic page (#message-send-form). */
    fun parseSendToken(html: String): String? {
        val doc = Jsoup.parse(html)
        return doc.selectFirst("#message-send-form input[name=__RequestVerificationToken]")
            ?.attr("value")
            ?: doc.selectFirst("input[name=__RequestVerificationToken]")?.attr("value")
    }
}
