package com.visualtasks.deck.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.visualtasks.deck.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Guards the 1.1.0 fix: an accidental close must never silently discard typed input. */
@RunWith(AndroidJUnit4::class)
class AddEditTaskSheetTest {

    @get:Rule
    val compose = createComposeRule()

    private fun str(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun closingDirtyEditor_asksBeforeDiscarding() {
        var dismissed = 0
        compose.setContent {
            TaskDeckTheme {
                AddEditTaskSheet(
                    request = EditorRequest(taskId = null, initialDate = LocalDate.of(2025, 3, 12)),
                    loadTask = { null },
                    onDismiss = { dismissed++ },
                    onSave = {},
                    onDelete = {},
                )
            }
        }
        compose.onNodeWithText(str(R.string.field_title)).performTextInput("Gas cylinder")
        compose.onNodeWithContentDescription(str(R.string.action_close)).performClick()

        compose.onNodeWithText(str(R.string.discard_title)).assertIsDisplayed()
        assertEquals(0, dismissed)

        compose.onNodeWithText(str(R.string.action_keep_editing)).performClick()
        compose.onNodeWithText("Gas cylinder").assertIsDisplayed()
        assertEquals(0, dismissed)

        compose.onNodeWithContentDescription(str(R.string.action_close)).performClick()
        compose.onNodeWithText(str(R.string.action_discard)).performClick()
        compose.waitForIdle()
        assertTrue(dismissed == 1)
    }

    @Test
    fun closingCleanEditor_closesImmediately() {
        var dismissed = 0
        compose.setContent {
            TaskDeckTheme {
                AddEditTaskSheet(
                    request = EditorRequest(taskId = null, initialDate = LocalDate.of(2025, 3, 12)),
                    loadTask = { null },
                    onDismiss = { dismissed++ },
                    onSave = {},
                    onDelete = {},
                )
            }
        }
        compose.onNodeWithContentDescription(str(R.string.action_close)).performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
    }
}
