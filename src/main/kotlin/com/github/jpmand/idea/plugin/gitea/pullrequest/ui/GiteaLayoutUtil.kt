package com.github.jpmand.idea.plugin.gitea.pullrequest.ui

import com.intellij.collaboration.ui.VerticalListPanel
import com.intellij.ui.components.panels.Wrapper
import java.awt.Dimension
import javax.swing.JComponent

/**
 * [component] in a wrapper that reports no minimum width, so it takes the width it is given.
 *
 * A [VerticalListPanel] makes each child at least as wide as its minimum width, and itself as wide as
 * the widest of them. So in the timeline, one part that can't get narrower (a long commit title, the
 * code of a diff hunk or of a suggested change) would make its neighbours wider than the view too, and
 * the scroll pane, which never scrolls sideways, would cut their text and images off instead of
 * fitting them to the view. Wrapped, only that part's own content is cut off; a diff's code scrolls.
 */
internal fun withoutMinimumWidth(component: JComponent): JComponent =
    object : Wrapper(component) {
        override fun getMinimumSize(): Dimension = super.getMinimumSize().apply { width = 0 }
    }.apply { isOpaque = false }
