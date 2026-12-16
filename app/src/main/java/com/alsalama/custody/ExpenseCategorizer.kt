package com.alsalama.custody

import java.util.Locale
import kotlin.math.abs

internal data class ExpenseClassification(
    val category: String,
    val needsManagerReview: Boolean
)

internal data class ExpenseLearningExample(
    val description: String,
    val category: String
)

private fun normalizeExpenseText(input: String): String {
    val normalized = input.trim().lowercase(Locale.ROOT)
        .replace("أ", "ا").replace("إ", "ا").replace("آ", "ا")
        .replace("ى", "ي").replace("ة", "ه")
        .replace("ؤ", "و").replace("ئ", "ي")
        .replace("ـ", "")
    return normalized.replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim().replace(Regex("\\s+"), " ")
}

/** Levenshtein distance with an early exit once the allowed typo budget is exceeded. */
private fun editDistanceAtMost(left: String, right: String, limit: Int): Int {
    if (abs(left.length - right.length) > limit) return limit + 1
    var previous = IntArray(right.length + 1) { it }
    var current = IntArray(right.length + 1)
    for (i in 1..left.length) {
        current[0] = i
        var rowMinimum = current[0]
        for (j in 1..right.length) {
            val cost = if (left[i - 1] == right[j - 1]) 0 else 1
            current[j] = minOf(
                previous[j] + 1,
                current[j - 1] + 1,
                previous[j - 1] + cost
            )
            rowMinimum = minOf(rowMinimum, current[j])
        }
        if (rowMinimum > limit) return limit + 1
        val swap = previous
        previous = current
        current = swap
    }
    return previous[right.length]
}

private fun tokenMatches(actual: String, expected: String): Boolean {
    if (actual == expected) return true
    // Avoid fuzzy matching short/common words such as "بن" or "زيت".
    if (expected.length < 4 || actual.length < 4) return false
    val allowedErrors = if (expected.length >= 8) 2 else 1
    return editDistanceAtMost(actual, expected, allowedErrors) <= allowedErrors
}

/**
 * Matches complete words and short phrases, while tolerating common Arabic spelling variants
 * and one/two-character typing mistakes. It deliberately does not use substring matching,
 * which caused unrelated descriptions to be classified by fragments of words.
 */
private fun hasAnyPhrase(text: String, phrases: List<String>): Boolean {
    val words = text.split(' ').filter { it.isNotBlank() }
    return phrases.any { phrase ->
        val expected = normalizeExpenseText(phrase).split(' ').filter { it.isNotBlank() }
        expected.isNotEmpty() && expected.size <= words.size &&
            (0..(words.size - expected.size)).any { start ->
                expected.indices.all { offset ->
                    tokenMatches(words[start + offset], expected[offset])
                }
            }
    }
}

/**
 * Classifies AlSalama expense descriptions using normalized Arabic words and typo-tolerant
 * phrase matching. Ambiguous and unknown descriptions remain reviewable instead of guessing.
 */
private fun learnedCategory(
    description: String,
    examples: List<ExpenseLearningExample>
): String? {
    val input = normalizeExpenseText(description)
    if (input.isBlank()) return null
    val inputWords = input.split(' ')
    val ranked = examples.mapNotNull { example ->
        val category = example.category
        if (category !in listOf(
                "مأكولات ومشروبات", "مواصلات وانتقالات", "وقود", "صيانة سيارات",
                "مستلزمات إنتاج", "خامات", "تشغيل ومصنعية", "كارتات ورسوم عبور",
                "نقل وشحن", "أخرى"
            )) return@mapNotNull null
        val sample = normalizeExpenseText(example.description)
        if (sample.isBlank()) return@mapNotNull null
        if (input == sample) return@mapNotNull category to 1.0
        val sampleWords = sample.split(' ')
        // A reviewed single word can be learned as an exact token when it is distinctive.
        // Short/common words are still ignored to avoid accidental category matches.
        if (sampleWords.size == 1) {
            val learnedWord = sampleWords.single()
            if (learnedWord.length < 4 || inputWords.none { it == learnedWord }) return@mapNotNull null
            return@mapNotNull category to 0.86
        }
        if (inputWords.size < 2) return@mapNotNull null
        val matched = inputWords.count { word ->
            sampleWords.any { candidate ->
                word == candidate || (word.length >= 4 && candidate.length >= 4 &&
                    editDistanceAtMost(word, candidate, 1) <= 1)
            }
        }
        val score = matched.toDouble() / maxOf(inputWords.size, sampleWords.size)
        if (score >= 0.8) category to score else null
    }.sortedByDescending { it.second }

    if (ranked.isEmpty()) return null
    val best = ranked.first()
    val conflicting = ranked.drop(1).firstOrNull {
        it.first != best.first && best.second - it.second < 0.15
    }
    return if (conflicting == null) best.first else null
}

internal fun classifyExpense(
    description: String,
    learnedExamples: List<ExpenseLearningExample> = emptyList()
): ExpenseClassification {
    val text = normalizeExpenseText(description)
    if (text.isBlank()) return ExpenseClassification("أخرى", true)
    learnedCategory(description, learnedExamples)?.let {
        return ExpenseClassification(it, false)
    }

    // These descriptions are intentionally reviewed manually; don't infer a category from fragments.
    if (hasAnyPhrase(text, listOf("دخان", "إكرامية", "إكراميات", "اكراميه", "اكراميات"))) {
        return ExpenseClassification("أخرى", true)
    }

    if (hasAnyPhrase(text, listOf("مصروف السادات", "مصروفات السادات", "مصنعية محمد النمس"))) {
        return ExpenseClassification("أخرى", true)
    }

    // Vehicle-specific parts must be classified before general workshop materials.
    if (hasAnyPhrase(text, listOf(
            "كوتش السيارة", "كوتش السياره", "كاوتش السيارة", "كاوتش السياره",
            "صيانة", "صيانه", "خرط", "طنابير", "تيل فرامل", "تيل",
            "مساعد", "عفشة", "عفشه", "ميكانيكي", "كهرباء السيارة",
            "كهرباء السياره", "زجاج السيارة", "زجاج السياره", "زجاج أمامي",
            "زجاج امامي", "غسيل السيارة", "غسيل السياره", "لمبة ليد للسيارة",
            "لمبه ليد للسياره", "كوتش كبلان", "زيت محرك", "زيت موتور",
            "زيت فتيس", "زيت فرامل", "زيت باور", "زيت سيارات"
        ))) return ExpenseClassification("صيانة سيارات", false)

    if (hasAnyPhrase(text, listOf("بنزين", "سولار", "جاز", "وقود", "تنك بنزين"))) {
        return ExpenseClassification("وقود", false)
    }

    if (hasAnyPhrase(text, listOf(
            "فطار", "غداء", "عشاء", "قهوة", "قهوه", "شاي", "بن", "نص بن",
            "سندوتش", "سندوتشات", "بلح", "مشروبات", "مياه", "اكل", "طعام"
        ))) return ExpenseClassification("مأكولات ومشروبات", false)

    if (hasAnyPhrase(text, listOf(
            "كارتة", "كرتة", "كارتا", "كارتات", "كرتات", "بوابة", "ميزان",
            "مرور", "رسوم دخول", "صحراوي", "رسوم عبور", "كارت عبور"
        ))) return ExpenseClassification("كارتات ورسوم عبور", false)

    if (hasAnyPhrase(text, listOf("شحن", "نقل بضاعة", "نقل خامات", "تحميل", "نولون", "سيارة نقل"))) {
        return ExpenseClassification("نقل وشحن", false)
    }

    if (hasAnyPhrase(text, listOf(
            "مواصلات", "انتقالات", "توك توك", "توكتوك", "توتوك",
            "تروسيكل", "مشوار", "تاكسي", "اجرة", "أجرة"
        ))) return ExpenseClassification("مواصلات وانتقالات", false)

    // Purchased spare parts and workshop consumables belong to production supplies,
    // even when the description also names the machine they fit.
    if (hasAnyPhrase(text, listOf(
            "اويل سيل", "أويل سيل", "اويلسيل", "رولمان بلي", "رولمان بلى",
            "بلية", "بليه", "كرسي بلية", "كرسي بليه", "جلبة", "جلبه",
            "قطع غيار", "مسمار", "مسامير", "صامولة", "صواميل", "سوست",
            "سير ماكينة", "سير موتور", "شحم", "زرجينة", "زرجينه", "طنبورة", "طنبوره"
        ))) return ExpenseClassification("مستلزمات إنتاج", false)

    // Purchased workshop consumables/tools: not raw materials or labor.
    if (hasAnyPhrase(text, listOf(
            "سلك لحام", "سير pvc", "سير بي في سي", "بنسة لحام", "بنطه", "بنطة", "بنط", "اسطوانات القطعية",
            "اسطوانة القطعية", "اسطوانات التجليخ", "اسطوانة تجليخ", "ديسك",
            "فرشة سلك", "فرشه سلك", "مفك", "شكرتون", "شيكرتون", "قفيز",
            "قصافة سلك", "قصافه سلك", "لقمة شنيور", "لقمه شنيور", "دراع استيم",
            "بنسة كلابة", "بنسة كلابه", "صفيحة منشار", "صفيحه منشار",
            "دريل", "شنيور", "ماكينة صنفرة", "ماكينه صنفره", "طقم شربون",
            "مصلب لزق", "نظارة لحام", "نظارات لحام", "كابل لحام",
            "كشاف", "فيشة دكر", "فيشة نتاية", "فيشه دكر", "فيشه نتايه",
            "جواند حراري", "بلجة نتاية", "بلجة دكر", "بلجه نتايه", "بلجه دكر",
            "جيربوكس", "جير بوكس", "موتور ماكينة", "ماتور ماكينة",
            "موتور نص حصان", "لوحة ماكينة خياطة", "ماكينة خياطة"
        ))) return ExpenseClassification("مستلزمات إنتاج", false)

    if (hasAnyPhrase(text, listOf(
            "مصنعية", "مصنعيات", "تشغيل", "لحام", "تقطيع", "تجميع",
            "تركيب", "فك وتركيب", "اجر صنايعي", "أجر صنايعي"
        ))) return ExpenseClassification("تشغيل ومصنعية", false)

    // Raw materials are the iron/steel stock purchased to fabricate equipment.
    // Do not classify spare parts, motors, gearboxes, PVC belts or workshop consumables as raw stock.
    if (hasAnyPhrase(text, listOf(
            "خامة", "خامات", "حديد", "حديد صلب", "صاج", "ألواح صاج", "لوح صاج",
            "ماسورة", "ماسوره", "مواسير", "ماسور", "عمود حديد", "أعمدة حديد",
            "عواميد", "عمود", "ملفوف", "زاوية", "زوايا", "زوي", "الزوي",
            "خوص", "خوصة", "خوصه", "مجلفن", "مواسير مجلفنة", "صاج مجلفن",
            "زهر خام", "زهر", "علب حديد", "علبة حديد", "علب ومواسير",
            "جويط", "جاويل", "ملفوف 90 ملي"
        ))) return ExpenseClassification("خامات", false)
    if (hasAnyPhrase(text, listOf(
            "نظارة لحام", "نظارات لحام", "عدة", "ادوات", "أدوات",
            "معدات سلامة", "منشار", "مفتاح", "مستلزمات انتاج", "مستلزمات إنتاج",
            "مستلزمات تشغيل", "مستلزمات ورشة", "معدات"
        ))) return ExpenseClassification("مستلزمات إنتاج", false)

    return ExpenseClassification("أخرى", true)
}
