package com.github.jpmand.idea.plugin.gitea.pullrequest.ui

import com.intellij.util.ui.HTMLEditorKitBuilder
import org.junit.Assert.assertEquals
import org.junit.Test
import javax.swing.JEditorPane
import javax.swing.SwingUtilities
import javax.swing.text.View

/**
 * The line breaks of [giteaHtmlPane]. The pane itself needs a running IDE, so its view factory
 * extensions ([GITEA_HTML_PANE_EXTENSIONS]) are tried here in a plain Swing editor pane.
 */
class GiteaHtmlPaneTest {

    /** The text of each laid-out line of [html], in a pane wide enough for all of it on one line. */
    private fun lines(html: String): List<String> {
        var result = emptyList<String>()
        SwingUtilities.invokeAndWait {
            val kit = HTMLEditorKitBuilder().replaceViewFactoryExtensions(*GITEA_HTML_PANE_EXTENSIONS.toTypedArray()).build()
            val pane = JEditorPane().apply { editorKit = kit; text = "<html><body>$html</body></html>" }
            pane.setSize(2000, 500)
            pane.preferredSize // lays the views out at that width
            result = rows(pane, pane.ui.getRootView(pane))
        }
        return result
    }

    private fun rows(pane: JEditorPane, view: View): List<String> =
        if (view.javaClass.name.endsWith("\$Row")) {
            listOf(pane.document.getText(view.startOffset, view.endOffset - view.startOffset).trim())
        } else {
            (0 until view.viewCount).flatMap { rows(pane, view.getView(it)) }
        }

    @Test
    fun `a br ends the line`() {
        assertEquals(listOf("line one", "line two"), lines("line one<br>line two"))
    }

    /** How Gitea renders a caption with an image on the next markdown line. */
    @Test
    fun `an image after a br starts its own line`() {
        val html = """<p dir="auto">In risposta 404:<br/>
            |<a href="https://gitea.example/a.png"><img src="https://gitea.example/a.png" width="350px"/></a></p>""".trimMargin()

        assertEquals(listOf("In risposta 404:", ""), lines(html))
    }
}
