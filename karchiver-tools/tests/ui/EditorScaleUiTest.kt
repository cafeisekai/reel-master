package com.kerneldroid.karchiver.text

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kerneldroid.karchiver.text.api.*
import com.kerneldroid.karchiver.text.ui.KArchiverTextScreen
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w430dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorScaleUiTest {
    @get:Rule val rule = createComposeRule()
    private val scratch = TextDocumentSource.Scratch()
    private val prefs get() = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("karchiver_text_prefs", Context.MODE_PRIVATE)

    private fun show(original: String, wrap: Boolean) {
        prefs.edit().putBoolean("word_wrap", wrap).commit()
        TextSessionStore.put(
            TextEditorSession(
                scratch.sessionKey, scratch, TextAccessMode.LOCAL_WRITABLE, TextFormat.PLAIN,
                original, original, "UTF-8", LineEnding.LF
            )
        )
        rule.setContent { MaterialTheme { KArchiverTextScreen(scratch, onExit = {}) } }
        rule.waitForIdle()
        val field = rule.onNode(hasSetTextAction())
        assertEquals(original, field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        assertFalse(TextSessionStore.get(scratch.sessionKey)!!.isDirty)
    }

    @After fun close() {
        TextSessionStore.remove(scratch.sessionKey)
        prefs.edit().remove("word_wrap").commit()
    }

    @Test fun longLogWithLineNumbers() = show("entry\n".repeat(14_000), true)

    @Test fun longUnwrappedLine() = show("x".repeat(38_000), false)
}
