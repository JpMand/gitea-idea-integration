package com.github.jpmand.idea.plugin.gitea.api.rest

import com.github.jpmand.idea.plugin.gitea.api.GiteaApi
import com.github.jpmand.idea.plugin.gitea.api.GiteaUriUtil
import com.github.jpmand.idea.plugin.gitea.api.models.GiteaUser
import com.github.jpmand.idea.plugin.gitea.api.rest.dto.Repository
import com.github.jpmand.idea.plugin.gitea.api.rest.dto.User
import com.intellij.collaboration.api.json.loadJsonList
import com.intellij.collaboration.api.json.loadJsonValue
import com.intellij.collaboration.api.request
import com.intellij.collaboration.api.sendAndReadBody
import com.intellij.collaboration.util.resolveRelative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Image
import javax.imageio.ImageIO

@Suppress("UnstableApiUsage")
suspend fun GiteaApi.currentUser(): GiteaUser {
  val uri = server.restApiUri().resolveRelative("user")
  val request = request(uri).GET().build()
  return withContext(Dispatchers.IO){
    with(rest){
      request.loadJsonValue<User>()
    }
  }.let { GiteaUser.fromDto(it.body()) }
}

@Suppress("UnstableApiUsage")
suspend fun GiteaApi.userCurrentListRepos(page: Int, limit: Int): Collection<Repository> {
  val uri = GiteaUriUtil.QueryBuilder()
    .addParam("page", page)
    .addParam("limit", limit)
    .build(server.restApiUri().resolveRelative("user/repos"))
  val request = request(uri).GET().build()
  return withContext(Dispatchers.IO){
    with(rest){
      request.loadJsonList<Repository>()
    }
  }.body()
}

@Suppress("UnstableApiUsage")
suspend fun GiteaApi.loadImage(uri: String): Image {
  val request = request(uri).GET().build()
  return sendAndReadBody(request) { _, _ -> ImageIO.read(this) }
}

/** The body at [uri] as the server sends it, such as an image to open in an editor. */
@Suppress("UnstableApiUsage")
suspend fun GiteaApi.loadBytes(uri: String): ByteArray {
  val request = request(uri).GET().build()
  return withContext(Dispatchers.IO) {
    sendAndReadBody(request) { _, _ -> readAllBytes() }
  }
}
