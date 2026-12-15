package com.github.jpmand.idea.plugin.gitea.pullrequest.ui

import com.github.jpmand.idea.plugin.gitea.data.GiteaImageLoader
import com.github.jpmand.idea.plugin.gitea.util.GiteaBundle
import com.intellij.ide.BrowserUtil
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.EDT
import com.intellij.openapi.diagnostic.fileLogger
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorOpenRequest
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.platform.ide.progress.withBackgroundProgress
import com.intellij.testFramework.BinaryLightVirtualFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Point
import java.awt.Rectangle
import java.awt.Shape
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.URL
import javax.imageio.ImageIO
import javax.swing.JEditorPane
import javax.swing.text.AbstractDocument
import javax.swing.text.AttributeSet
import javax.swing.text.Document
import javax.swing.text.SimpleAttributeSet
import javax.swing.text.StyleConstants
import javax.swing.text.View
import javax.swing.text.html.HTML
import javax.swing.text.html.HTMLDocument

private val LOG = fileLogger()

private const val IMAGE_POPUP_PLACE = "GiteaPRTimelineImagePopup"

/** An `<img>` of a comment body: its `src`, and the `href` of the link around it, if any. */
internal data class HtmlImage(val src: String, val link: String?)

/** Where [unlinkImages] keeps the `href` of the link it took off an image. */
private object ImageLinkAttribute {
    override fun toString() = "gitea-image-link"
}

/**
 * Takes the links off the images of [document], keeping each `href` for [imageAt]: a click on an image
 * then opens nothing, and the pointer stays an arrow over it. Gitea links every image of a comment to
 * itself, so a click would otherwise open the browser; [installImageMenu] offers that on a right-click.
 *
 * Only the attributes change, so the image views keep the images they have loaded.
 */
internal fun unlinkImages(document: Document) {
    val doc = document as? HTMLDocument ?: return
    for (offset in linkedImageOffsets(doc)) {
        val attributes = doc.getCharacterElement(offset).attributes
        val href = (attributes.getAttribute(HTML.Tag.A) as? AttributeSet)?.getAttribute(HTML.Attribute.HREF) as? String
        val unlinked = SimpleAttributeSet(attributes).apply {
            removeAttribute(HTML.Tag.A)
            if (href != null) addAttribute(ImageLinkAttribute, href)
        }
        doc.setCharacterAttributes(offset, 1, unlinked, true)
    }
}

/** The offsets of the `<img>` elements of [doc] that are inside a link. */
private fun linkedImageOffsets(doc: HTMLDocument): List<Int> {
    val result = mutableListOf<Int>()
    var offset = 0
    while (offset < doc.length) {
        val element = doc.getCharacterElement(offset)
        val attributes = element.attributes
        if (attributes.getAttribute(StyleConstants.NameAttribute) == HTML.Tag.IMG && attributes.getAttribute(HTML.Tag.A) != null) {
            result += element.startOffset
        }
        offset = maxOf(element.endOffset, offset + 1)
    }
    return result
}

/** The image of [pane] under [point], if there is one. Needs the pane laid out, as it is once shown. */
internal fun imageAt(pane: JEditorPane, point: Point): HtmlImage? {
    val doc = pane.document as? AbstractDocument ?: return null
    doc.readLock()
    try {
        val insets = pane.insets
        var allocation: Shape = Rectangle(insets.left, insets.top, pane.width - insets.left - insets.right, pane.height - insets.top - insets.bottom)
        var view: View = pane.ui.getRootView(pane)
        while (view.viewCount > 0) {
            val index = view.getViewIndex(point.x.toFloat(), point.y.toFloat(), allocation)
            if (index < 0) return null
            allocation = view.getChildAllocation(index, allocation) ?: return null
            view = view.getView(index)
        }
        if (!allocation.contains(point)) return null
        val attributes = view.element.attributes
        if (attributes.getAttribute(StyleConstants.NameAttribute) != HTML.Tag.IMG) return null
        val src = attributes.getAttribute(HTML.Attribute.SRC) as? String ?: return null
        val link = attributes.getAttribute(ImageLinkAttribute) as? String
            ?: (attributes.getAttribute(HTML.Tag.A) as? AttributeSet)?.getAttribute(HTML.Attribute.HREF) as? String
        return HtmlImage(src, link)
    }
    finally {
        doc.readUnlock()
    }
}

/**
 * The name of the editor tab for the image at [uri]: its last path segment, with the extension of the
 * image's format added when it has none, as Gitea's `attachments/<uuid>` links don't. The IDE picks the
 * image viewer by that extension.
 */
internal fun imageFileName(uri: URI, bytes: ByteArray): String {
    val name = uri.path.orEmpty().trimEnd('/').substringAfterLast('/').ifEmpty { "image" }
    if (name.contains('.')) return name
    return imageFormat(bytes)?.let { "$name.$it" } ?: name
}

private fun imageFormat(bytes: ByteArray): String? {
    ImageIO.createImageInputStream(ByteArrayInputStream(bytes))?.use { input ->
        // A reader's format name can be a description ("svg image reader"); its file suffixes are not.
        val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull()
        reader?.originatingProvider?.fileSuffixes?.firstOrNull { it.isNotBlank() }?.let { return it.lowercase() }
    }
    val head = String(bytes, 0, minOf(bytes.size, 1024), Charsets.UTF_8)
    return if (head.contains("<svg", ignoreCase = true)) "svg" else null
}

/**
 * A right-click on an image of [pane] shows a menu to open the image in the browser or in an editor tab
 * (and, for an image linked somewhere else, to open that link). The event is consumed, so a menu that
 * leaves consumed events alone doesn't show as well; it has to be installed after this one.
 *
 * [images] downloads the image for the editor, with the account's token, in [cs].
 */
internal fun installImageMenu(pane: JEditorPane, cs: CoroutineScope, images: GiteaImageLoader) {
    pane.addMouseListener(object : MouseAdapter() {
        override fun mousePressed(e: MouseEvent) = showMenu(e)
        override fun mouseReleased(e: MouseEvent) = showMenu(e)

        private fun showMenu(e: MouseEvent) {
            if (!e.isPopupTrigger || e.isConsumed) return
            val image = imageAt(pane, e.point) ?: return
            val actions = imageActions(cs, images, (pane.document as? HTMLDocument)?.base, image)
            if (actions.isEmpty()) return
            e.consume()
            val group = DefaultActionGroup(actions)
            ActionManager.getInstance().createActionPopupMenu(IMAGE_POPUP_PLACE, group).apply {
                setTargetComponent(pane)
            }.component.show(pane, e.x, e.y)
        }
    })
}

/** The actions for [image]; none when its `src` isn't a URL. */
private fun imageActions(cs: CoroutineScope, images: GiteaImageLoader, baseUrl: URL?, image: HtmlImage): List<AnAction> {
    val uri = runCatching { images.resolveImageSrc(baseUrl, image.src) }.getOrNull() ?: return emptyList()
    val link = image.link?.let { runCatching { images.resolveImageSrc(baseUrl, it) }.getOrNull() }
    return listOfNotNull(
        action("pull.request.image.open.in.browser") {
            LOG.info("Opening comment image $uri in the browser")
            BrowserUtil.browse(uri)
        },
        action("pull.request.image.open.in.editor") { e ->
            val project = e.project ?: return@action
            LOG.info("Opening comment image $uri in an editor")
            cs.launch { openInEditor(project, images, baseUrl, image.src, uri) }
        },
        link?.takeIf { it != uri }?.let { target ->
            action("pull.request.image.open.link.in.browser") {
                LOG.info("Opening the link $target of a comment image in the browser")
                BrowserUtil.browse(target)
            }
        },
    )
}

private suspend fun openInEditor(project: Project, images: GiteaImageLoader, baseUrl: URL?, src: String, uri: URI) {
    try {
        val file = withBackgroundProgress(project, GiteaBundle.message("pull.request.image.downloading")) {
            val bytes = images.loadBytes(baseUrl, src)
            BinaryLightVirtualFile(imageFileName(uri, bytes), bytes)
        }
        withContext(Dispatchers.EDT) {
            FileEditorManager.getInstance(project).requestOpenFile(file, FileEditorOpenRequest.withFocus(true))
        }
    }
    catch (e: CancellationException) {
        throw e
    }
    catch (e: Exception) {
        // GiteaImageLoader has logged the failure.
        NotificationGroupManager.getInstance()
            .getNotificationGroup("Gitea")
            .createNotification(GiteaBundle.message("pull.request.image.open.error"), e.localizedMessage.orEmpty(), NotificationType.ERROR)
            .notify(project)
    }
}

private fun action(bundleKey: String, run: (AnActionEvent) -> Unit): AnAction =
    object : DumbAwareAction(GiteaBundle.message(bundleKey)) {
        override fun getActionUpdateThread() = ActionUpdateThread.BGT
        override fun actionPerformed(e: AnActionEvent) = run(e)
    }
