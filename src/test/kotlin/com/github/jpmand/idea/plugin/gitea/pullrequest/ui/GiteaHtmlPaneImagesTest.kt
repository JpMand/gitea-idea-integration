package com.github.jpmand.idea.plugin.gitea.pullrequest.ui

import com.intellij.util.ui.HTMLEditorKitBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.awt.Point
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.URI
import javax.imageio.ImageIO
import javax.swing.JEditorPane
import javax.swing.SwingUtilities
import javax.swing.text.AttributeSet
import javax.swing.text.StyleConstants
import javax.swing.text.html.HTML
import javax.swing.text.html.HTMLDocument

/** The image helpers of the comment body pane, tried in a plain Swing editor pane as in [GiteaHtmlPaneTest]. */
class GiteaHtmlPaneImagesTest {

    /** How Gitea renders an attachment: an image linked to itself, under a caption and a link. */
    private val html = """<p>Caption <a href="https://gitea.example/docs">docs</a>:<br/>
        |<a href="https://gitea.example/attachments/1"><img src="https://gitea.example/attachments/1" width="120" height="80"/></a></p>
        |<p><a href="https://ci.example/build"><img src="https://gitea.example/badge.svg" width="60" height="20"/></a></p>""".trimMargin()

    private fun <T> withPane(block: (JEditorPane) -> T): T {
        var result: Result<T>? = null
        SwingUtilities.invokeAndWait {
            result = runCatching {
                val kit = HTMLEditorKitBuilder().replaceViewFactoryExtensions(*GITEA_HTML_PANE_EXTENSIONS.toTypedArray()).build()
                val pane = JEditorPane().apply { editorKit = kit; text = "<html><body>$html</body></html>" }
                pane.setSize(800, 400)
                pane.ui.getRootView(pane).setSize(800f, 400f) // lays the views out, as showing the pane does
                block(pane)
            }
        }
        return result!!.getOrThrow()
    }

    /** The `href` of the link around the text or image at each offset of [pane], without repeats. */
    private fun links(pane: JEditorPane): List<String> {
        val doc = pane.document as HTMLDocument
        return (0 until doc.length).mapNotNull { offset ->
            (doc.getCharacterElement(offset).attributes.getAttribute(HTML.Tag.A) as? AttributeSet)?.getAttribute(HTML.Attribute.HREF) as? String
        }.distinct()
    }

    /** The top-left corner of each image of [pane], where it is laid out. */
    private fun imageCorners(pane: JEditorPane): List<Point> {
        val doc = pane.document as HTMLDocument
        return (0 until doc.length)
            .filter { doc.getCharacterElement(it).attributes.getAttribute(StyleConstants.NameAttribute) == HTML.Tag.IMG }
            .map { pane.modelToView2D(it).bounds.location }
    }

    @Test
    fun `unlinkImages takes the links off images only`() {
        val links = withPane { pane ->
            unlinkImages(pane.document)
            links(pane)
        }

        assertEquals(listOf("https://gitea.example/docs"), links)
    }

    @Test
    fun `imageAt finds the image under the point with the link it had`() {
        val found = withPane { pane ->
            unlinkImages(pane.document)
            imageCorners(pane).map { imageAt(pane, Point(it.x + 10, it.y + 10)) }
        }

        assertEquals(
            listOf(
                HtmlImage("https://gitea.example/attachments/1", "https://gitea.example/attachments/1"),
                HtmlImage("https://gitea.example/badge.svg", "https://ci.example/build"),
            ),
            found,
        )
    }

    @Test
    fun `imageAt finds nothing over text or right of an image`() {
        withPane { pane ->
            val corner = imageCorners(pane).first()
            assertNull(imageAt(pane, Point(5, 5)))
            assertNull(imageAt(pane, Point(corner.x + 300, corner.y + 10)))
        }
    }

    @Test
    fun `imageFileName adds the format to a name without an extension`() {
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        val jpeg = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpeg", it) }.toByteArray()
        val svg = """<?xml version="1.0"?><svg xmlns="http://www.w3.org/2000/svg"/>""".toByteArray()

        assertEquals("a1b2.png", imageFileName(URI("https://gitea.example/acme/webapp/attachments/a1b2"), png))
        assertEquals("a1b2.jpg", imageFileName(URI("https://gitea.example/attachments/a1b2"), jpeg))
        assertEquals("badge.svg", imageFileName(URI("https://gitea.example/badge.svg"), svg))
        assertEquals("logo.svg", imageFileName(URI("https://gitea.example/logo"), svg))
        assertEquals("a1b2", imageFileName(URI("https://gitea.example/attachments/a1b2"), "not an image".toByteArray()))
    }
}
