package com.chevstrap.rbx.ui

import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import com.chevstrap.rbx.enums.ServerType
import com.chevstrap.rbx.integrations.FpsMonitor
import com.chevstrap.rbx.models.persistable.Profile
import com.chevstrap.rbx.ui.views.settings.pages.LauncherSampleUi
import com.chevstrap.rbx.ui.views.settings.pages.RecentGamesGrid
import com.chevstrap.rbx.utility.GamesHistoryStore
import com.chevstrap.rbx.utility.profiles.ProfileStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResponsiveUiTest {
    @Test
    fun fpsMonitorStaysStoppedWhenDisabledAndStartsWhenEnabled() {
        val original = App.config.data.fpsOverlayEnabled
        try {
            FpsMonitor.stop()
            App.config.data.fpsOverlayEnabled = false
            FpsMonitor.start()
            assertTrue(FpsMonitor.diagnostics().startsWith("FPS monitor: stopped"))

            App.config.data.fpsOverlayEnabled = true
            FpsMonitor.start()
            Thread.sleep(300)
            assertTrue(FpsMonitor.diagnostics().startsWith("FPS monitor: running"))

            App.config.data.fpsOverlayEnabled = false
            FpsMonitor.stop()
            val stopped = FpsMonitor.diagnostics()
            Thread.sleep(1200)
            assertEquals(stopped, FpsMonitor.diagnostics())
        } finally {
            FpsMonitor.stop()
            App.config.data.fpsOverlayEnabled = original
            if (original) FpsMonitor.start()
        }
    }

    @Test
    fun deletingActiveProfileAppliesReplacement() {
        val data = App.config.data
        val originalProfiles = data.profiles
        val originalActive = data.activeProfileId
        val originalFlags = data.flagTweakFlags
        val originalRegion = data.preferredRegion
        val originalSpace = data.virtualSpacePackage
        try {
            val replacement = Profile(id = "default", name = "Default", flags = mapOf("FIntTest" to "1"), region = "auto", virtualSpacePackage = "space.one")
            val active = Profile(id = "other", name = "Other", flags = mapOf("FIntTest" to "2"), region = "us", virtualSpacePackage = "space.two")
            data.profiles = listOf(replacement, active)
            ProfileStore.apply(active)
            ProfileStore.delete(active.id)
            assertEquals(replacement.id, data.activeProfileId)
            assertEquals(replacement.flags, data.flagTweakFlags)
            assertEquals(replacement.region, data.preferredRegion)
            assertEquals(replacement.virtualSpacePackage, data.virtualSpacePackage)
        } finally {
            data.profiles = originalProfiles
            data.activeProfileId = originalActive
            data.flagTweakFlags = originalFlags
            data.preferredRegion = originalRegion
            data.virtualSpacePackage = originalSpace
            App.saveConfigIfChanged()
        }
    }

    @Test
    fun controlsMeetTouchTargetsInBothModes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val original = App.config.data.compactGuiEnabled
            try {
                for (compact in listOf(false, true)) {
                    App.config.data.compactGuiEnabled = compact
                    val min = LauncherSampleUi.px(context, 48f)
                    val icon = LauncherSampleUi.iconButton(context, R.drawable.lucide_settings) {}
                    val toggle = LauncherSampleUi.switch(context, false) {}.view
                    val credit = LauncherSampleUi.row(context, "Contributor", "Code", R.drawable.lucide_user, null)
                    assertTrue(icon.layoutParams.width >= min && icon.layoutParams.height >= min)
                    assertTrue(toggle.layoutParams.width >= min && toggle.layoutParams.height >= min)
                    assertNotNull(credit.findViewWithTag<View>(LauncherSampleUi.ICON_TAG))
                }
            } finally { App.config.data.compactGuiEnabled = original }
        }
    }

    @Test
    fun rowsFitNarrowAndTabletWidthsAtLargeText() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val original = App.config.data.compactGuiEnabled
            try {
                App.config.data.compactGuiEnabled = true
                for (widthDp in listOf(320, 840)) {
                    val config = Configuration(base.resources.configuration).apply {
                        screenWidthDp = widthDp
                        fontScale = 1.5f
                        orientation = if (widthDp > 600) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                    }
                    val context = base.createConfigurationContext(config)
                    val row = LauncherSampleUi.row(context, "Setting title", "A long description that must remain readable", R.drawable.lucide_settings, LauncherSampleUi.switch(context, false) {}.view)
                    val width = LauncherSampleUi.px(context, widthDp.toFloat())
                    row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    row.layout(0, 0, row.measuredWidth, row.measuredHeight)
                    assertTrue(row.measuredWidth == width && row.measuredHeight > 0)
                    for (i in 0 until row.childCount) assertTrue(row.getChildAt(i).right <= row.width)
                }
            } finally { App.config.data.compactGuiEnabled = original }
        }
    }

    @Test
    fun gameActionsAreAvailableWithoutLongPress() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val entry = GamesHistoryStore.Entry("game", 1, 1, "", ServerType.PUBLIC, "Game", "", "", 1, 2)
            val grid = RecentGamesGrid.create(context, listOf(entry), dense = true) as LinearLayout
            val row = grid.getChildAt(0) as LinearLayout
            val tile = row.getChildAt(0)
            assertTrue(tile.isClickable)
            assertTrue(tile.contentDescription.toString().contains("Tap for game actions"))
        }
    }

    @Test
    fun recentActivityKeepsPlayButtonsUsableForDifferentTitleLengths() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val original = App.config.data.compactGuiEnabled
            try {
                App.config.data.compactGuiEnabled = true
                for (widthDp in listOf(320, 420)) {
                    val config = Configuration(base.resources.configuration).apply { screenWidthDp = widthDp; fontScale = 1.5f }
                    val context = base.createConfigurationContext(config)
                    val entries = (0..5).map { index ->
                        GamesHistoryStore.Entry("game-$index", index + 1L, index + 1L, "", ServerType.PUBLIC,
                            if (index % 2 == 0) "A long game title that wraps" else "Short", "", "", 1, 2)
                    }
                    val grid = RecentGamesGrid.create(context, entries, dense = false) as LinearLayout
                    val width = LauncherSampleUi.px(context, widthDp.toFloat())
                    grid.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    grid.layout(0, 0, grid.measuredWidth, grid.measuredHeight)
                    assertEquals(2, grid.childCount)
                    for (i in 0 until grid.childCount) {
                        val row = grid.getChildAt(i) as LinearLayout
                        assertEquals(3, row.childCount)
                        val tiles = (0 until row.childCount).map { row.getChildAt(it) as LinearLayout }
                        val buttons = tiles.map { it.getChildAt(it.childCount - 1) }
                        assertTrue(tiles.all { it.getChildAt(0).width == it.width })
                        assertEquals(LauncherSampleUi.px(context, 4f), tiles.first().left)
                        assertEquals(row.width - LauncherSampleUi.px(context, 4f), tiles.last().right)
                        assertTrue(tiles.all { it.right <= row.width })
                        assertTrue(buttons.withIndex().all { (index, button) ->
                            button.visibility == View.VISIBLE && button.bottom <= tiles[index].height
                        })
                        assertTrue(buttons.all { it.height >= LauncherSampleUi.px(context, 48f) })
                    }
                }
            } finally { App.config.data.compactGuiEnabled = original }
        }
    }

    @Test
    fun recentAndHistoryGridsHaveVisibleHeightInsideScrollView() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val original = App.config.data.compactGuiEnabled
            try {
                App.config.data.compactGuiEnabled = true
                for (dense in listOf(false, true)) for (count in listOf(1, 2, 3, 6)) {
                    val entries = (1..count).map { index ->
                        GamesHistoryStore.Entry("game-$index", index.toLong(), index.toLong(), "", ServerType.PUBLIC,
                            if (index % 2 == 0) "A title that wraps onto a second line" else "Short", "", "", 1, 2)
                    }
                    val scroll = android.widget.ScrollView(base)
                    val content = LinearLayout(base).apply { orientation = LinearLayout.VERTICAL }
                    val grid = RecentGamesGrid.create(base, entries, dense = dense) as LinearLayout
                    content.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    scroll.addView(content)
                    val width = LauncherSampleUi.px(base, 320f)
                    val height = LauncherSampleUi.px(base, 640f)
                    scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                    scroll.layout(0, 0, scroll.measuredWidth, scroll.measuredHeight)
                    assertTrue("Grid should have visible height for $count games, dense=$dense", grid.height > 0)
                    for (rowIndex in 0 until grid.childCount) {
                        val row = grid.getChildAt(rowIndex) as LinearLayout
                        assertTrue("Each row should have visible height", row.height > LauncherSampleUi.px(base, 48f))
                        for (tileIndex in 0 until minOf(count - rowIndex * row.childCount, row.childCount)) {
                            val tile = row.getChildAt(tileIndex) as LinearLayout
                            assertTrue("Game tile should be visible", tile.width > 0 && tile.height > LauncherSampleUi.px(base, 48f))
                            assertTrue("Game image should be visible", tile.getChildAt(0).height > 0)
                        }
                    }
                }
            } finally { App.config.data.compactGuiEnabled = original }
        }
    }

    @Test
    fun compactQuickTweaksStartsCollapsedAndRemembersExpansion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = context.getSharedPreferences("fluent_sections", Context.MODE_PRIVATE)
        val key = "test_quick_tweaks_compact"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            preferences.edit().remove(key).commit()
            try {
                val parent = LinearLayout(context)
                val body = LauncherSampleUi.collapsibleSection(context, parent, "Quick tweaks", defaultCollapsed = true, stateKey = key)
                assertEquals(View.GONE, body.visibility)
                parent.getChildAt(0).performClick()
                assertEquals(View.VISIBLE, body.visibility)
                val recreated = LauncherSampleUi.collapsibleSection(context, LinearLayout(context), "Quick tweaks", defaultCollapsed = true, stateKey = key)
                assertEquals(View.VISIBLE, recreated.visibility)
            } finally { preferences.edit().remove(key).commit() }
        }
    }

    @Test
    fun compactPlusAddsSideBySideLauncherActionsOnlyWhenEnabled() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val originalCompact = App.config.data.compactGuiEnabled
            val originalPlus = App.config.data.compactPlusEnabled
            try {
                App.config.data.compactGuiEnabled = true
                for (enabled in listOf(false, true)) {
                    App.config.data.compactPlusEnabled = enabled
                    val config = Configuration(base.resources.configuration).apply { screenWidthDp = 320; fontScale = 1.5f }
                    val context = base.createConfigurationContext(config)
                    val hero = LauncherSampleUi.hero(context, "Launch Roblox", emptyList()) { }
                    val width = LauncherSampleUi.px(context, 320f)
                    hero.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    hero.layout(0, 0, hero.measuredWidth, hero.measuredHeight)
                    val actions = hero.getChildAt(hero.childCount - 1)
                    if (enabled) {
                        assertTrue(actions is LinearLayout)
                        val row = actions as LinearLayout
                        assertEquals(2, row.childCount)
                        assertTrue(row.getChildAt(0).right <= row.getChildAt(1).left)
                        assertTrue((0..1).all { row.getChildAt(it).height >= LauncherSampleUi.px(context, 48f) })
                    } else {
                        assertTrue(actions is TextView)
                    }
                }
            } finally {
                App.config.data.compactGuiEnabled = originalCompact
                App.config.data.compactPlusEnabled = originalPlus
            }
        }
    }
}
