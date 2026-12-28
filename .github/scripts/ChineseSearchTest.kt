package io.github.bexonpak.regions

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.bexonpak.regions.feature.regions.MainActivity
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChineseSearchTest {
    @Test
    fun searchHintAndLocaleResultsAreLocalized() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                assertEquals("zh", activity.resources.configuration.locales[0].language)
                assertEquals("CN", activity.resources.configuration.locales[0].country)
                val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
                val item = toolbar.menu.findItem(R.id.search)
                assertNotNull(item)
                item.expandActionView()
                val search = item.actionView as SearchView
                assertEquals("输入语言或地区名称…", search.queryHint.toString())
                search.setQuery("zh", false)
                assertEquals("zh", search.query.toString())
                val manager = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                search.clearFocus()
                manager.hideSoftInputFromWindow(search.windowToken, 0)
            }
            var codes = emptyList<String>()
            val deadline = android.os.SystemClock.elapsedRealtime() + 15000
            while (android.os.SystemClock.elapsedRealtime() < deadline) {
                scenario.onActivity { activity ->
                    codes = visibleCodes(activity.window.decorView)
                }
                if (codes.isNotEmpty() && codes.all { it.startsWith("zh") }) break
                Thread.sleep(250)
            }
            assertTrue("Expected filtered Chinese locale codes, actual: " + codes, codes.isNotEmpty())
            assertTrue(codes.all { it.startsWith("zh") })
            Thread.sleep(3000)
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val settled = visibleCodes(activity.window.decorView)
                assertTrue("Filtered results must remain visible: " + settled, settled.isNotEmpty() && settled.all { it.startsWith("zh") })
            }
            val image = instrumentation.uiAutomation.takeScreenshot()
            assertNotNull(image)
            File(instrumentation.targetContext.filesDir, "zh-search.png").outputStream().use {
                assertTrue(image!!.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            scenario.close()
        }
    }
    private fun visibleCodes(view: View): List<String> {
        if (!view.isShown) return emptyList()
        if (view is TextView && view.id == R.id.code) return listOf(view.text.toString())
        if (view is ViewGroup) return (0 until view.childCount).flatMap { visibleCodes(view.getChildAt(it)) }
        return emptyList()
    }
}

