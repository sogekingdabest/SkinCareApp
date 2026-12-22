package com.monsteraltech.skincare.body.map

import androidx.compose.ui.geometry.Offset
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide
import com.monsteraltech.skincare.body.mole.domain.model.MoleListEntry
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoonGroupTest {
    @Test fun `moles far enough apart keep their own moon at their exact point`() {
        val groups = groupMoons(listOf(mole("a", 9, 100f, 200f), mole("b", 2, 140f, 200f)), minDistance = 30f)
        assertEquals(listOf(listOf("a"), listOf("b")), groups.ids())
        assertNear(Offset(100f, 200f), groups[0].center)
        assertNear(Offset(140f, 200f), groups[1].center)
    }

    @Test fun `overlapping moles share the moon of the most overdue at its real point`() {
        val groups = groupMoons(listOf(mole("late", 9, 100f, 200f), mole("near", 3, 110f, 205f), mole("alone", 1, 200f, 200f)), 30f)
        assertEquals(listOf(listOf("late", "near"), listOf("alone")), groups.ids())
        assertEquals("late", groups.first().mole.entry.id)
        assertTrue(groups.first().mole.due)
        assertNear(Offset(100f, 200f), groups.first().center)
    }

    @Test fun `with hundreds of moles no two moons touch and none is lost`() {
        val random = Random(4)
        val moles = List(400) { mole("$it", 400 - it, 80f + random.nextFloat() * 140, 170f + random.nextFloat() * 250) }
        val groups = groupMoons(moles, minDistance = 25f)
        assertEquals(moles.map { it.entry.id }.toSet(), groups.ids().flatten().toSet())
        assertEquals(moles.size, groups.sumOf { it.moles.size })
        for (one in groups) for (other in groups) if (one !== other) {
            assertTrue((one.center - other.center).getDistance() >= 25f)
        }
    }

    @Test fun `unplaced moles never get a moon`() {
        val unplaced = MappedMole(MoleListEntry("x", "x", "", "", "", "", "", 1, 0, 0, BodyRegionId.TORSO), 3, 7)
        assertTrue(groupMoons(listOf(unplaced), 30f).isEmpty())
    }

    private fun List<MoonGroup>.ids() = map { group -> group.moles.map { it.entry.id } }

    private fun assertNear(expected: Offset, actual: Offset) = assertTrue("$actual", (expected - actual).getDistance() < 0.01f)

    private fun mole(id: String, daysAgo: Int, x: Float, y: Float): MappedMole {
        val point = BodyFigure.pointAt(Offset(x, y), BodySide.FRONT)
        return MappedMole(MoleListEntry(id, id, "", "", "", "", "", 1, 0, 0, BodyRegionId.TORSO,
            point.side, point.x, point.y), daysAgo, 7)
    }
}
