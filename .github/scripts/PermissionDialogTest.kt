package io.github.bexonpak.regions

import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.bexonpak.regions.feature.regions.MainActivity
import java.io.File
import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PermissionDialogTest {
    @Test
    fun permissionInstructionsRemainReadable() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val enlarged = InstrumentationRegistry.getArguments().getString("largeFont") == "true"
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            onView(withId(R.id.tips)).perform(click())
            onView(withId(R.id.permissionInstructionsScroll)).check { view, error ->
                if (error != null) throw error
                val scroll = view as ScrollView
                val description = scroll.findViewById<TextView>(R.id.permissionRequiredDescription)
                assertTrue(description.text.contains("android.permission.CHANGE_CONFIGURATION"))
                assertTrue(description.text.contains("六位配对码"))
                assertTrue(scroll.isVerticalScrollBarEnabled)
                assertFalse(scroll.isScrollbarFadingEnabled)
                scroll.scrollTo(0, 0)
                if (enlarged) {
                    assertTrue("Expected scrolling with large text", scroll.canScrollVertically(1))
                } else {
                    assertFalse("Default font should display all instructions", scroll.canScrollVertically(1))
                }
            }
            onView(withId(R.id.wifiAdbButton)).check(matches(isDisplayed()))
            onView(withId(R.id.shizukuButton)).check(matches(isDisplayed()))
            onView(withId(R.id.dismissButton)).check(matches(isDisplayed()))
            instrumentation.waitForIdleSync()
            fun capture(name: String) {
                instrumentation.waitForIdleSync()
                Thread.sleep(1500)
                instrumentation.waitForIdleSync()
                val screen = instrumentation.uiAutomation.takeScreenshot()
                assertNotNull(screen)
                File(instrumentation.targetContext.filesDir, name).outputStream().use {
                    assertTrue(screen!!.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
            capture(if (enlarged) "permission-large-top.png" else "permission-full.png")
            if (enlarged) {
                onView(withId(R.id.permissionInstructionsScroll)).check { view, error ->
                    if (error != null) throw error
                    val scroll = view as ScrollView
                    val text = scroll.getChildAt(0)
                    scroll.scrollTo(0, text.height)
                    assertTrue(scroll.scrollY > 0)
                    assertFalse(scroll.canScrollVertically(1))
                    assertTrue(text.bottom <= scroll.scrollY + scroll.height)
                }
                onView(withId(R.id.wifiAdbButton)).check(matches(isDisplayed()))
                onView(withId(R.id.shizukuButton)).check(matches(isDisplayed()))
                onView(withId(R.id.dismissButton)).check(matches(isDisplayed()))
                instrumentation.waitForIdleSync()
                capture("permission-large-bottom.png")
            }
            onView(withId(R.id.dismissButton)).perform(click())
        } finally {
            scenario.close()
        }
    }
}
