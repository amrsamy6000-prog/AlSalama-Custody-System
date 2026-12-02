package com.alsalama.custody

import java.util.Locale

internal data class ExpenseClassification(
    val category: String,
    val needsManagerReview: Boolean
)

private fun normalizeExpenseText(input: String): String {
    val normalized = input.trim().lowercase(Locale.ROOT)
        .replace("أ", "ا").replace("إ", "ا").replace("آ", "ا")
        .replace("ى", "ي").replace("ة", "ه")
    return normalized.replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim().replace(Regex("\\s+"), " ")
}

private fun hasAnyPhrase(text: String, phrases: List<String>): Boolean {
    val padded = " $text "
    return phrases.any { phrase ->
        val normalizedPhrase = normalizeExpenseText(phrase)
        normalizedPhrase.isNotEmpty() && padded.contains(" $normalizedPhrase ")
    }
}

/**
 * Classifies the real expense descriptions used at AlSalama.
 * Unknown or ambiguous descriptions are kept under "أخرى" for manager review.
 */
internal fun classifyExpense(description: String): ExpenseClassification {
    val text = normalizeExpenseText(description)
    if (text.isBlank()) return ExpenseClassification("أخرى", true)

    // Only the ten approved categories are used. Unknown descriptions stay in Other for review.
    if (hasAnyPhrase(text, listOf("دخان", "إكرامية", "إكراميات", "اكراميه", "اكراميات"))) {
        return ExpenseClassification("أخرى", true)
    }

    if (hasAnyPhrase(text, listOf("مصروف السادات", "مصروفات السادات", "مصنعية محمد النمس"))) {
        return ExpenseClassification("أخرى", true)
    }

    if (hasAnyPhrase(text, listOf("بنزين", "سولار", "وقود", "تنك بنزين"))) {
        return ExpenseClassification("وقود", false)
    }

    if (hasAnyPhrase(text, listOf(
            "فطار", "غداء", "عشاء", "قهوة", "قهوه", "شاي", "بن", "نص بن",
            "سندوتش", "سندوتشات", "بلح", "مشروبات", "مياه", "اكل", "طعام"
        ))) return ExpenseClassification("مأكولات ومشروبات", false)

    if (hasAnyPhrase(text, listOf(
            "كارتة", "كرتة", "كارتات", "كرتات", "بوابة", "ميزان جيش",
            "مرور", "رسوم دخول", "صحراوي", "رسوم عبور", "كارت عبور"
        ))) return ExpenseClassification("كارتات ورسوم عبور", false)

    if (hasAnyPhrase(text, listOf("شحن", "نقل بضاعة", "نقل خامات", "تحميل", "نولون", "سيارة نقل"))) {
        return ExpenseClassification("نقل وشحن", false)
    }

    if (hasAnyPhrase(text, listOf(
            "مواصلات", "انتقالات", "توك توك", "توكتوك", "توتوك",
            "تروسيكل", "مشوار", "تاكسي", "اجرة", "أجرة"
        ))) return ExpenseClassification("مواصلات وانتقالات", false)

    if (hasAnyPhrase(text, listOf(
            "صيانة", "صيانه", "خرط", "طنابير", "تيل فرامل", "تيل",
            "مساعد", "عفشة", "عفشه", "ميكانيكي", "كهرباء السيارة",
            "كهرباء السياره", "زجاج السيارة", "زجاج السياره", "زجاج أمامي",
            "زجاج امامي", "غسيل السيارة", "غسيل السياره", "لمبة ليد للسيارة",
            "لمبه ليد للسياره", "كوتش كبلان", "زيت محرك", "زيت موتور",
            "زيت فتيس", "زيت فرامل", "زيت باور", "زيت سيارات"
        ))) return ExpenseClassification("صيانة سيارات", false)

    if (hasAnyPhrase(text, listOf(
            "مصنعية", "مصنعيات", "تشغيل", "لحام", "تقطيع", "تجميع",
            "تركيب", "فك وتركيب", "اجر صنايعي", "أجر صنايعي"
        ))) return ExpenseClassification("تشغيل ومصنعية", false)

    if (hasAnyPhrase(text, listOf(
            "خامة", "خامات", "ماسور", "جلب", "كاتينة", "كاتينه", "مسامير",
            "صواميل", "زرجينة", "زرجينه", "سيليكون", "سيلكون", "سوست",
            "شحم", "خوص", "قطع غيار", "قلب الخلاط", "صاج تيل", "يد استيم"
        ))) return ExpenseClassification("خامات", false)

    if (hasAnyPhrase(text, listOf(
            "نظارة لحام", "نظارات لحام", "عدة", "ادوات", "أدوات",
            "معدات سلامة", "منشار", "مفتاح", "مستلزمات انتاج", "مستلزمات إنتاج",
            "مستلزمات تشغيل", "مستلزمات ورشة", "معدات"
        ))) return ExpenseClassification("مستلزمات إنتاج", false)

    return ExpenseClassification("أخرى", true)
}
