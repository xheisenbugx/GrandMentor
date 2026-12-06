package io.github.xheisenbugx.grandmentor.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/**
 * The user journeys shared by [BaselineProfileGenerator] and [StartupBenchmark]. Elements are found
 * by the English strings the app shows (web/locales/en), so run them with the app in English.
 */
internal const val TARGET_PACKAGE = "io.github.xheisenbugx.grandmentor"

private const val TIMEOUT_MS = 10_000L

/** Cold start can include unpacking the bundled content on a fresh install. */
private const val STARTUP_TIMEOUT_MS = 30_000L

/**
 * UiAutomator waits for the app to go idle (10 s by default) before every query. Screens with live
 * content (the engine on the analysis board, clocks) never do, so cap it; the journeys wait for
 * concrete elements instead.
 */
private const val IDLE_TIMEOUT_MS = 1_000L

/** The web's 860px breakpoint (ui/nav/AppShell.kt SidebarBreakpoint): sidebar above, tab bar below. */
private const val SIDEBAR_BREAKPOINT_DP = 860

internal fun UiDevice.await(selector: BySelector, what: String, timeout: Long = TIMEOUT_MS): UiObject2 =
    wait(Until.findObject(selector), timeout) ?: error("Timed out after ${timeout}ms waiting for $what")

/** Home is ready once its hero stats are on screen (home.streakTitle is always shown). */
internal fun MacrobenchmarkScope.waitForHome() {
    Configurator.getInstance().waitForIdleTimeout = IDLE_TIMEOUT_MS
    device.await(By.pkg(TARGET_PACKAGE).descStartsWith("Days in a row you have practiced"), "Home", STARTUP_TIMEOUT_MS)
}

/** Cold start from the launcher to a rendered Home screen. */
internal fun MacrobenchmarkScope.startToHome() {
    pressHome()
    startActivityAndWait()
    waitForHome()
}

private val isPhoneLayout: Boolean
    get() {
        val metrics = InstrumentationRegistry.getInstrumentation().context.resources.displayMetrics
        return metrics.widthPixels / metrics.density < SIDEBAR_BREAKPOINT_DP
    }

/**
 * Taps a destination in the bottom tab bar (phones) or the sidebar (tablets). Screen titles reuse
 * the same words, so of all matches take the lowest (tab bar) or the leftmost (sidebar) one.
 */
internal fun MacrobenchmarkScope.openNav(label: String) {
    device.await(By.text(label), "nav item $label")
    val matches = device.findObjects(By.text(label))
    val item = if (isPhoneLayout) matches.maxBy { it.visibleBounds.bottom } else matches.minBy { it.visibleBounds.left }
    item.click()
}

/** Opens a secondary destination: from the "More" grid on phones, from the sidebar on tablets. */
internal fun MacrobenchmarkScope.openSecondary(label: String) {
    if (isPhoneLayout) {
        openNav("More")
        device.await(By.text(label), "$label tile in More").click()
    } else {
        openNav(label)
    }
}

/** Flings the screen's main (tallest) scrollable container down [times] times, then back up. */
internal fun MacrobenchmarkScope.flingMainList(times: Int = 3) {
    device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE).scrollable(true)), TIMEOUT_MS)
    val list = device.findObjects(By.pkg(TARGET_PACKAGE).scrollable(true)).maxByOrNull { it.visibleBounds.height() } ?: return
    // Keep gestures clear of the system gesture areas at the screen edges.
    list.setGestureMargin(device.displayWidth / 5)
    // fling() returns once the scroll has settled, false when the end is reached.
    for (i in 1..times) if (!list.fling(Direction.DOWN)) break
    for (i in 1..times) if (!list.fling(Direction.UP)) break
}

/** Home: wait for it and scroll through today's plan and the cards below. */
internal fun MacrobenchmarkScope.scrollHome() {
    openNav("Home")
    waitForHome()
    flingMainList()
}

/** The four primary tabs and (on phones) the More grid. */
internal fun MacrobenchmarkScope.visitMainTabs() {
    openNav("Play")
    device.await(By.text("Play vs Bots"), "Play screen")
    flingMainList(times = 1)

    openNav("Puzzles")
    device.await(By.text("Rated Puzzles"), "Puzzles hub")

    openNav("Learn")
    device.await(By.textStartsWith("Bite-sized interactive lessons"), "Learn screen")
    flingMainList(times = 1)

    openNav("Analysis")
    device.await(By.desc("Start a new analysis"), "analysis board")

    if (isPhoneLayout) {
        openNav("More")
        device.await(By.text("Library"), "More grid")
    }
}

private val SIDE_TO_MOVE = Pattern.compile("(White|Black) to move")

/**
 * Puzzles → "Solve puzzles" (the rated trainer): wait for the board, select and deselect a piece
 * of the side to move (shows its legal moves; no move is played), then go back to the hub.
 */
internal fun MacrobenchmarkScope.openRatedPuzzle() {
    openNav("Puzzles")
    device.await(By.text("Rated Puzzles"), "Puzzles hub")
    device.await(By.text("Solve puzzles"), "rated puzzles button").click()
    val banner = device.await(By.text(SIDE_TO_MOVE), "puzzle board", timeout = 15_000L)
    val side = banner.text.substringBefore(' ').lowercase()
    // Board squares read "e4, white knight" (a11y.square in the locales).
    device.findObject(By.desc(Pattern.compile("[a-h][1-8], $side (pawn|knight|bishop|rook|queen|king)")))?.let { square ->
        square.click()
        device.waitForIdle()
        square.click()
        device.waitForIdle()
    }
    device.pressBack()
    device.await(By.text("Rated Puzzles"), "Puzzles hub after back")
}

/** Analysis board with the live engine: wait for it to report, then scroll the side panel. */
internal fun MacrobenchmarkScope.openAnalysisBoard() {
    openNav("Analysis")
    device.await(By.desc("Start a new analysis"), "analysis board")
    // The engine line appears once the Rust engine has started searching.
    device.wait(Until.hasObject(By.textStartsWith("Depth ")), TIMEOUT_MS)
    flingMainList(times = 2)
}

/** The Openings library (278 openings with board previews): a long list to scroll. */
internal fun MacrobenchmarkScope.scrollOpeningsLibrary() {
    openSecondary("Openings")
    device.await(By.text(Pattern.compile("\\d+ openings")), "Openings library")
    flingMainList(times = 5)
}
