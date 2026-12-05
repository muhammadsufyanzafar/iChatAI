package com.zafar.ichatai.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zafar.ichatai.ui.chat.Composer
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
class ComposerTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun sendIsEnabledOnlyWithTextAndSendsIt() {
        val sent = mutableListOf<String>()
        rule.setContent {
            IChatAITheme {
                var text by remember { mutableStateOf("") }
                Composer(
                    text = text, attachments = emptyList(), isGenerating = false, enabled = true,
                    onTextChange = { text = it }, onSend = { sent += text; text = "" }, onStop = {},
                    onAddAttachment = {}, onRemoveAttachment = {}
                )
            }
        }
        rule.onNodeWithTag("composer_send").assertIsNotEnabled()
        rule.onNodeWithTag("composer_input").performTextInput("Hello")
        rule.onNodeWithTag("composer_send").assertIsEnabled().performClick()
        assertEquals(listOf("Hello"), sent)
        rule.onNodeWithTag("composer_send").assertIsNotEnabled()
    }

    @Test
    fun stopReplacesSendWhileGenerating() {
        var stops = 0
        rule.setContent {
            IChatAITheme {
                Composer(
                    text = "", attachments = emptyList(), isGenerating = true, enabled = true,
                    onTextChange = {}, onSend = {}, onStop = { stops++ },
                    onAddAttachment = {}, onRemoveAttachment = {}
                )
            }
        }
        rule.onNodeWithTag("composer_stop").performClick()
        rule.onNodeWithTag("composer_send").assertDoesNotExist()
        assertEquals(1, stops)
    }
}
