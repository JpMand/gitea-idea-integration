package com.github.jpmand.idea.plugin.gitea.pullrequest.ui

import com.github.jpmand.idea.plugin.gitea.data.GiteaImageLoader
import com.github.jpmand.idea.plugin.gitea.util.GiteaBundle
import com.github.jpmand.idea.plugin.gitea.util.GiteaUtil
import com.intellij.collaboration.ui.SimpleHtmlPane
import com.intellij.collaboration.ui.setHtmlBody
import com.intellij.openapi.application.UI
import com.intellij.openapi.util.text.HtmlBuilder
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.util.ui.UIUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.swing.JEditorPane

/**
 * A comment body as the Conversation tab and the diff/editor inlays both show it: the text as-is
 * (escaped, line breaks kept) right away, replaced by its rendered markdown once [render] returns.
 * An empty body shows a grey, italic "no description" note instead. A body is shown in a
 * [giteaHtmlPane], where a `<br>` ends the line.
 *
 * [imageLoader] fetches the body's `<img>` sources; without one Swing loads them itself, with no
 * token, so images that need an account (attachments of a private repository) show as broken. With
 * one, a click on an image opens nothing and a right-click offers to open it in the browser or in an
 * editor tab (see [installImageMenu]).
 */
@Suppress("UnstableApiUsage")
internal fun commentBodyPane(
    cs: CoroutineScope,
    body: String?,
    render: suspend (String) -> String? = { GiteaUtil.safeConvertMarkdownToHtml(it) },
    imageLoader: GiteaImageLoader? = null,
): JEditorPane {
    if (body.isNullOrBlank()) {
        return SimpleHtmlPane(HtmlChunk.text(GiteaBundle.message("pull.request.timeline.no.body")).italic().toString()).apply {
            foreground = UIUtil.getContextHelpForeground()
        }
    }
    val pane = giteaHtmlPane(imageLoader).apply { setHtmlBody(plainTextHtml(body)) }
    if (imageLoader != null) installImageMenu(pane, cs, imageLoader)
    cs.launch {
        // Off the UI thread: callers' scopes usually run on it, and parsing many bodies there stutters.
        val html = withContext(Dispatchers.Default) { render(body) } ?: return@launch
        withContext(Dispatchers.UI) {
            pane.text = html
            pane.contentType = "text/html"
            if (imageLoader != null) unlinkImages(pane.document)
        }
    }
    return pane
}

/** [text] as HTML: escaped, with its line breaks kept. */
internal fun plainTextHtml(text: String): String =
    HtmlBuilder().appendWithSeparators(HtmlChunk.br(), text.lines().map { HtmlChunk.text(it) }).toString()
