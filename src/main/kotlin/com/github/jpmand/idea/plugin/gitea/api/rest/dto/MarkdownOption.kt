package com.github.jpmand.idea.plugin.gitea.api.rest.dto

import com.fasterxml.jackson.annotation.JsonProperty


/**
 * MarkdownOption markdown options
 * @param context URL path for rendering issue, media and file links Expected format: /subpath/{user}/{repo}/src/{branch, commit, tag}/{identifier/path}/{file/dir}
 * @param mode Mode to render (markdown, comment, wiki, file)
 * @param text Text markdown to render
 * @param wiki Is it a wiki page? (use mode=wiki instead)
 */
data class MarkdownOption(
    /* URL path for rendering issue, media and file links Expected format: /subpath/{user}/{repo}/src/{branch, commit, tag}/{identifier/path}/{file/dir} */
    @JsonProperty("Context") val context: String? = null,
    /* Mode to render (markdown, comment, wiki, file) */
    @JsonProperty("Mode") val mode: String? = null,
    /* Text markdown to render */
    @JsonProperty("Text") val text: String? = null,
    /* Is it a wiki page? (use mode=wiki instead) */
    @JsonProperty("Wiki") val wiki: Boolean? = null,
)

