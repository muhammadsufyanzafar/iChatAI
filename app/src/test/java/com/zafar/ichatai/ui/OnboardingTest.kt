package com.zafar.ichatai.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zafar.ichatai.R
import com.zafar.ichatai.data.local.UserPreferences
import com.zafar.ichatai.ui.screens.OnboardingScreen
import com.zafar.ichatai.ui.screens.onboardingPages
import com.zafar.ichatai.ui.theme.IChatAITheme
import com.zafar.ichatai.ui.theme.LocalReducedMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class OnboardingTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun text(id: Int) = context.getString(id)

    private fun setIntro(onFinish: () -> Unit) {
        rule.setContent {
            IChatAITheme {
                CompositionLocalProvider(LocalReducedMotion provides true) { OnboardingScreen(onFinish) }
            }
        }
    }

    @Test
    fun notificationPageOnlyWhereThePermissionExists() {
        assertTrue(onboardingPages(sdkInt = 33).any { it.asksForNotifications })
        assertFalse(onboardingPages(sdkInt = 32).any { it.asksForNotifications })
        assertEquals(onboardingPages(33).size - 1, onboardingPages(32).size)
    }

    @Test
    fun nextWalksThroughEveryPageAndGetStartedFinishesOnce() {
        var finished = 0
        setIntro { finished++ }
        val pages = onboardingPages()

        rule.onNodeWithText(text(R.string.onboarding_welcome_title)).assertIsDisplayed()
        repeat(pages.size - 1) {
            rule.onNodeWithText(text(R.string.onboarding_next)).performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithText(text(pages.last().title)).assertIsDisplayed()
        // Skip is gone on the last page; the button now reads Get started.
        assertEquals(0, rule.onAllNodesWithTextCount(text(R.string.onboarding_skip)))
        assertEquals(0, finished)

        rule.onNodeWithText(text(R.string.onboarding_get_started)).performClick()
        assertEquals(1, finished)
    }

    @Test
    fun skipFinishesFromTheFirstPage() {
        var finished = 0
        setIntro { finished++ }
        rule.onNodeWithText(text(R.string.onboarding_skip)).performClick()
        assertEquals(1, finished)
    }

    @Test
    fun introIsShownToNewInstallsOnlyAndOnlyOnce() {
        val prefsFile = context.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
        prefsFile.edit().clear().commit()
        val prefs = UserPreferences(context)
        assertTrue(prefs.shouldShowOnboarding())

        prefs.setOnboardingComplete()
        assertFalse(prefs.shouldShowOnboarding())
        assertFalse(prefs.isFirstRun())

        // Someone updating from a version without the intro already finished their first run.
        prefsFile.edit().clear().putBoolean("is_first_run", false).commit()
        assertFalse(UserPreferences(context).shouldShowOnboarding())
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(value: String) =
        onAllNodes(androidx.compose.ui.test.hasText(value)).fetchSemanticsNodes().size
}
