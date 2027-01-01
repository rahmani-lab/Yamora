package com.rahmanilab.yamora.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** All ten locales (English plus de, es, fr, tr, ja, ko, zh, ar, fa) must carry every translatable string. */
class LocalizationCompletenessTest {

    private val locales = listOf("de", "es", "fr", "tr", "ja", "ko", "zh", "ar", "fa")

    private fun resDir(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/res")
            if (candidate.isDirectory) return candidate
            val here = File(dir, "src/main/res")
            if (here.isDirectory) return here
            dir = dir.parentFile
        }
        error("app/src/main/res not found above ${System.getProperty("user.dir")}")
    }

    /** name -> (value, translatable) of every `<string>` in one strings.xml. */
    private fun load(folder: String): Map<String, Pair<String, Boolean>> {
        val file = File(resDir(), "$folder/strings.xml")
        assertTrue("$file missing", file.isFile)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val e = nodes.item(i) as Element
            e.getAttribute("name") to (e.textContent to (e.getAttribute("translatable") != "false"))
        }
    }

    private val placeholder = Regex("%(\\d+\\$)?[sdfx]")

    /** name -> (quantity -> text) of every `<plurals>` in one strings.xml. */
    private fun loadPlurals(folder: String): Map<String, Map<String, String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(resDir(), "$folder/strings.xml"))
        val nodes = doc.getElementsByTagName("plurals")
        return (0 until nodes.length).associate { i ->
            val e = nodes.item(i) as Element
            val items = e.getElementsByTagName("item")
            e.getAttribute("name") to (0 until items.length).associate { j ->
                val item = items.item(j) as Element
                item.getAttribute("quantity") to item.textContent
            }
        }
    }

    /** The quantities each locale's plural rules need (CLDR): Arabic six, Japanese, Korean and Chinese one. */
    private fun requiredQuantities(locale: String): Set<String> = when (locale) {
        "ar" -> setOf("zero", "one", "two", "few", "many", "other")
        "ja", "ko", "zh" -> setOf("other")
        else -> setOf("one", "other")
    }

    /** B2.6: every plural exists in all ten locales, with the quantities each language needs. */
    @Test
    fun everyPlural_existsInAllNineOtherLocales_withTheQuantitiesTheLanguageNeeds() {
        val base = loadPlurals("values")
        val problems = mutableListOf<String>()
        for (locale in locales) {
            val plurals = loadPlurals("values-$locale")
            for ((key, _) in base) {
                val items = plurals[key]
                if (items == null) problems += "$locale:$key missing"
                else if (!items.keys.containsAll(requiredQuantities(locale))) problems += "$locale:$key has ${items.keys}"
            }
        }
        assertTrue("Plural problems: ${problems.take(30)}", problems.isEmpty())
    }

    /** B2.6: a plural's "other" form has the English placeholders (other forms may word a count without it, as Arabic does). */
    @Test
    fun pluralPlaceholders_matchTheEnglishOnes() {
        fun normalized(text: String) = placeholder.findAll(text).map { it.value.replace(Regex("^%\\d+\\$"), "%") }.sorted().toList()
        val base = loadPlurals("values")
        val problems = mutableListOf<String>()
        for (locale in locales) {
            val plurals = loadPlurals("values-$locale")
            for ((key, items) in base) {
                val english = normalized(items.getValue("other"))
                val other = plurals[key]?.get("other") ?: continue
                if (normalized(other) != english) problems += "$locale:$key"
            }
        }
        assertTrue("Plural placeholders differ: ${problems.take(20)}", problems.isEmpty())
    }

    @Test
    fun everyTranslatableString_existsInAllNineOtherLocales() {
        val base = load("values")
        val missing = mutableListOf<String>()
        for (locale in locales) {
            val strings = load("values-$locale")
            base.filterValues { it.second }.keys.filter { it !in strings }.forEach { missing += "$locale:$it" }
        }
        assertTrue("Missing translations: ${missing.take(30)}", missing.isEmpty())
    }

    @Test
    fun noLocale_hasStringsThatDoNotExistInEnglish() {
        val base = load("values").keys
        for (locale in locales) {
            val extra = load("values-$locale").keys - base
            assertTrue("$locale has strings not in values/: $extra", extra.isEmpty())
        }
    }

    @Test
    fun formatPlaceholders_matchTheEnglishOnes() {
        val base = load("values")
        val problems = mutableListOf<String>()
        for (locale in locales) {
            val strings = load("values-$locale")
            for ((key, pair) in strings) {
                val english = base[key]?.first ?: continue
                val a = placeholder.findAll(english).map { it.value.replace(Regex("^%\\d+\\$"), "%") }.sorted().toList()
                val b = placeholder.findAll(pair.first).map { it.value.replace(Regex("^%\\d+\\$"), "%") }.sorted().toList()
                if (a != b) problems += "$locale:$key"
            }
        }
        assertTrue("Format placeholders differ: ${problems.take(20)}", problems.isEmpty())
    }

    private val homeKeys = listOf("home_reading_desc", "home_practice_desc", "home_nothing_to_review", "home_loading")

    @Test
    fun newHomeStrings_existAndAreNotBlank_inAllTenLocales() {
        for (folder in listOf("values") + locales.map { "values-$it" }) {
            val strings = load(folder)
            for (key in homeKeys) {
                val value = strings[key]?.first
                assertTrue("$folder is missing $key", value != null)
                assertFalse("$folder has a blank $key", value!!.isBlank())
            }
        }
    }

    @Test
    fun newHomeStrings_areDistinctFromEnglish_inTheNineTranslations() {
        val english = load("values")
        for (locale in locales) {
            val strings = load("values-$locale")
            for (key in homeKeys) {
                assertTrue("$locale:$key is still the English text", strings.getValue(key).first != english.getValue(key).first)
            }
        }
    }

    @Test
    fun persianHomeStrings_areTheAgreedOnes() {
        // home_nothing_to_review and home_loading are the maintainer-approved texts. The two descriptions were
        // shortened in the visual refinement (the originally approved longer texts wrapped to two lines in
        // Persian) and are pending the maintainer's approval.
        val fa = load("values-fa")
        assertEquals("خواندن متن و ذخیرهٔ واژه‌ها", fa.getValue("home_reading_desc").first)
        assertEquals("تمرین با واژه‌های شما", fa.getValue("home_practice_desc").first)
        assertEquals("فعلاً کارتی برای مرور ندارید", fa.getValue("home_nothing_to_review").first)
        assertEquals("در حال بارگذاری…", fa.getValue("home_loading").first)
    }

    @Test
    fun homeProgressAndHeadingStrings_areGone_becauseNoScreenUsesThem() {
        for (folder in listOf("values") + locales.map { "values-$it" }) {
            val strings = load(folder)
            for (key in listOf("home_daily_progress", "home_reviews_today", "home_day_streak", "home_review_ready", "home_caught_up", "home_welcome_title")) {
                assertFalse("$folder still has $key", key in strings)
            }
        }
    }
}
