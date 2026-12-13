package com.alsalama.custody

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseCategorizerTest {
    @Test fun fuelMustNotBeMistakenForCoffeeBeans() {
        assertEquals("وقود", classifyExpense("بنزين رضا حمدي").category)
        assertEquals("وقود", classifyExpense("سولار جامبو").category)
        assertEquals("مأكولات ومشروبات", classifyExpense("نص بن للمكتب").category)
    }

    @Test fun automotiveOilsBelongToCarMaintenanceNotFuel() {
        listOf("زيت محرك الفيرنا", "زيت موتور السيارة", "زيت فتيس شاهين").forEach {
            assertEquals("صيانة سيارات", classifyExpense(it).category)
        }
        val unclearOil = classifyExpense("شراء زيت")
        assertEquals("أخرى", unclearOil.category)
        assertTrue(unclearOil.needsManagerReview)
    }

    @Test fun unrecognizedSmokeDescriptionNeedsManagerReview() {
        val result = classifyExpense("دخان ورشة عفشة")
        assertEquals("أخرى", result.category)
        assertTrue(result.needsManagerReview)
    }

    @Test fun transportAndRoadFeesUseTheirOwnApprovedCategories() {
        listOf(
            "توك توك من صهرجت إلى ميت أبو خالد",
            "تروسيكل لنقل قلب الخلاط إلى المخرطة"
        ).forEach { assertEquals("مواصلات وانتقالات", classifyExpense(it).category) }
        assertEquals("نقل وشحن", classifyExpense("نولون مصطفى أبيار").category)
        listOf(
            "كارتة بوابة مدينة بدر",
            "ميزان جيش الفيوم",
            "رسوم دخول الريف الأوروبي"
        ).forEach { assertEquals("كارتات ورسوم عبور", classifyExpense(it).category) }
    }

    @Test fun ambiguousSadatExpenseNeedsManagerReview() {
        val result = classifyExpense("مصروفات السادات")
        assertEquals("أخرى", result.category)
        assertTrue(result.needsManagerReview)
    }

    @Test fun unknownDescriptionGoesToOtherAndNeedsReview() {
        val result = classifyExpense("مبلغ غير واضح")
        assertEquals("أخرى", result.category)
        assertTrue(result.needsManagerReview)
    }

    @Test fun foodAndMaintenanceExamplesAreRecognized() {
        assertEquals("مأكولات ومشروبات", classifyExpense("قهوة على الطريق").category)
        assertEquals("صيانة سيارات", classifyExpense("خرط طنابير الفيرنا").category)
        assertEquals("تشغيل ومصنعية", classifyExpense("مصنعية مخرطة وفريزة").category)
        assertEquals("مستلزمات إنتاج", classifyExpense("مسامير وصواميل لمساحات الخلاط").category)
    }

    @Test fun ambiguousDescriptionsStayInOtherForManagerReview() {
        listOf("مصنعية محمد النمس", "منظفات للحمام").forEach { description ->
            val result = classifyExpense(description)
            assertEquals("أخرى", result.category)
            assertTrue(result.needsManagerReview)
        }
    }
    @Test fun arabicTyposAndSpellingVariantsAreRecognized() {
        listOf("رلمان بلي للموتور", "رولمان بلى", "رولمان بلي").forEach {
            assertEquals("مستلزمات إنتاج", classifyExpense(it).category)
        }
        assertEquals("وقود", classifyExpense("بزين عربية النقل").category)
        assertEquals("صيانة سيارات", classifyExpense("صيانه موتور السياره").category)
        assertEquals("مستلزمات إنتاج", classifyExpense("مساميرر وصواميل").category)
        assertEquals("تشغيل ومصنعية", classifyExpense("مصنعيه لحام").category)
    }

    @Test fun shortWordsAreNotFuzzyMatchedInsideUnrelatedDescriptions() {
        assertEquals("أخرى", classifyExpense("شراء بندقية").category)
        assertEquals("أخرى", classifyExpense("شراء زيت").category)
    }

    @Test fun managerApprovedDescriptionsTeachFutureClassifications() {
        val examples = listOf(
            ExpenseLearningExample("شراء رولمان بلي للموتور", "مستلزمات إنتاج"),
            ExpenseLearningExample("مصنعية لحام قاعدة الموتور", "تشغيل ومصنعية")
        )
        assertEquals("مستلزمات إنتاج", classifyExpense("شراء رلمان بلي للموتور", examples).category)
        assertEquals("تشغيل ومصنعية", classifyExpense("مصنعية لحام قاعدة الموتور", examples).category)
    }

    @Test fun alSalamaPurchaseVocabularyIsFilteredIntoRelevantExpenseGroups() {
        listOf(
            "صاج 125×250 تخانة 5 ملي", "ملفوف 18 ملي", "ماسوره 6 بوصه",
            "زهر خام", "جويط 30 مم", "حديد 10 ملي", "عمود حديد",
            "عواميد حديد", "زاوية حديد", "الزوي", "خوصة", "خوص",
            "صاج مجلفن", "ماسورة مجلفنة"
        ).forEach { description ->
            assertEquals("خامات", classifyExpense(description).category)
        }

        listOf(
            "اويل سيل جير بوكس", "رولمان بلي للموتور", "مسمار مخ طاسة", "سير pvc",
            "مسامير وصواميل", "جلبة موتور", "قطع غيار ماكينة",
            "جيربوكس خلاطة", "موتور ماكينة خياطة", "لوحة ماكينة خياطة",
            "سلك لحام 4 ملي", "بنسة لحام", "بنطة 12 مم", "اسطوانات القطعية",
            "اسطوانات التجليخ", "فرشة سلك", "لقمة شنيور", "دريل حل ورباط",
            "ماكينة صنفرة", "كابل لحام", "فيشة دكر ILOCK", "جواند حراري"
        ).forEach { description ->
            assertEquals("مستلزمات إنتاج", classifyExpense(description).category)
        }

        assertEquals("صيانة سيارات", classifyExpense("كوتش السيارة الدبابة").category)
    }


    @Test fun vehicleFuelAndScaleTermsAreRecognized() {
        assertEquals("وقود", classifyExpense("جاز الجامبو").category)
        assertEquals("وقود", classifyExpense("سولار الجامبو").category)
        assertEquals("وقود", classifyExpense("بنزين الشاهين").category)
        assertEquals("كارتات ورسوم عبور", classifyExpense("ميزان طريق بلبيس").category)
        assertEquals("كارتات ورسوم عبور", classifyExpense("كارتا طريق").category)
    }

}
