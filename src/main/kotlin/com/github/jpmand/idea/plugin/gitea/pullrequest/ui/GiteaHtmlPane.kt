package com.github.jpmand.idea.plugin.gitea.pullrequest.ui

import com.intellij.collaboration.ui.HtmlEditorPaneUtil
import com.intellij.collaboration.ui.SimpleHtmlPane
import com.intellij.collaboration.ui.html.AsyncHtmlImageLoader
import com.intellij.ide.ui.AntialiasingType
import com.intellij.ui.BrowserHyperlinkListener
import com.intellij.ui.components.JBHtmlPane
import com.intellij.ui.components.JBHtmlPaneConfiguration
import com.intellij.ui.components.JBHtmlPaneStyleConfiguration
import com.intellij.util.ui.ExtendableHTMLViewFactory
import com.intellij.util.ui.GraphicsUtil
import com.intellij.util.ui.JBUI
import javax.swing.JEditorPane
import javax.swing.text.DefaultCaret
import javax.swing.text.Element
import javax.swing.text.StyleConstants
import javax.swing.text.View
import javax.swing.text.html.HTML
import javax.swing.text.html.InlineView

/**
 * A pane for rendered comment and description bodies: [SimpleHtmlPane] as the platform builds it,
 * plus [LineBreaks], so that a `<br>` starts a new line.
 *
 * In [SimpleHtmlPane] it doesn't: its tooltip extension ([HtmlEditorPaneUtil.CONTENT_TOOLTIP]) replaces
 * every [InlineView] with a plain one, Swing's line break view included, and a plain inline view is only a
 * place where the line *may* wrap. Gitea writes a `<br>` for each line break of a comment, so a caption and
 * the image on the next line would share a line, the image shrunk to the room left after the caption.
 *
 * [imageLoader] fetches the `<img>` sources, see [commentBodyPane].
 */
@Suppress("UnstableApiUsage")
internal fun giteaHtmlPane(imageLoader: AsyncHtmlImageLoader? = null): JEditorPane =
    JBHtmlPane(
        JBHtmlPaneStyleConfiguration.builder().build(),
        JBHtmlPaneConfiguration.builder()
            .customStyleSheet(SIMPLE_HTML_PANE_STYLE)
            .extensions(*GITEA_HTML_PANE_EXTENSIONS.toTypedArray())
            .build(),
    ).apply {
        isEditable = false
        isOpaque = false
        addHyperlinkListener(BrowserHyperlinkListener.INSTANCE)
        margin = JBUI.emptyInsets()
        GraphicsUtil.setAntialiasingType(this, AntialiasingType.getAATextInfoForSwingComponent())
        (caret as DefaultCaret).updatePolicy = DefaultCaret.NEVER_UPDATE
        if (imageLoader != null) document.putProperty(AsyncHtmlImageLoader.KEY, imageLoader)
        name = "Gitea HTML Pane"
    }

/** The view factory extensions of [giteaHtmlPane]: those of [SimpleHtmlPane], with [LineBreaks] added. */
@Suppress("UnstableApiUsage")
internal val GITEA_HTML_PANE_EXTENSIONS: List<ExtendableHTMLViewFactory.Extension> = listOf(
    ExtendableHTMLViewFactory.Extensions.WORD_WRAP,
    // Before CONTENT_TOOLTIP: the factory takes the first extension that replaces the view.
    LineBreaks,
    HtmlEditorPaneUtil.CONTENT_TOOLTIP,
    HtmlEditorPaneUtil.inlineIconExtension(HtmlEditorPaneUtil::class.java),
    HtmlEditorPaneUtil.IMAGES_EXTENSION,
)

/** The style sheet [SimpleHtmlPane] adds. */
private const val SIMPLE_HTML_PANE_STYLE = """
p {
    padding: 0 0 0 0;
}
p.custom_image {
    padding: 4px 0 4px 0;
}"""

/** Gives `<br>` a view that ends the line, as Swing's own (package-private) `BRView` does. */
private object LineBreaks : ExtendableHTMLViewFactory.Extension {
    override fun invoke(elem: Element, defaultView: View): View? =
        if (elem.attributes.getAttribute(StyleConstants.NameAttribute) == HTML.Tag.BR) LineBreakView(elem) else defaultView
}

private class LineBreakView(elem: Element) : InlineView(elem) {
    override fun getBreakWeight(axis: Int, pos: Float, len: Float): Int =
        if (axis == X_AXIS) ForcedBreakWeight else super.getBreakWeight(axis, pos, len)
}
