package com.tvtools.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** App 已锁定简体中文：默认资源即中文，校验取值与格式化。 */
@RunWith(AndroidJUnit4::class)
class LocalizationTest {
    @Test
    fun resolvesChineseResourcesAndFormatsValues() {
        val context = context()
        assertEquals("设置", context.getString(R.string.settings))
        assertEquals("已选 12 项", context.getString(R.string.items_selected, 12))
        assertEquals("TV Tools", context.getString(R.string.app_name))
    }

    @Test
    fun selectsChinesePluralForms() {
        val resources = context().resources
        assertEquals("删除 1 张截图？", resources.getQuantityString(R.plurals.delete_screenshots, 1, 1))
        assertEquals("删除 5 张截图？", resources.getQuantityString(R.plurals.delete_screenshots, 5, 5))
        assertEquals("删除 21 张截图？", resources.getQuantityString(R.plurals.delete_screenshots, 21, 21))
    }

    private fun context(): Context =
        InstrumentationRegistry.getInstrumentation().targetContext
}