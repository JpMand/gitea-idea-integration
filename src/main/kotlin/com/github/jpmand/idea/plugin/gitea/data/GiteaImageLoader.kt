package com.github.jpmand.idea.plugin.gitea.data

import com.github.jpmand.idea.plugin.gitea.api.GiteaApi
import com.github.jpmand.idea.plugin.gitea.api.models.GiteaUser
import com.github.jpmand.idea.plugin.gitea.api.rest.loadBytes
import com.github.jpmand.idea.plugin.gitea.api.rest.loadImage
import com.github.jpmand.idea.plugin.gitea.pullrequest.data.GiteaSharedLoads
import com.intellij.collaboration.ui.html.AsyncHtmlImageLoader
import com.intellij.collaboration.ui.icon.AsyncImageIconsProvider
import com.intellij.collaboration.util.resolveRelative
import com.intellij.openapi.diagnostic.logger
import com.intellij.util.IconUtil
import com.intellij.util.io.URLUtil
import com.intellij.util.ui.ImageUtil
import icons.CollaborationToolsIcons
import java.awt.Image
import java.net.URI
import java.net.URL
import javax.swing.Icon
import kotlin.coroutines.cancellation.CancellationException

private val LOG = logger<GiteaImageLoader>()

private const val LOADED_GRAVATAR_SIZE: Int = 80

/** Avatars are shown at 40 px at most; this keeps them sharp up to 2.4x scaling. Gitea serves them at
 * 512 px, about 1 MB each once decoded. */
private const val AVATAR_SIZE: Int = 96

@Suppress("UnstableApiUsage")
class GiteaImageLoader(
    private val api: GiteaApi,
    /** Where avatars are kept, see [com.github.jpmand.idea.plugin.gitea.pullrequest.data.GiteaPRDataContext.avatarImages]. */
    private val avatars: GiteaSharedLoads? = null,
) : AsyncImageIconsProvider.AsyncImageLoader<GiteaUser>, AsyncHtmlImageLoader {
    override suspend fun load(key: GiteaUser): Image? =
        key.avatarUrl?.let { avatarUrl ->
            val actualUri = when {
                avatarUrl.startsWith(URLUtil.HTTP_PROTOCOL) -> avatarUrl
                avatarUrl.startsWith("/avatar") -> "https://secure.gravatar.com/avatar/$avatarUrl?d=identicon&s=$LOADED_GRAVATAR_SIZE"
                else -> api.server.restApiUri().resolveRelative(avatarUrl).toString()
            }
            avatars?.load(actualUri) { loadAvatar(actualUri) } ?: loadAvatar(actualUri)
        }

    private suspend fun loadAvatar(uri: String): Image {
        val image = fetch(null, uri)
        val width = image.getWidth(null)
        return if (width > AVATAR_SIZE) ImageUtil.scaleImage(image, AVATAR_SIZE, AVATAR_SIZE * image.getHeight(null) / width) else image
    }

    /**
     * An `<img>` of a comment body, as a [SmoothScalingImage] so that it stays legible when the pane
     * shrinks it to fit. The token goes along only when [src] is on the account's server (see
     * `GiteaApi`), so an image hosted elsewhere is fetched anonymously. A relative [src], such as the
     * `/attachments/<uuid>` links Gitea writes, is taken against [baseUrl] or else the server.
     */
    override suspend fun load(baseUrl: URL?, src: String): Image =
        SmoothScalingImage(ImageUtil.toBufferedImage(fetch(baseUrl, src)))

    private suspend fun fetch(baseUrl: URL?, src: String): Image =
        try {
            api.rest.loadImage(resolveImageSrc(baseUrl, src).toString())
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            LOG.warn("Failed to load the image from src $src", e)
            throw e
        }

    /**
     * The file of an `<img>` as the server sends it, for an editor tab; the token goes along as for
     * [load].
     */
    suspend fun loadBytes(baseUrl: URL?, src: String): ByteArray =
        try {
            api.rest.loadBytes(resolveImageSrc(baseUrl, src).toString())
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            LOG.warn("Failed to download the image from src $src", e)
            throw e
        }

    /** Where an `<img>` [src] points, as [load] and [loadBytes] fetch it. */
    fun resolveImageSrc(baseUrl: URL?, src: String): URI {
        val uri = URI.create(src)
        if (uri.isAbsolute) return uri
        // The trailing slash keeps a server sub-path for a src without a leading slash.
        val base = baseUrl?.toURI() ?: URI.create(api.server.toString().trimEnd('/') + "/")
        return base.resolve(uri)
    }

    override fun createBaseIcon(key: GiteaUser?, iconSize: Int): Icon =
        IconUtil.resizeSquared(CollaborationToolsIcons.Review.DefaultAvatar, iconSize)

    override suspend fun postProcess(image: Image): Image =
        ImageUtil.createCircleImage(ImageUtil.toBufferedImage(image))
}