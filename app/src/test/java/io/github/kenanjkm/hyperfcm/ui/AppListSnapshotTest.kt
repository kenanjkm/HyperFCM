package io.github.kenanjkm.hyperfcm.ui

import org.junit.Assert.*
import org.junit.Test

class AppListSnapshotTest {
    @Test fun lateConfigLoadUpdatesGroupsBeforeFirstUserEdit() {
        val session = AppListSession()
        assertEquals(emptySet<String>(), session.grouping(emptySet()))
        assertEquals(setOf("gamma"), session.grouping(setOf("gamma")))
    }

    @Test fun userEditKeepsRowsInPlaceUntilNextVisit() {
        val session = AppListSession()
        session.grouping(setOf("beta", "gamma"))
        session.onUserEdit()
        assertEquals(setOf("beta", "gamma"), session.grouping(setOf("gamma")))
        assertEquals(setOf("beta", "gamma"), session.grouping(setOf("alpha", "gamma")))
        assertEquals(setOf("alpha", "gamma"), AppListSession().grouping(setOf("alpha", "gamma")))
    }

    @Test fun groupsDoNotShareMutableState() {
        val allowed = mutableSetOf("beta")
        val groups = AppListSession().grouping(allowed)
        allowed.clear()
        assertEquals(setOf("beta"), groups)
    }
}
