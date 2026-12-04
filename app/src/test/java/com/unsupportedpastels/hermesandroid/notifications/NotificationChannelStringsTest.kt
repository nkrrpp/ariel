package com.unsupportedpastels.hermesandroid.notifications

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Channel names are product-visible in Android settings, so they are asserted
 * from the real resources instead of a duplicate Kotlin constant. The worker
 * resolves them with `getString`, so a missing translation fails here.
 */
class NotificationChannelStringsTest {

    private fun strings(path: String): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(File(path))
        val nodes = document.getElementsByTagName("string")
        val result = mutableMapOf<String, String>()
        for (index in 0 until nodes.length) {
            val element = nodes.item(index) as Element
            result[element.getAttribute("name")] = element.textContent
        }
        return result
    }

    @Test
    fun englishChannelsAndAppName() {
        val values = strings("src/main/res/values/strings.xml")
        assertEquals("Ariel", values["app_name"])
        assertEquals("Background connection", values["notification_channel_active"])
        assertEquals("Approval & input requests", values["notification_channel_attention"])
        assertEquals("Task completed", values["notification_channel_complete"])
        assertEquals("Errors & connection alerts", values["notification_channel_error"])
        assertEquals("Scheduled checks & watches", values["notification_channel_watch"])
    }

    @Test
    fun koreanChannelNamesMatchTheBrief() {
        val values = strings("src/main/res/values-ko/strings.xml")
        assertEquals("Ariel", values["app_name"])
        assertEquals("백그라운드 연결 유지", values["notification_channel_active"])
        assertEquals("승인 · 답변 요청", values["notification_channel_attention"])
        assertEquals("작업 완료 알림", values["notification_channel_complete"])
        assertEquals("오류 · 연결 경고", values["notification_channel_error"])
        assertEquals("예약 · 감시 알림", values["notification_channel_watch"])
    }

    @Test
    fun noMercuryBrandingInUserVisibleStrings() {
        listOf("src/main/res/values/strings.xml", "src/main/res/values-ko/strings.xml").forEach { path ->
            strings(path).forEach { (name, value) ->
                assertTrue("$path:$name still mentions Mercury", !value.contains("Mercury"))
            }
        }
    }
}
