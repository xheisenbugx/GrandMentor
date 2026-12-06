package io.github.xheisenbugx.grandmentor.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the app's Baseline Profile (and startup profile) by running the critical journeys on a
 * device. Run with `./gradlew :app:generateBaselineProfile` (see android/README.md); the result is
 * written to app/src/main/generated/baselineProfiles/.
 *
 * Uses the app's current data on the device (it does not clear it); the app must be in English.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    /** Cold start to Home: also goes into startup-prof.txt (DEX layout of the release build). */
    @Test
    fun startup() = rule.collect(packageName = TARGET_PACKAGE, includeInStartupProfile = true) {
        startToHome()
    }

    /** The main journeys after start-up. */
    @Test
    fun journeys() = rule.collect(packageName = TARGET_PACKAGE) {
        startToHome()
        scrollHome()
        visitMainTabs()
        openRatedPuzzle()
        openAnalysisBoard()
        scrollOpeningsLibrary()
    }
}
