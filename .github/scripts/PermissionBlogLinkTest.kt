package io.github.bexonpak.regions

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.PatternMatcher
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.bexonpak.regions.customui.PermissionRequiredDialog
import io.github.bexonpak.regions.feature.regions.MainActivity
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PermissionBlogLinkTest {
    @Test
    fun permissionDialogBlogOpensCurrentArticle() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = "https://blog.bexonbai.com/archives/201"
        val filter = IntentFilter(Intent.ACTION_VIEW).apply {
            addDataScheme("https")
            addDataAuthority("blog.bexonbai.com", null)
            addDataPath("/archives/201", PatternMatcher.PATTERN_LITERAL)
        }
        val monitor = instrumentation.addMonitor(
            filter, Instrumentation.ActivityResult(Activity.RESULT_OK, null), true
        )
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                PermissionRequiredDialog(activity, {}, {}).show()
            }
            onView(withId(R.id.permissionRequiredDescription)).check { view, error ->
                if (error != null) throw error
                val textView = view as TextView
                val text = textView.text as Spanned
                val span = text.getSpans(0, text.length, URLSpan::class.java).single {
                    text.subSequence(text.getSpanStart(it), text.getSpanEnd(it)).toString() == "Blog"
                }
                assertEquals(target, span.url)
                assertTrue(textView.movementMethod is LinkMovementMethod)
            }
            instrumentation.waitForIdleSync()
            val image = instrumentation.uiAutomation.takeScreenshot()
            assertNotNull(image)
            File(instrumentation.targetContext.filesDir, "permission-blog.png").outputStream().use {
                assertTrue(image!!.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            onView(withId(R.id.permissionRequiredDescription)).check { view, error ->
                if (error != null) throw error
                val textView = view as TextView
                val text = textView.text as Spanned
                text.getSpans(0, text.length, URLSpan::class.java).single { it.url == target }.onClick(textView)
            }
            instrumentation.waitForIdleSync()
            assertEquals(1, monitor.hits)
        } finally {
            instrumentation.removeMonitor(monitor)
            scenario.close()
        }
    }
}

