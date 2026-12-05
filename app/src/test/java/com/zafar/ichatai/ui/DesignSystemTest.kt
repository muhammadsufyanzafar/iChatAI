package com.zafar.ichatai.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zafar.ichatai.data.local.entity.ChatSessionEntity
import com.zafar.ichatai.data.local.entity.ChatSessionWithCount
import com.zafar.ichatai.ui.components.ConversationAction
import com.zafar.ichatai.ui.components.ConversationCard
import com.zafar.ichatai.ui.components.SettingsRow
import com.zafar.ichatai.ui.components.SettingsSwitchRow
import com.zafar.ichatai.ui.theme.IChatAITheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignSystemTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun switchRowTogglesFromAnywhereOnTheRow() {
        rule.setContent {
            IChatAITheme {
                var on by remember { mutableStateOf(false) }
                SettingsSwitchRow(title = "Wi-Fi only", subtitle = "Save mobile data", icon = Icons.Outlined.Wifi, checked = on, onCheckedChange = { on = it })
            }
        }
        // The whole row is one toggleable node, so tapping the label flips the switch.
        rule.onNodeWithText("Wi-Fi only", useUnmergedTree = false).assertIsOff()
        rule.onNodeWithText("Save mobile data").performClick()
        rule.onNodeWithText("Wi-Fi only").assertIsOn()
    }

    @Test
    fun disabledRowDoesNotReactToClicks() {
        var clicks = 0
        rule.setContent {
            IChatAITheme {
                SettingsRow(title = "Delete cloud backup", enabled = false, onClick = { clicks++ })
            }
        }
        rule.onNodeWithText("Delete cloud backup").assertIsNotEnabled().performClick()
        assertEquals(0, clicks)
    }

    @Test
    fun conversationCardExposesMenuActionsToAccessibility() {
        val events = mutableListOf<String>()
        val item = ChatSessionWithCount(ChatSessionEntity(id = 7, title = "Trip plan", timestamp = System.currentTimeMillis()), messageCount = 4)
        rule.setContent {
            IChatAITheme {
                ConversationCard(
                    item = item,
                    onClick = { events += "open" },
                    onToggleStar = { events += "star" },
                    actions = listOf(
                        ConversationAction("Archive", Icons.Outlined.Archive) { events += "archive" },
                        ConversationAction("Delete", Icons.Outlined.Delete, destructive = true) { events += "delete" }
                    )
                )
            }
        }
        val card = rule.onNodeWithText("Trip plan")
        card.assert(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        card.performClick()
        rule.onNodeWithContentDescription("Add to favorites").performClick()

        // Overflow menu reaches the same actions as TalkBack.
        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Archive").performClick()

        assertEquals(listOf("open", "star", "archive"), events)
    }

    @Test
    fun conversationCardCustomActionRuns() {
        var archived = false
        val item = ChatSessionWithCount(ChatSessionEntity(id = 1, title = "Notes", timestamp = 0L), messageCount = 1)
        rule.setContent {
            IChatAITheme {
                ConversationCard(
                    item = item, onClick = {}, onToggleStar = {},
                    actions = listOf(ConversationAction("Archive", Icons.Outlined.Archive) { archived = true })
                )
            }
        }
        val actions = rule.onNodeWithText("Notes").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        rule.runOnIdle { actions.single { it.label == "Archive" }.action() }
        assertEquals(true, archived)
    }
}
