package com.github.jpmand.idea.plugin.gitea.pullrequest.ui

import com.intellij.collaboration.ui.VerticalListPanel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.Dimension
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingUtilities

class GiteaLayoutUtilTest {

    /** A part that can't get narrower than 500 px, as a diff hunk or a long commit title. */
    private fun wide(): JComponent = JPanel().apply { minimumSize = Dimension(500, 20); preferredSize = Dimension(500, 20) }

    private fun narrow(): JComponent = JPanel().apply { minimumSize = Dimension(10, 20); preferredSize = Dimension(100, 20) }

    /** The widths [children] get in a 200 px wide list, as the timeline lays out its items. */
    @Suppress("UnstableApiUsage")
    private fun widthsInList(vararg children: JComponent): List<Int> {
        var widths = emptyList<Int>()
        SwingUtilities.invokeAndWait {
            val outer = VerticalListPanel(0)
            val list = VerticalListPanel(0).apply { children.forEach { add(it) } }
            outer.add(list)
            outer.setSize(200, 400)
            outer.doLayout()
            list.doLayout()
            widths = children.map { it.width }
        }
        return widths
    }

    @Test
    fun `a wide part widens its neighbours`() {
        assertEquals(listOf(500, 500), widthsInList(wide(), narrow()))
    }

    @Test
    fun `a wide part without its minimum width leaves them the width there is`() {
        assertEquals(listOf(200, 200), widthsInList(withoutMinimumWidth(wide()), narrow()))
    }
}
