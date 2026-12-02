package com.shreecast.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.shreecast.app.domain.model.CastError
import com.shreecast.app.ui.screens.ErrorScreen
import com.shreecast.app.ui.theme.ShreeCastTheme
import org.junit.Rule
import org.junit.Test

class ShreeCastUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun errorScreenDisplaysClearRecoveryActions() {
        composeTestRule.setContent {
            ShreeCastTheme {
                ErrorScreen(
                    error = CastError.NoTvFound,
                    onPrimaryAction = {},
                    onSecondaryAction = {}
                )
            }
        }

        composeTestRule.onNodeWithText("No TV Found").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rescan").assertIsDisplayed()
        composeTestRule.onNodeWithText("WiFi Troubleshooting").assertIsDisplayed()
    }
}
