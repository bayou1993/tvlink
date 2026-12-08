package com.tvtools.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DebloatMatcherTest {

    private fun profile(id: String, tv: String, brand: String, os: String) =
        DebloatProfile(id, tv, brand, os, "notes", "$id.txt")

    private val jio = profile(
        "jio-stb-c200a",
        "Jio STB C200A (Jio, 4KOTTSTB, MSTB, Amlogic)",
        "Jio",
        "Android 11 (AOSP, no Google services)",
    )

    @Test
    fun `matches the Jio box by product and device even with uppercase tokens`() {
        val index = DebloatIndex(1, "CleanYourTV", "url", "MIT", listOf(jio))
        assertEquals(jio, matchProfile(index, "4KOTTSTB", "Jio", "MSTB", "11"))
        assertEquals(jio, matchProfile(index, "Jio STB C200A", "JIO", "mstb", "11"))
    }

    @Test
    fun `matches a Xiaomi Fire TV by model code and brand`() {
        val xiaomi = profile(
            "xiaomi-f2-fire-tv-aftma2857f",
            "Xiaomi F2 Fire TV (AFTMA2857F, codename shine), Fire OS 7",
            "Xiaomi",
            "Android 9",
        )
        val other = profile("samsung-ue50", "Samsung UE50 (Tizen)", "Samsung", "Linux")
        val index = DebloatIndex(1, "CleanYourTV", "url", "MIT", listOf(other, xiaomi))
        assertEquals(xiaomi, matchProfile(index, "AFTMA2857F", "Xiaomi", "shine", "9"))
    }

    @Test
    fun `picks the exact Fire TV stick generation`() {
        val newer = profile(
            "amazon-fire-tv-stick-4k-2023",
            "Amazon Fire TV Stick 4K, 2nd gen 2023 (AFTKM, karat), Brazil",
            "Amazon",
            "Android 11",
        )
        val older = profile(
            "amazon-fire-tv-stick-4k-2018",
            "Amazon Fire TV Stick 4K (AFTMM, mace)",
            "Amazon",
            "Android 7",
        )
        val index = DebloatIndex(1, "CleanYourTV", "url", "MIT", listOf(older, newer))
        assertEquals(newer, matchProfile(index, "AFTKM", "Amazon", "karat", "11"))
        assertEquals(older, matchProfile(index, "AFTMM", "Amazon", "mace", "7"))
    }

    @Test
    fun `returns null when nothing reaches the score threshold`() {
        val index = DebloatIndex(1, "CleanYourTV", "url", "MIT", listOf(jio))
        assertNull(matchProfile(index, "ZZ-100", "BrandX", "box", "14"))
        assertNull(matchProfile(index, "", "", "", ""))
    }

    @Test
    fun `short or coincidental model never selects a profile`() {
        val index = DebloatIndex(1, "CleanYourTV", "url", "MIT", listOf(jio))
        assertNull(matchProfile(index, "TV", "", "", ""))
        assertNull(matchProfile(index, "A", "", "", ""))
        assertNull(matchProfile(index, "Long.MAX_VALUE", "", "", ""))
        assertNull(matchProfile(index, "Xiaomi", "Xiaomi", "", ""))
    }

    @Test
    fun `prefers the manufacturer's single list over a cross-brand codename`() {
        val jio = profile(
            "jio-stb-c200a",
            "Jio STB C200A (Jio, 4KOTTSTB, MSTB, Amlogic)",
            "Jio",
            "Android 11",
        )
        val btv = profile(
            "btv-b11",
            "BTV B11 (franklin, Amlogic), streaming box",
            "BTV",
            "Android 9",
        )
        val index = DebloatIndex(1, "CleanYourTV", "url", "MIT", listOf(btv, jio))
        assertEquals(jio, matchProfile(index, "JHSD200", "Jio", "franklin", "9"))
    }

    @Test
    fun `matches MiTV-MOOQ1 to the list that names it, not MOOQ0`() {
        val mooq1 = profile(
            "xiaomi-mi-tv-4a",
            "Xiaomi Mi TV 4A (MiTV-MOOQ1)",
            "Xiaomi",
            "Android TV 10 and 11",
        )
        val mooq0 = profile(
            "xiaomi-mitv-mooq0",
            "Xiaomi Mi TV (MiTV-MOOQ0)",
            "Xiaomi",
            "Android TV 10",
        )
        val index = DebloatIndex(1, "CleanYourTV", "url", "MIT", listOf(mooq0, mooq1))
        assertEquals(mooq1, matchProfile(index, "MiTV-MOOQ1", "Xiaomi", "mooq1", "11"))
    }

    @Test
    fun `prefers punctuation insensitive token matches`() {
        val hisense = profile(
            "hisense-a4-fire-tv-aftha004",
            "Hisense A4 Fire TV (AFTHA004, capra)",
            "Hisense",
            "Fire OS 7 / Android 9",
        )
        val index = DebloatIndex(1, "CleanYourTV", "url", "MIT", listOf(hisense, jio))
        assertEquals(hisense, matchProfile(index, "AFTHA004", "Hisense", "capra", "9"))
    }
}
