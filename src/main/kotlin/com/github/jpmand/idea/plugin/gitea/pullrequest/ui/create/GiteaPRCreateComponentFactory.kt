package com.github.jpmand.idea.plugin.gitea.pullrequest.ui.create

import com.github.jpmand.idea.plugin.gitea.api.models.GiteaPullRequest
import com.github.jpmand.idea.plugin.gitea.pullrequest.ui.details.showCheckBoxPicker
import com.github.jpmand.idea.plugin.gitea.pullrequest.ui.details.showReviewersPicker
import com.github.jpmand.idea.plugin.gitea.util.GiteaBundle
import com.github.jpmand.idea.plugin.gitea.util.GiteaGitRepositoryMapping
import com.intellij.collaboration.ui.CollaborationToolsUIUtil
import com.intellij.collaboration.ui.HorizontalListPanel
import com.intellij.collaboration.ui.LoadingLabel
import com.intellij.collaboration.ui.SimpleHtmlPane
import com.intellij.collaboration.ui.VerticalListPanel
import com.intellij.collaboration.ui.codereview.CodeReviewProgressTreeModelFromDetails
import com.intellij.collaboration.ui.codereview.changes.CodeReviewChangeListComponentFactory
import com.intellij.collaboration.ui.codereview.create.CodeReviewTitleDescriptionComponentFactory
import com.intellij.collaboration.ui.codereview.details.CodeReviewDetailsCommitsComponentFactory
import com.intellij.collaboration.ui.codereview.details.CommitPresentation
import com.intellij.collaboration.ui.setHtmlBody
import com.intellij.collaboration.util.CollectionDelta
import com.intellij.collaboration.util.ComputedResult
import com.intellij.icons.AllIcons
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.EDT
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.util.NlsContexts
import com.intellij.openapi.util.text.HtmlChunk
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.JBColor
import com.intellij.ui.OnePixelSplitter
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.awt.RelativePoint
import com.intellij.ui.components.ActionLink
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.panels.Wrapper
import com.intellij.util.ui.GraphicsUtil
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import git4idea.GitBranch
import git4idea.GitRemoteBranch
import git4idea.ui.branch.MergeDirectionComponentFactory
import git4idea.ui.branch.MergeDirectionModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.BasicStroke
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.geom.RoundRectangle2D
import java.util.Date
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.event.DocumentEvent

private val LOG = logger<GiteaPRCreateComponentFactory>()

/**
 * The "New Pull Request" tab: branches and title on top, the description filling the middle, and the
 * WIP link, reviewers, labels, a status line saying what creating would do and the buttons at the
 * bottom; below the form, a preview of the commits and changed files.
 */
@Suppress("UnstableApiUsage")
object GiteaPRCreateComponentFactory {

    fun create(
        cs: CoroutineScope,
        vm: GiteaPRCreateViewModel,
        onOpenPullRequest: (GiteaPullRequest) -> Unit,
        onCancel: () -> Unit,
    ): JComponent {
        val descriptionEditor = CodeReviewTitleDescriptionComponentFactory.createDescriptionEditorIn(
            vm.project, cs, vm, GiteaBundle.message("pull.request.create.description.placeholder"),
        ) as EditorEx
        val fieldBackground = descriptionEditor.backgroundColor

        val top = VerticalListPanel(JBUI.scale(8)).apply {
            add(JPanel(BorderLayout(JBUI.scale(12), 0)).apply {
                isOpaque = false
                add(directionSelector(cs, vm), BorderLayout.WEST)
                add(existsBanner(cs, vm, onOpenPullRequest), BorderLayout.CENTER)
            })
            add(titleField(cs, vm, fieldBackground))
        }
        val description = FieldBox(descriptionEditor.component, descriptionEditor.contentComponent, fieldBackground).apply {
            minimumSize = JBUI.size(0, 80)
        }
        val actions = VerticalListPanel(JBUI.scale(8)).apply {
            add(wipLink(cs, vm))
            add(reviewersRow(cs, vm))
            add(labelsRow(cs, vm))
            add(statusLine(cs, vm))
            add(buttons(cs, vm, onCancel))
        }
        // The description takes the free height, so the actions stay at the bottom of the form.
        val form = JPanel(BorderLayout(0, JBUI.scale(8))).apply {
            isOpaque = false
            border = JBUI.Borders.empty(12)
            add(top, BorderLayout.NORTH)
            add(description, BorderLayout.CENTER)
            add(actions, BorderLayout.SOUTH)
        }

        return OnePixelSplitter(true, "Gitea.PR.Create.Splitter", 0.6f).apply {
            firstComponent = form
            secondComponent = preview(cs, vm)
        }
    }

    // ── Title & description ───────────────────────────────────────────────

    /** A single-line title, kept in sync with [GiteaPRCreateViewModel.titleText] both ways. */
    private fun titleField(cs: CoroutineScope, vm: GiteaPRCreateViewModel, background: Color): JComponent {
        val field = JBTextField().apply {
            border = JBUI.Borders.empty()
            isOpaque = false
            font = JBFont.label().biggerOn(2f)
            emptyText.text = GiteaBundle.message("pull.request.create.title.placeholder")
        }
        var updating = false
        field.document.addDocumentListener(object : DocumentAdapter() {
            override fun textChanged(e: DocumentEvent) {
                if (!updating) vm.setTitle(field.text)
            }
        })
        cs.launch {
            vm.titleText.collect { text ->
                if (field.text == text) return@collect
                updating = true
                try {
                    field.text = text
                } finally {
                    updating = false
                }
            }
        }
        return FieldBox(field, field, background)
    }

    /**
     * A text box: [content] on [fill] inside a rounded border that takes the focus colour while
     * [focusTarget] has the focus — the same box for the title field and the description editor.
     */
    private class FieldBox(content: JComponent, focusTarget: JComponent, private val fill: Color) : JPanel(BorderLayout()) {
        private var focused = false

        init {
            isOpaque = false
            border = JBUI.Borders.empty(6, 8)
            add(content, BorderLayout.CENTER)
            focusTarget.addFocusListener(object : FocusAdapter() {
                override fun focusGained(e: FocusEvent) = setFocused(true)
                override fun focusLost(e: FocusEvent) = setFocused(false)
            })
        }

        private fun setFocused(value: Boolean) {
            focused = value
            repaint()
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            try {
                GraphicsUtil.setupAAPainting(g2)
                // Like a text field's: a thin border, or a 2px focus ring while focused.
                val line = if (focused) JBUI.scale(2).toFloat() else 1f
                val inset = line / 2
                val arc = JBUI.scale(8).toFloat()
                val shape = RoundRectangle2D.Float(inset, inset, width - line, height - line, arc, arc)
                g2.color = fill
                g2.fill(shape)
                g2.color = if (focused) JBUI.CurrentTheme.Focus.focusColor() else BORDER
                g2.stroke = BasicStroke(line)
                g2.draw(shape)
            } finally {
                g2.dispose()
            }
        }

        companion object {
            private val BORDER = JBColor.namedColor("Component.borderColor", JBColor.border())
        }
    }

    /** "Mark as work in progress": adds the title's "WIP: " prefix, or removes it once there. */
    private fun wipLink(cs: CoroutineScope, vm: GiteaPRCreateViewModel): JComponent {
        val link = ActionLink(GiteaBundle.message("pull.request.create.wip")) { vm.toggleWip() }
        cs.launch {
            vm.titleText.collect { title ->
                link.text = GiteaBundle.message(if (hasWipPrefix(title)) "pull.request.create.wip.remove" else "pull.request.create.wip")
            }
        }
        return link
    }

    // ── Branches ──────────────────────────────────────────────────────────

    private fun directionSelector(cs: CoroutineScope, vm: GiteaPRCreateViewModel): JComponent {
        val model = object : MergeDirectionModel<GiteaGitRepositoryMapping> {
            override val baseRepo: GiteaGitRepositoryMapping = vm.mapping
            override var baseBranch: GitRemoteBranch?
                get() = vm.baseBranch.value
                set(value) = vm.setBaseBranch(value)
            override val headRepo: GiteaGitRepositoryMapping = vm.mapping
            override val headBranch: GitBranch? get() = vm.headBranch.value
            override var headSetByUser: Boolean = false

            override fun setHead(repo: GiteaGitRepositoryMapping?, branch: GitBranch?) = vm.setHeadBranch(branch)

            override fun addAndInvokeDirectionChangesListener(listener: () -> Unit) {
                cs.launch { combine(vm.baseBranch, vm.headBranch) { _, _ -> }.collect { listener() } }
            }

            override fun getKnownRepoMappings(): List<GiteaGitRepositoryMapping> = listOf(vm.mapping)
        }
        return MergeDirectionComponentFactory(
            model,
            { it.baseBranch?.nameForRemoteOperations },
            { it.headBranch?.name },
        ).create()
    }

    // ── Reviewers & labels ────────────────────────────────────────────────

    private fun reviewersRow(cs: CoroutineScope, vm: GiteaPRCreateViewModel): JComponent {
        val names = JBLabel()
        lateinit var link: ActionLink
        link = ActionLink(GiteaBundle.message("pull.request.create.edit")) {
            cs.launchPicker(vm, "possible reviewers", GiteaBundle.message("pull.request.action.request.review.load.error")) {
                val candidates = vm.loadPossibleReviewers()
                val delta = showReviewersPicker(RelativePoint.getSouthWestOf(link), candidates, vm.reviewers.value) ?: return@launchPicker
                vm.reviewers.value = vm.reviewers.value.applyDelta(delta) { it.login }
            }
        }
        cs.launch {
            vm.reviewers.collect { users -> names.text = users.joinToString { it.login }.ifEmpty { GiteaBundle.message("pull.request.create.none") } }
        }
        return metadataRow(GiteaBundle.message("pull.request.create.reviewers"), names, link)
    }

    private fun labelsRow(cs: CoroutineScope, vm: GiteaPRCreateViewModel): JComponent {
        val names = JBLabel()
        lateinit var link: ActionLink
        link = ActionLink(GiteaBundle.message("pull.request.create.edit")) {
            cs.launchPicker(vm, "labels", GiteaBundle.message("pull.request.create.labels.load.error")) {
                val candidates = vm.loadLabels()
                val delta = showCheckBoxPicker(
                    RelativePoint.getSouthWestOf(link),
                    GiteaBundle.message("pull.request.create.labels.title"),
                    GiteaBundle.message("pull.request.create.apply"),
                    candidates, vm.labels.value,
                    text = { it.name }, key = { it.id },
                ) ?: return@launchPicker
                vm.labels.value = vm.labels.value.applyDelta(delta) { it.id }
            }
        }
        cs.launch {
            vm.labels.collect { labels -> names.text = labels.joinToString { it.name }.ifEmpty { GiteaBundle.message("pull.request.create.none") } }
        }
        return metadataRow(GiteaBundle.message("pull.request.create.labels"), names, link)
    }

    /**
     * Runs a picker: loads its candidates and shows it. A failed load is logged and notified, not
     * left to the coroutine's exception handler, which would report it as an IDE error.
     */
    private fun CoroutineScope.launchPicker(
        vm: GiteaPRCreateViewModel,
        what: String,
        @NlsContexts.NotificationContent errorMessage: String,
        pick: suspend () -> Unit,
    ) = launch {
        try {
            pick()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LOG.warn("Couldn't load the $what for a new pull request", e)
            NotificationGroupManager.getInstance()
                .getNotificationGroup("Gitea")
                .createNotification(errorMessage, NotificationType.ERROR)
                .notify(vm.project)
        }
    }

    private fun metadataRow(title: String, value: JComponent, edit: JComponent): JComponent =
        HorizontalListPanel(JBUI.scale(8)).apply {
            add(JBLabel(title).apply { foreground = UIUtil.getContextHelpForeground() })
            add(value)
            add(edit)
        }

    /** The current selection after [delta], matched by [key]: the picker's items are fresh copies. */
    private fun <T> List<T>.applyDelta(delta: CollectionDelta<T>, key: (T) -> Any): List<T> {
        val removed = delta.removedItems.mapTo(HashSet(), key)
        val kept = filterNot { key(it) in removed }
        val keptKeys = kept.mapTo(HashSet(), key)
        return kept + delta.newItems.filterNot { key(it) in keptKeys }
    }

    // ── Status & buttons ──────────────────────────────────────────────────

    /**
     * Next to the branches, while a pull request for them is already open: an error icon, "A Pull
     * Request already exists:" and a link to it on one line, its title cut with "..." when narrow.
     */
    private fun existsBanner(cs: CoroutineScope, vm: GiteaPRCreateViewModel, onOpenPullRequest: (GiteaPullRequest) -> Unit): JComponent {
        var existing: GiteaPullRequest? = null
        val link = ActionLink("") { existing?.let(onOpenPullRequest) }.apply {
            // Lets BorderLayout give the link less than its text needs; Swing then ends it with "...".
            minimumSize = JBUI.size(0, 0)
        }
        val banner = JPanel(BorderLayout(JBUI.scale(4), 0)).apply {
            isOpaque = false
            isVisible = false
            add(JBLabel(GiteaBundle.message("pull.request.create.status.exists"), AllIcons.General.Error, SwingConstants.LEFT), BorderLayout.WEST)
            add(link, BorderLayout.CENTER)
        }
        cs.launch {
            vm.check.collect { check ->
                val pr = (check?.result?.getOrNull() as? GiteaPRCreateViewModel.Check.AlreadyExists)?.pullRequest
                existing = pr
                banner.isVisible = pr != null
                if (pr != null) {
                    link.text = "#${pr.number} ${pr.title}"
                    link.toolTipText = link.text
                }
            }
        }
        return banner
    }

    private fun statusLine(cs: CoroutineScope, vm: GiteaPRCreateViewModel): JComponent {
        val pane = SimpleHtmlPane(addBrowserListener = false)
        cs.launch {
            combine(vm.check, vm.creation, vm.baseBranch, vm.headBranch) { check, creation, base, head ->
                statusHtml(check, creation, base, head, vm)
            }.collect { html ->
                // Empty while the banner at the top says it all, so no blank row is left here.
                pane.isVisible = html.isNotEmpty()
                pane.setHtmlBody(html)
            }
        }
        return pane
    }

    /** The status line's HTML. Messages are escaped: branch names may hold `<`, `>` and `&`. */
    private fun statusHtml(
        check: ComputedResult<GiteaPRCreateViewModel.Check>?,
        creation: GiteaPRCreateViewModel.CreationState?,
        base: GitRemoteBranch?,
        head: GitBranch?,
        vm: GiteaPRCreateViewModel,
    ): String {
        when (creation) {
            GiteaPRCreateViewModel.CreationState.Pushing ->
                return HtmlChunk.text(GiteaBundle.message("pull.request.create.pushing", head?.name.orEmpty())).toString()
            GiteaPRCreateViewModel.CreationState.Creating ->
                return HtmlChunk.text(GiteaBundle.message("pull.request.create.creating")).toString()
            is GiteaPRCreateViewModel.CreationState.Failed ->
                return HtmlChunk.text(GiteaBundle.message("pull.request.create.failed", creation.error.localizedMessage.orEmpty()))
                    .wrapWith(HtmlChunk.span().attr("style", "color: #${UIUtil.colorToHex(JBUI.CurrentTheme.Validator.errorBorderColor())}"))
                    .toString()
            null -> Unit
        }
        if (base == null || head == null) return HtmlChunk.text(GiteaBundle.message("pull.request.create.select.branches")).toString()
        val result = check?.result ?: return HtmlChunk.text(GiteaBundle.message("pull.request.create.status.loading")).toString()
        val value = result.getOrElse { error ->
            return HtmlChunk.text(GiteaBundle.message("pull.request.create.status.error", error.localizedMessage.orEmpty())).toString()
        }
        return when (value) {
            GiteaPRCreateViewModel.Check.NoCommits ->
                HtmlChunk.text(GiteaBundle.message("pull.request.create.status.no.commits", head.name, base.nameForRemoteOperations)).toString()
            // Shown by the banner next to the branches.
            is GiteaPRCreateViewModel.Check.AlreadyExists -> ""
            is GiteaPRCreateViewModel.Check.Ready -> {
                val parts = buildList {
                    if (value.needsPush) add(GiteaBundle.message("pull.request.create.status.push", head.name, vm.mapping.gitRemote.name))
                    when (value.mergesCleanly) {
                        true -> add(GiteaBundle.message("pull.request.create.status.mergeable"))
                        false -> add(GiteaBundle.message("pull.request.create.status.conflicts", base.nameForRemoteOperations))
                        null -> Unit
                    }
                }
                HtmlChunk.text(parts.joinToString(" · ")).toString()
            }
        }
    }

    private fun buttons(cs: CoroutineScope, vm: GiteaPRCreateViewModel, onCancel: () -> Unit): JComponent {
        val create = JButton(GiteaBundle.message("pull.request.create.button")).apply {
            with(CollaborationToolsUIUtil) { isDefault = true }
            addActionListener { vm.create() }
        }
        cs.launch {
            combine(vm.check, vm.creation, vm.titleText) { check, creation, title ->
                check?.result?.getOrNull() is GiteaPRCreateViewModel.Check.Ready &&
                    (creation == null || creation is GiteaPRCreateViewModel.CreationState.Failed) &&
                    title.isNotBlank()
            }.collect { create.isEnabled = it }
        }
        val cancel = ActionLink(GiteaBundle.message("pull.request.create.cancel")) { onCancel() }
        return HorizontalListPanel(JBUI.scale(12)).apply {
            add(create)
            add(cancel)
        }
    }

    // ── Preview ───────────────────────────────────────────────────────────

    private fun preview(cs: CoroutineScope, vm: GiteaPRCreateViewModel): JComponent {
        val wrapper = Wrapper()
        cs.launch {
            vm.comparison.collectLatest { result ->
                coroutineScope {
                    val content = when {
                        result == null -> centered(GiteaBundle.message("pull.request.create.select.branches"))
                        result.result == null -> CollaborationToolsUIUtil.moveToCenter(LoadingLabel())
                        else -> result.result!!.fold(
                            onSuccess = { comparison ->
                                if (comparison.commits.isEmpty()) centered(GiteaBundle.message("pull.request.create.preview.empty"))
                                else changesPanel(this, vm, comparison)
                            },
                            onFailure = { centered(GiteaBundle.message("pull.request.create.status.error", it.localizedMessage.orEmpty())) },
                        )
                    }
                    wrapper.setContent(content)
                    wrapper.revalidate()
                    wrapper.repaint()
                    awaitCancellation()
                }
            }
        }
        return wrapper
    }

    private fun changesPanel(cs: CoroutineScope, vm: GiteaPRCreateViewModel, comparison: GiteaPRLocalComparison): JComponent {
        val commitsVm = GiteaPRCreateCommitsViewModel(cs, comparison.commits)
        val commits = CodeReviewDetailsCommitsComponentFactory.create(cs, commitsVm) { commit ->
            CommitPresentation(
                titleHtml = HtmlChunk.text(commit.subject).toString(),
                descriptionHtml = HtmlChunk.text(commit.fullMessage.substringAfter('\n', "").trim()).toString(),
                author = commit.author.name,
                committedDate = Date(commit.commitTime),
            )
        }
        val tree = Wrapper()
        cs.launch {
            commitsVm.selectedCommit.collectLatest { commit ->
                coroutineScope {
                    val changes = if (commit == null) comparison.changes
                    else withContext(Dispatchers.IO) { GiteaPRLocalComparison.commitChanges(vm.project, vm.mapping.gitRepository.root, commit) }
                    val listVm = GiteaPRCreateChangeListViewModel(vm.project, changes)
                    val changesTree = CodeReviewChangeListComponentFactory.createIn(
                        this, listVm, CodeReviewProgressTreeModelFromDetails(this, listVm),
                        GiteaBundle.message("pull.request.create.preview.empty"),
                    )
                    withContext(Dispatchers.EDT) {
                        tree.setContent(ScrollPaneFactory.createScrollPane(changesTree, true))
                        tree.revalidate()
                        tree.repaint()
                    }
                    awaitCancellation()
                }
            }
        }
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            add(Wrapper(commits).apply { border = JBUI.Borders.empty(8, 12) }, BorderLayout.NORTH)
            add(tree, BorderLayout.CENTER)
        }
    }

    private fun centered(text: String): JComponent =
        CollaborationToolsUIUtil.moveToCenter(JBLabel(text).apply { foreground = UIUtil.getContextHelpForeground() })
}
