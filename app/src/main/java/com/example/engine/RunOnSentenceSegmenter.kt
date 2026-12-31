package com.example.engine

import com.example.data.local.IraqiWordEntity
import com.example.data.local.LearnedWordEntity
import com.example.data.local.PersonalWordEntity
import com.example.data.repository.ArabicNormalizer

/**
 * Segments glued/run-on words where the user forgot to type spaces
 * (e.g., "هسهاروحللمستشفى" -> "هسه اروح للمستشفى", "howareyou" -> "how are you")
 * using dynamic programming scored by word frequency, Arabic proclitic morphology,
 * and conversational bigram coherence.
 */
object RunOnSentenceSegmenter {

    data class VocabIndex(
        val arWords: Map<String, Int>,
        val arExactDisplay: Map<String, String>,
        val enWords: Map<String, Int>,
        val topArWords: List<Pair<String, Int>>,
        val topEnWords: List<Pair<String, Int>>
    )

    data class SegmentedResult(
        val spacedText: String,
        val tokens: List<String>,
        val isPartialTailCompletion: Boolean = false
    )

    private data class WordMatch(
        val weight: Int,
        val isClitic: Boolean,
        val cliticPenalty: Int
    )

    private data class DpState(
        val score: Int,
        val prevIndex: Int,
        val tokenNorm: String,
        val wordCount: Int
    )

    private val extraArabicEverydayWords: Map<String, Int> = mapOf(
        // Pronouns, demonstratives & particles
        "انا" to 960, "اني" to 960, "انت" to 955, "انتي" to 920, "انتم" to 915,
        "هو" to 945, "هي" to 940, "احنا" to 950, "نحن" to 930, "هم" to 925,
        "هذا" to 965, "هذه" to 960, "ذوله" to 880, "هذول" to 880, "هذوله" to 875,
        "في" to 990, "من" to 985, "على" to 980, "الى" to 975, "عن" to 940, "مع" to 945,
        "ما" to 960, "لا" to 960, "يا" to 945, "ان" to 960, "او" to 925,
        "بس" to 945, "لكن" to 900, "لان" to 910, "علمود" to 905, "علمودك" to 895,
        "مشان" to 890, "عشان" to 895, "حتى" to 920, "لو" to 920, "اذا" to 930,
        "كل" to 950, "كلش" to 955, "فد" to 900, "مو" to 950, "اي" to 930,
        "دا" to 910, "جا" to 895, "يم" to 910, "يمي" to 905, "يمك" to 915,
        "يمه" to 895, "يمنا" to 910, "يمكم" to 895, "ويا" to 920, "وياك" to 930,
        "وياي" to 925, "وياه" to 905, "وياها" to 900, "ويانا" to 915, "وياكم" to 905,
        "عند" to 930, "عندي" to 945, "عندك" to 940, "عنده" to 920, "عدنا" to 930, "عدكم" to 920,
        "الي" to 915, "الك" to 915, "اله" to 900, "النا" to 910, "الكم" to 905,
        "مني" to 925, "منك" to 930, "منه" to 915, "منا" to 915, "منكم" to 910,
        "علي" to 925, "عليك" to 925, "عليه" to 915, "عليها" to 910, "علينا" to 915,
        "بي" to 905, "لي" to 910, "له" to 900, "لك" to 915, "بك" to 915,
        "فوك" to 890, "فوق" to 900, "تحت" to 900, "جوا" to 895, "كدام" to 890, "ورا" to 895,

        // Everyday Iraqi & MSA verbs (all common persons & tenses)
        "اروح" to 960, "تروح" to 935, "يروح" to 935, "نروح" to 940,
        "رحت" to 935, "راح" to 945, "رحنا" to 925, "راحو" to 915,
        "رايح" to 945, "رايحه" to 915, "رايحين" to 910,
        "اذهب" to 940, "تذهب" to 920, "يذهب" to 920, "نذهب" to 925, "ذهبت" to 920,
        "اجي" to 950, "تجي" to 935, "يجي" to 935, "نجي" to 925,
        "اجيت" to 930, "اجينا" to 920, "جاي" to 935,
        "اوصل" to 935, "توصل" to 925, "يوصل" to 925, "نوصل" to 930,
        "وصلت" to 940, "وصلنا" to 925, "وصل" to 930, "واصل" to 930,
        "اريد" to 965, "تريد" to 940, "يريد" to 935, "نريد" to 935,
        "اشوف" to 940, "تشوف" to 925, "يشوف" to 920, "نشوف" to 925,
        "اشوفك" to 945, "تشوفني" to 920, "شفت" to 930, "شفتك" to 930, "شفته" to 915,
        "شوف" to 940, "شوفني" to 915, "باوع" to 935, "انظر" to 920,
        "اسوي" to 935, "تسوي" to 930, "يسوي" to 920, "نسوي" to 925,
        "سويت" to 930, "مسوي" to 920, "شتسوي" to 930,
        "اكدر" to 935, "تكدر" to 930, "يكدر" to 920, "نكدر" to 925,
        "اقدر" to 930, "تقدر" to 925, "يقدر" to 920, "نقدر" to 925,
        "اكول" to 935, "تكول" to 925, "يكول" to 925, "نكول" to 920,
        "اكلك" to 965, "اكولك" to 930, "كتلك" to 935, "كتلي" to 930, "كلي" to 935,
        "اقول" to 940, "تقول" to 925, "يقول" to 925, "نقول" to 925, "قلت" to 925,
        "احجي" to 955, "تحجي" to 925, "يحجي" to 925, "نحجي" to 930, "حجيت" to 920,
        "اسولف" to 915, "نسولف" to 915, "سولف" to 915,
        "اخابر" to 945, "تخابر" to 920, "يخابر" to 920, "نخابر" to 920,
        "اخابرك" to 945, "نخابرك" to 950, "خابرني" to 945, "خابرتك" to 925,
        "اتصل" to 945, "تتصل" to 925, "يتصل" to 920, "نتصل" to 935, "اتصلت" to 925,
        "ادز" to 925, "تدز" to 920, "يدز" to 915, "ندز" to 915,
        "دزلي" to 945, "دزيت" to 920, "دزيتلك" to 935, "ارسل" to 935, "ارسللي" to 915, "ارسلت" to 920,
        "انتظر" to 940, "تنتظر" to 920, "ينتظر" to 915, "ننتظر" to 925, "منتظر" to 925, "انتظرني" to 930,
        "اساعد" to 925, "تساعد" to 925, "يساعد" to 920, "نساعد" to 920, "ساعدني" to 935, "تساعدني" to 935,
        "اكعد" to 920, "تكعد" to 910, "كاعد" to 935, "اكوم" to 915, "كوم" to 920,
        "اطلع" to 935, "تطلع" to 925, "يطلع" to 920, "نطلع" to 935, "طلعت" to 930, "طالع" to 930,
        "ارجع" to 935, "ترجع" to 925, "يرجع" to 920, "نرجع" to 930, "رجعت" to 930, "راجع" to 930,
        "ادخل" to 925, "تدخل" to 915, "دخلت" to 920, "داخل" to 920,
        "انام" to 925, "تنام" to 915, "ينام" to 915, "ننام" to 915, "نمت" to 920, "نايم" to 920,
        "اكل" to 930, "تاكل" to 920, "ياكل" to 915, "ناكل" to 925, "اكلات" to 890,
        "اشرب" to 925, "تشرب" to 915, "يشرب" to 915, "نشرب" to 920,
        "اخلص" to 925, "تخلص" to 925, "يخلص" to 920, "نخلص" to 925, "خلصت" to 935, "خلص" to 935,
        "ابدا" to 915, "نبدا" to 915, "بديت" to 915, "اكمل" to 920, "تكمل" to 915, "نكمل" to 920, "كملت" to 920,
        "اعرف" to 940, "تعرف" to 930, "يعرف" to 925, "نعرف" to 930, "عرفت" to 925,
        "ادري" to 940, "تدري" to 925, "يدري" to 920, "ندري" to 920,
        "افهم" to 925, "تفهم" to 920, "فهمت" to 930, "انسى" to 920, "تنسى" to 920, "نسيت" to 930,
        "اتذكر" to 920, "تذكر" to 920, "تذكرت" to 920,
        "اشتغل" to 930, "تشتغل" to 920, "يشتغل" to 920, "نشتغل" to 920, "اشتغلت" to 920,
        "ادرس" to 920, "تدرس" to 915, "ندرس" to 915, "درست" to 915,
        "اقرا" to 920, "تقرا" to 915, "قريت" to 915, "اكتب" to 925, "تكتب" to 915, "كتبت" to 920,
        "اشتري" to 925, "تشتري" to 915, "نشتري" to 920, "اشتريت" to 920,
        "ادفع" to 915, "تدفع" to 915, "دفعت" to 915,
        "اجيب" to 925, "تجيب" to 920, "نجيب" to 920, "جبت" to 925, "جيبلي" to 930,
        "اخذ" to 925, "تاخذ" to 920, "ناخذ" to 920, "خذت" to 920,
        "انطي" to 920, "تنطي" to 915, "انطيني" to 930, "انطيتك" to 920,
        "تعال" to 950, "تعالي" to 920, "تعاي" to 925, "روح" to 945,
        "صبلي" to 945, "انجب" to 935, "نتفاهم" to 920, "نلتقي" to 930,

        // Everyday nouns, places, health, daily life & western words
        "مستشفى" to 945, "عيادة" to 910, "صيدلية" to 910, "طوارئ" to 900, "مختبر" to 895,
        "فحص" to 905, "تحليل" to 900, "علاج" to 915, "دواء" to 910, "دوا" to 900,
        "دكتور" to 935, "طبيب" to 920, "ممرض" to 890, "صحة" to 920, "عافية" to 925, "سلامات" to 925,
        "بيت" to 955, "منزل" to 930, "شقة" to 900, "غرفة" to 920, "مطبخ" to 900,
        "باب" to 915, "شارع" to 920, "منطقة" to 910, "مدينة" to 920,
        "شغل" to 950, "عمل" to 940, "مكتب" to 920, "شركة" to 925, "دائرة" to 905, "محل" to 920,
        "سوق" to 930, "مول" to 915, "سوبرماركت" to 905, "مطعم" to 925, "كوفي" to 920, "مقهى" to 905,
        "فندق" to 910, "مطار" to 925, "محطة" to 910, "كراج" to 900, "مرور" to 900, "ازدحام" to 910,
        "مدرسة" to 930, "جامعة" to 930, "كلية" to 920, "معهد" to 900, "امتحان" to 920, "محاضرة" to 910,
        "واجب" to 910, "درس" to 915, "استاذ" to 920, "معلم" to 905, "طالب" to 915,
        "سيارة" to 940, "تاكسي" to 920, "تكسي" to 915, "باص" to 905, "طيارة" to 905, "بنزين" to 900,
        "موبايل" to 935, "تلفون" to 930, "شاحن" to 920, "شحن" to 915, "بطارية" to 910,
        "انترنت" to 930, "واتساب" to 920, "تلكرام" to 910, "انستا" to 900, "رابط" to 915,
        "موقع" to 935, "لوكيشن" to 915, "صورة" to 935, "فيديو" to 925, "ملف" to 925,
        "رسالة" to 940, "مسج" to 915, "اتصال" to 930, "رقم" to 935, "حساب" to 930, "باسورد" to 915,
        "فلوس" to 935, "راتب" to 915, "سعر" to 925, "فاتورة" to 910, "توصيل" to 920, "دليفري" to 915,
        "اوردر" to 915, "طلب" to 930, "موعد" to 930, "حجز" to 915, "تذكرة" to 905,
        "شغلة" to 935, "سالفة" to 920, "موضوع" to 930, "مشكلة" to 935, "حل" to 925,
        "خبر" to 920, "اخبار" to 930, "شي" to 945, "شيء" to 940,
        "مي" to 940, "ماء" to 940, "جاي" to 940, "شاي" to 940, "كهوة" to 925, "قهوة" to 935,
        "خبز" to 920, "صمون" to 915, "تمن" to 915, "مركة" to 905, "عصير" to 920, "اكل" to 930,
        "فطور" to 910, "غدا" to 915, "عشا" to 915, "عشاء" to 915, "غداء" to 915,
        "وقت" to 940, "ساعة" to 935, "دقيقة" to 930, "يوم" to 945, "اسبوع" to 920, "شهر" to 920, "سنة" to 925,
        "الصبح" to 935, "الظهر" to 925, "العصر" to 925, "المغرب" to 920, "الليل" to 930,
        "هسه" to 970, "هسة" to 955, "الان" to 955, "اليوم" to 960, "باجر" to 950,
        "بكرة" to 930, "غدا" to 935, "البارحة" to 930, "امس" to 930, "بعدين" to 945, "حاليا" to 930,
        "قبل" to 935, "بعد" to 940, "سريع" to 925, "بسرعة" to 940, "حالا" to 925, "فورا" to 915,
        "شوية" to 945, "كثير" to 935, "هواية" to 935, "قليل" to 925, "جدا" to 940,
        "ممكن" to 950, "لازم" to 945, "ضروري" to 940, "مهم" to 940, "عادي" to 940,
        "محتاج" to 940, "محتاجه" to 920, "جاهز" to 940, "مشغول" to 935, "تعبان" to 935,
        "فرحان" to 930, "مرتاح" to 920, "مريض" to 925, "مختفي" to 905,
        "حبيبي" to 955, "عيني" to 940, "اخوي" to 940, "اخويه" to 925, "اخي" to 945,
        "اختي" to 935, "امي" to 945, "ابي" to 940, "ابوي" to 930, "اهلي" to 930,
        "صديقي" to 945, "صاحبي" to 930, "الشباب" to 930, "الناس" to 940, "الكل" to 935, "الجميع" to 935,
        "قلبي" to 935, "كلبي" to 935, "غالي" to 930, "ورد" to 920, "وردة" to 920,
        "مبروك" to 940, "بالتوفيق" to 940, "شكرا" to 965, "عفوا" to 940, "اسف" to 940,
        "ممنون" to 935, "تسلم" to 945, "تدلل" to 940, "عاشت" to 930, "ايدك" to 935,
        "السلام" to 965, "عليكم" to 965, "رحمة" to 945, "الله" to 985, "بركاته" to 935,
        "صباح" to 960, "مساء" to 955, "الخير" to 965, "النور" to 950, "جمعة" to 935, "مباركة" to 935,
        "شلون" to 965, "شلونك" to 970, "شلونج" to 945, "شلونكم" to 940,
        "شكو" to 960, "ماكو" to 960, "اكو" to 950, "شنو" to 960, "ليش" to 955,
        "وين" to 960, "وينك" to 955, "وينج" to 935, "شوكت" to 950, "منو" to 945, "شكد" to 945,
        "هلو" to 960, "هلا" to 955, "مرحبا" to 960, "اهلا" to 955, "وسهلا" to 940,
        "زين" to 960, "خوش" to 950, "تمام" to 960, "ماشي" to 960, "حاضر" to 935, "طيب" to 940,
        "اكيد" to 950, "طبعا" to 945, "يمكن" to 935, "صح" to 940, "حرام" to 915, "خطية" to 925,
        "صدك" to 940, "هيج" to 940, "كافي" to 935, "يمعود" to 940, "فدوة" to 935,
        "الحمد" to 960, "لله" to 975, "بخير" to 955, "عسل" to 915, "نورت" to 930,
        "شاء" to 950, "بغداد" to 945, "العراق" to 955, "البصرة" to 930, "اربيل" to 925, "الموصل" to 925,
        "النجف" to 925, "كربلاء" to 925, "انشالله" to 935, "اوكي" to 945, "ثانكس" to 915, "بليز" to 920
    )

    private val extraEnglishEverydayWords: Map<String, Int> = mapOf(
        "i" to 990, "a" to 980, "am" to 970, "is" to 980, "are" to 980, "was" to 960, "were" to 945,
        "be" to 975, "been" to 945, "will" to 965, "would" to 950, "can" to 965, "could" to 945,
        "should" to 945, "have" to 970, "has" to 955, "had" to 945, "do" to 965, "does" to 945, "did" to 955,
        "to" to 985, "the" to 995, "in" to 980, "on" to 970, "at" to 965, "for" to 970, "with" to 965,
        "from" to 960, "of" to 980, "by" to 945, "and" to 985, "or" to 955, "but" to 955, "so" to 950, "if" to 955,
        "my" to 970, "your" to 965, "our" to 945, "his" to 945, "her" to 945, "their" to 940,
        "me" to 965, "you" to 980, "him" to 940, "us" to 945, "them" to 945, "it" to 975,
        "this" to 965, "that" to 965, "there" to 955, "here" to 955, "where" to 955, "when" to 955,
        "why" to 950, "how" to 965, "what" to 965, "who" to 950,
        "go" to 955, "going" to 955, "went" to 940, "come" to 950, "coming" to 945, "came" to 935,
        "want" to 960, "need" to 955, "love" to 955, "like" to 955, "know" to 955, "think" to 945,
        "see" to 955, "call" to 950, "send" to 945, "wait" to 940, "help" to 950, "tell" to 945,
        "hospital" to 940, "clinic" to 915, "pharmacy" to 910, "doctor" to 935,
        "home" to 955, "house" to 940, "work" to 955, "office" to 930, "school" to 940,
        "university" to 925, "market" to 930, "airport" to 925, "restaurant" to 920,
        "today" to 955, "tomorrow" to 945, "tonight" to 930, "yesterday" to 920, "now" to 960,
        "later" to 945, "soon" to 940, "morning" to 950, "evening" to 930, "night" to 945,
        "hello" to 965, "hi" to 960, "hey" to 945, "bye" to 940, "thanks" to 965, "thank" to 960,
        "please" to 960, "sorry" to 950, "okay" to 955, "ok" to 955, "good" to 965, "great" to 955,
        "fine" to 945, "well" to 950, "very" to 955, "much" to 945, "more" to 945,
        "friend" to 945, "brother" to 940, "sister" to 935, "family" to 940,
        "car" to 935, "taxi" to 930, "bus" to 920, "way" to 940, "back" to 945,
        "message" to 940, "location" to 930, "phone" to 945, "water" to 940, "tea" to 935, "coffee" to 935
    )

    private val baseIndex: VocabIndex by lazy {
        buildIndex(
            iraqiWords = emptyList(),
            personalWords = emptyList(),
            learnedWords = emptyList()
        )
    }

    fun defaultIndex(): VocabIndex = baseIndex

    fun buildIndex(
        iraqiWords: List<IraqiWordEntity>,
        personalWords: List<PersonalWordEntity>,
        learnedWords: List<LearnedWordEntity>
    ): VocabIndex {
        val arMap = HashMap<String, Int>(1600)
        val arDisplay = HashMap<String, String>(1600)
        val enMap = HashMap<String, Int>(700)

        val gluedTypoBlacklist = setOf("مااريد")

        fun putAr(rawWord: String, weight: Int) {
            val clean = rawWord.trim()
            if (clean.length < 2 || clean.contains(' ')) return
            val norm = ArabicNormalizer.normalize(clean)
            if (norm.length < 2 || norm in gluedTypoBlacklist) return
            val existing = arMap[norm]
            if (existing == null || weight > existing) {
                arMap[norm] = weight
                arDisplay[norm] = clean
            }
        }

        fun putEn(rawWord: String, weight: Int) {
            val clean = rawWord.trim().lowercase()
            if (clean.isEmpty() || clean.contains(' ')) return
            if (clean.length == 1 && clean != "i" && clean != "a") return
            if (!clean.all { it in 'a'..'z' }) return
            val existing = enMap[clean]
            if (existing == null || weight > existing) {
                enMap[clean] = weight
            }
        }

        fun ingestTokenizedPhrase(phrase: String, weight: Int) {
            val parts = phrase.trim().split(' ')
            for (part in parts) {
                val clean = part.trim('،', '؟', '.', '!', ':', '"', '\'', '(', ')')
                if (clean.isEmpty()) continue
                if (clean.any { it in '\u0600'..'\u06FF' }) {
                    putAr(clean, weight)
                } else {
                    putEn(clean, weight)
                }
            }
        }

        extraArabicEverydayWords.forEach { (w, freq) -> putAr(w, freq) }
        BaseLexicon.arabicWords.forEach { (w, freq) -> putAr(w, freq) }
        BaseLexicon.arabicBigrams.forEach { (head, tails) ->
            ingestTokenizedPhrase(head, 920)
            tails.forEach { ingestTokenizedPhrase(it, 900) }
        }
        DialectSynonymCatalog.allConcepts.forEach { c ->
            c.msa.forEach { ingestTokenizedPhrase(it, 925) }
            c.iraqi.forEach { ingestTokenizedPhrase(it, 920) }
            c.dialects.forEach { ingestTokenizedPhrase(it, 895) }
            c.western.forEach { ingestTokenizedPhrase(it, 890) }
            c.similar.forEach { ingestTokenizedPhrase(it, 885) }
            ingestTokenizedPhrase(c.english, 910)
            c.englishSimilar.forEach { ingestTokenizedPhrase(it, 895) }
        }
        OfflineBilingualDictionary.allArabicLexiconWords().forEach { putAr(it, 910) }

        extraEnglishEverydayWords.forEach { (w, freq) -> putEn(w, freq) }
        BaseLexicon.englishWords.forEach { (w, freq) -> putEn(w, freq) }
        BaseLexicon.englishBigrams.forEach { (head, tails) ->
            ingestTokenizedPhrase(head, 920)
            tails.forEach { ingestTokenizedPhrase(it, 900) }
        }
        OfflineBilingualDictionary.allEnglishLexiconWords().forEach { putEn(it, 905) }

        iraqiWords.forEach { iw ->
            ingestTokenizedPhrase(iw.word, 950 + (iw.frequency / 20))
        }
        personalWords.forEach { pw ->
            ingestTokenizedPhrase(pw.word, 1150)
        }
        learnedWords.forEach { lw ->
            val bonus = (lw.frequency * 20).coerceAtMost(250)
            if (lw.language == "ar") putAr(lw.word, 1080 + bonus)
            else putEn(lw.word, 1080 + bonus)
        }

        val topAr = arMap.entries
            .asSequence()
            .filter { it.key.length >= 3 && it.value >= 890 }
            .sortedByDescending { it.value }
            .take(450)
            .map { (arDisplay[it.key] ?: it.key) to it.value }
            .toList()

        val topEn = enMap.entries
            .asSequence()
            .filter { it.key.length >= 3 && it.value >= 890 }
            .sortedByDescending { it.value }
            .take(400)
            .map { it.key to it.value }
            .toList()

        return VocabIndex(
            arWords = arMap,
            arExactDisplay = arDisplay,
            enWords = enMap,
            topArWords = topAr,
            topEnWords = topEn
        )
    }

    /**
     * Returns spaced sentence suggestions if [rawInput] looks like multiple words glued
     * together without spaces. Returns emptyList() if [rawInput] is already a single valid
     * word or too short to segment reliably.
     */
    fun segment(
        rawInput: String,
        isArabic: Boolean,
        index: VocabIndex = baseIndex,
        userBigrams: Map<String, List<String>> = emptyMap(),
        hiddenNormalized: Set<String> = emptySet(),
        maxSuggestions: Int = 2
    ): List<SegmentedResult> {
        val trimmed = rawInput.trim()
        if (trimmed.contains(' ') || trimmed.contains('\n')) return emptyList()

        return if (isArabic) {
            segmentArabic(
                raw = trimmed,
                index = index,
                userBigrams = userBigrams,
                hiddenNormalized = hiddenNormalized,
                maxSuggestions = maxSuggestions
            )
        } else {
            segmentEnglish(
                raw = trimmed,
                index = index,
                userBigrams = userBigrams,
                hiddenNormalized = hiddenNormalized,
                maxSuggestions = maxSuggestions
            )
        }
    }

    private fun segmentArabic(
        raw: String,
        index: VocabIndex,
        userBigrams: Map<String, List<String>>,
        hiddenNormalized: Set<String>,
        maxSuggestions: Int
    ): List<SegmentedResult> {
        if (raw.length < 4 || raw.length > 48) return emptyList()
        if (!raw.all { it in '\u0600'..'\u06FF' }) return emptyList()

        val norm = ArabicNormalizer.normalize(raw)
        if (norm.length < 4) return emptyList()

        // If the entire token is ALREADY a valid single Arabic word (direct or standard ال/لل/بال noun), never split it
        if (isSingleValidArabicWord(norm, index)) {
            return emptyList()
        }

        val out = ArrayList<SegmentedResult>(maxSuggestions)
        val seen = HashSet<String>()

        fun addCandidate(tokens: List<String>, isPartialTail: Boolean) {
            if (tokens.size < 2 || out.size >= maxSuggestions) return
            val phrase = tokens.joinToString(" ")
            val normPhrase = ArabicNormalizer.normalize(phrase)
            if (hiddenNormalized.contains(normPhrase)) return
            if (seen.add(normPhrase)) {
                out.add(SegmentedResult(phrase, tokens, isPartialTail))
            }
        }

        // 1. Exact full segmentation via DP
        val dp = runArabicDp(norm, index, userBigrams)
        val fullState = dp[norm.length]
        if (fullState != null && fullState.wordCount >= 2) {
            val spans = reconstructSpans(dp, norm.length)
            val tokens = spans.map { (s, e) -> raw.substring(s, e) }
            addCandidate(tokens, isPartialTail = false)
        }

        // 2. Partial tail completion when user hasn't finished typing the last word yet
        //    (e.g., "هسهاروحللمستش" -> "هسه اروح للمستشفى", "صباحالخ" -> "صباح الخير")
        if (out.isEmpty() && norm.length >= 5) {
            var bestScore = Int.MIN_VALUE
            var bestTokens: List<String>? = null

            for (cut in 2..(norm.length - 2)) {
                val prefixState = dp[cut] ?: continue
                val tailNorm = norm.substring(cut)
                if (tailNorm.length < 2) continue

                val completedTail = findBestArabicTailCompletion(
                    tailNorm = tailNorm,
                    prevTokenNorm = prefixState.tokenNorm,
                    index = index,
                    userBigrams = userBigrams
                ) ?: continue

                val candidateScore = prefixState.score + completedTail.second
                if (candidateScore > bestScore) {
                    bestScore = candidateScore
                    val prefixSpans = reconstructSpans(dp, cut)
                    val prefixTokens = prefixSpans.map { (s, e) -> raw.substring(s, e) }
                    bestTokens = prefixTokens + completedTail.first
                }
            }
            if (bestTokens != null) {
                addCandidate(bestTokens, isPartialTail = true)
            }
        }

        return out
    }

    private fun runArabicDp(
        norm: String,
        index: VocabIndex,
        userBigrams: Map<String, List<String>>
    ): Array<DpState?> {
        val n = norm.length
        val dp = arrayOfNulls<DpState>(n + 1)
        dp[0] = DpState(score = 0, prevIndex = -1, tokenNorm = "", wordCount = 0)

        for (end in 2..n) {
            val minStart = maxOf(0, end - 16)
            for (start in minStart..(end - 2)) {
                val prev = dp[start] ?: continue
                val sub = norm.substring(start, end)
                val match = matchArabicToken(sub, index) ?: continue

                // Avoid tiny noisy 2-char splits unless they have solid lexical/bigram support
                val twoCharPenalty = if (sub.length == 2 && prev.wordCount > 0 && !isBigramPair(prev.tokenNorm, sub, isArabic = true, userBigrams = userBigrams)) {
                    140
                } else {
                    0
                }

                val bigramBonus = if (prev.tokenNorm.isNotEmpty() && isBigramPair(prev.tokenNorm, sub, isArabic = true, userBigrams = userBigrams)) {
                    460
                } else {
                    0
                }

                // Linear length term (sub.length * 220) keeps total length reward constant across splits,
                // while -1600 per word exceeds max word weight so fewer cohesive words always win!
                val tokenScore = (sub.length * 220) + match.weight - match.cliticPenalty - twoCharPenalty + bigramBonus - 1600
                val totalScore = prev.score + tokenScore
                val cur = dp[end]
                if (cur == null || totalScore > cur.score) {
                    dp[end] = DpState(
                        score = totalScore,
                        prevIndex = start,
                        tokenNorm = sub,
                        wordCount = prev.wordCount + 1
                    )
                }
            }
        }
        return dp
    }

    private fun matchArabicToken(sub: String, index: VocabIndex): WordMatch? {
        index.arWords[sub]?.let { w ->
            return WordMatch(weight = w, isClitic = false, cliticPenalty = 0)
        }

        val len = sub.length
        if (len >= 5) {
            if (sub.startsWith("لل")) {
                val stem = sub.substring(2)
                if (stem.length >= 3) {
                    index.arWords[stem]?.let { w ->
                        return WordMatch(weight = w, isClitic = true, cliticPenalty = 35)
                    }
                }
            }
            if (sub.startsWith("بال") || sub.startsWith("وال") || sub.startsWith("فال") || sub.startsWith("كال")) {
                val stem = sub.substring(3)
                if (stem.length >= 3) {
                    index.arWords[stem]?.let { w ->
                        return WordMatch(weight = w, isClitic = true, cliticPenalty = 35)
                    }
                }
            }
            if (sub.startsWith("ال")) {
                val stem = sub.substring(2)
                if (stem.length >= 3) {
                    index.arWords[stem]?.let { w ->
                        return WordMatch(weight = w, isClitic = true, cliticPenalty = 25)
                    }
                }
            }
        }

        if (len >= 6 && (sub.startsWith("ولل") || sub.startsWith("وبال"))) {
            val stemOffset = if (sub.startsWith("ولل")) 3 else 4
            val stem = sub.substring(stemOffset)
            if (stem.length >= 3) {
                index.arWords[stem]?.let { w ->
                    return WordMatch(weight = w, isClitic = true, cliticPenalty = 65)
                }
            }
        }

        if (len >= 3 && sub.startsWith("و")) {
            val stem = sub.substring(1)
            if (stem.length >= 2 && !stem.startsWith("و")) {
                index.arWords[stem]?.let { w ->
                    return WordMatch(weight = w, isClitic = true, cliticPenalty = 230)
                }
            }
        }

        if (len >= 4 && (sub.startsWith("ب") || sub.startsWith("ف") || sub.startsWith("ل"))) {
            val stem = sub.substring(1)
            if (stem.length >= 3) {
                index.arWords[stem]?.let { w ->
                    return WordMatch(weight = w, isClitic = true, cliticPenalty = 190)
                }
            }
        }

        return null
    }

    private fun isSingleValidArabicWord(norm: String, index: VocabIndex): Boolean {
        if (index.arWords.containsKey(norm)) return true
        if (norm.length >= 5) {
            if (norm.startsWith("ال") || norm.startsWith("لل")) {
                val stem = norm.substring(2)
                if (stem.length >= 3 && index.arWords.containsKey(stem)) return true
            }
            if (norm.startsWith("بال") || norm.startsWith("وال") || norm.startsWith("فال") || norm.startsWith("كال")) {
                val stem = norm.substring(3)
                if (stem.length >= 3 && index.arWords.containsKey(stem)) return true
            }
        }
        return false
    }

    private fun findBestArabicTailCompletion(
        tailNorm: String,
        prevTokenNorm: String,
        index: VocabIndex,
        userBigrams: Map<String, List<String>>
    ): Pair<String, Int>? {
        // Handle clitic-prefixed partial tails like "للمستش" -> "لل" + "مستشفى" -> "للمستشفى"
        val cliticPrefixes = listOf("لل", "بال", "وال", "ال")
        for (prefix in cliticPrefixes) {
            if (tailNorm.startsWith(prefix) && tailNorm.length >= prefix.length + 3) {
                val stemPrefix = tailNorm.substring(prefix.length)
                val hit = index.topArWords.firstOrNull { (word, _) ->
                    val wn = ArabicNormalizer.normalize(word)
                    !wn.startsWith("ال") && wn.length > stemPrefix.length && wn.startsWith(stemPrefix)
                }
                if (hit != null) {
                    val completed = prefix + hit.first.trim()
                    val score = hit.second + 200
                    return completed to score
                }
            }
        }

        if (tailNorm.length < 3) return null
        val directHit = index.topArWords
            .asSequence()
            .filter { (word, _) ->
                val wn = ArabicNormalizer.normalize(word)
                wn.length > tailNorm.length && wn.startsWith(tailNorm)
            }
            .maxByOrNull { (word, weight) ->
                val wn = ArabicNormalizer.normalize(word)
                val bigram = if (isBigramPair(prevTokenNorm, wn, isArabic = true, userBigrams = userBigrams)) 400 else 0
                weight + bigram
            } ?: return null

        return directHit.first to (directHit.second + 150)
    }

    private fun segmentEnglish(
        raw: String,
        index: VocabIndex,
        userBigrams: Map<String, List<String>>,
        hiddenNormalized: Set<String>,
        maxSuggestions: Int
    ): List<SegmentedResult> {
        val lower = raw.lowercase()
        if (lower.length < 3 || lower.length > 48) return emptyList()
        if (!lower.all { it in 'a'..'z' }) return emptyList()

        // Already a known valid single English word -> never split
        if (index.enWords.containsKey(lower)) return emptyList()
        if (lower.endsWith("s") && lower.length > 3 && index.enWords.containsKey(lower.dropLast(1))) return emptyList()
        if (lower.endsWith("ing") && lower.length > 5 && index.enWords.containsKey(lower.dropLast(3))) return emptyList()
        if (lower.endsWith("ed") && lower.length > 4 && index.enWords.containsKey(lower.dropLast(2))) return emptyList()

        val n = lower.length
        val dp = arrayOfNulls<DpState>(n + 1)
        dp[0] = DpState(score = 0, prevIndex = -1, tokenNorm = "", wordCount = 0)

        for (end in 1..n) {
            val minStart = maxOf(0, end - 16)
            for (start in minStart until end) {
                val prev = dp[start] ?: continue
                val sub = lower.substring(start, end)
                if (sub.length == 1 && sub != "i" && sub != "a") continue

                val weight = index.enWords[sub] ?: continue
                val bigramBonus = if (prev.tokenNorm.isNotEmpty() && isBigramPair(prev.tokenNorm, sub, isArabic = false, userBigrams = userBigrams)) {
                    460
                } else {
                    0
                }
                val tokenScore = (sub.length * 220) + weight + bigramBonus - 1600
                val totalScore = prev.score + tokenScore
                val cur = dp[end]
                if (cur == null || totalScore > cur.score) {
                    dp[end] = DpState(
                        score = totalScore,
                        prevIndex = start,
                        tokenNorm = sub,
                        wordCount = prev.wordCount + 1
                    )
                }
            }
        }

        val fullState = dp[n]
        if (fullState == null || fullState.wordCount < 2) return emptyList()
        val spans = reconstructSpans(dp, n)
        val tokens = spans.map { (s, e) ->
            val slice = lower.substring(s, e)
            if (slice == "i") "I" else slice
        }
        val phrase = tokens.joinToString(" ")
        if (hiddenNormalized.contains(phrase.lowercase())) return emptyList()
        return listOf(SegmentedResult(phrase, tokens, isPartialTailCompletion = false)).take(maxSuggestions)
    }

    private fun reconstructSpans(dp: Array<DpState?>, endIndex: Int): List<Pair<Int, Int>> {
        val spans = ArrayList<Pair<Int, Int>>()
        var curIdx = endIndex
        while (curIdx > 0) {
            val st = dp[curIdx] ?: break
            spans.add(st.prevIndex to curIdx)
            curIdx = st.prevIndex
        }
        spans.reverse()
        return spans
    }

    private fun isBigramPair(
        prevNorm: String,
        curNorm: String,
        isArabic: Boolean,
        userBigrams: Map<String, List<String>>
    ): Boolean {
        if (prevNorm.isEmpty() || curNorm.isEmpty()) return false
        if (userBigrams[prevNorm]?.any { ArabicNormalizer.normalize(it) == curNorm } == true) return true
        val table = if (isArabic) BaseLexicon.arabicBigrams else BaseLexicon.englishBigrams
        val direct = table[prevNorm]
        if (direct != null && direct.any { ArabicNormalizer.normalize(it.substringBefore(' ')) == curNorm }) {
            return true
        }
        return false
    }

    /**
     * Converts a spaced colloquial Arabic sentence (e.g., "هسه اروح للمستشفى")
     * into a cleaner MSA phrasing when colloquial tokens are present.
     */
    fun toMsaSpacedCandidate(spacedArabic: String): String? {
        val tokens = spacedArabic.trim().split(' ').filter { it.isNotEmpty() }
        if (tokens.size < 2) return null
        var changed = false
        val mapped = tokens.map { tok ->
            val norm = ArabicNormalizer.normalize(tok)
            when (norm) {
                "هسه", "هسة" -> { changed = true; "الآن" }
                "اروح" -> { changed = true; "أذهب" }
                "تروح" -> { changed = true; "تذهب" }
                "يروح" -> { changed = true; "يذهب" }
                "نروح" -> { changed = true; "نذهب" }
                "رحت" -> { changed = true; "ذهبت" }
                "اجي" -> { changed = true; "آتي" }
                "يجي" -> { changed = true; "يأتي" }
                "نجي" -> { changed = true; "نأتي" }
                "اكلك" -> { changed = true; "أقول لك" }
                "احجي" -> { changed = true; "أتكلم" }
                "صبلي" -> { changed = true; "اسكب لي" }
                "انجب" -> { changed = true; "اصمت" }
                "نخابرك" -> { changed = true; "نتصل بك" }
                "اخابرك" -> { changed = true; "أتصل بك" }
                "اخابر" -> { changed = true; "أتصل" }
                "ماريد" -> { changed = true; "لا أريد" }
                "ماكو" -> { changed = true; "لا يوجد" }
                "اكو" -> { changed = true; "يوجد" }
                "شنو" -> { changed = true; "ماذا" }
                "ليش" -> { changed = true; "لماذا" }
                "وين" -> { changed = true; "أين" }
                "وينك" -> { changed = true; "أين أنت" }
                "شوكت" -> { changed = true; "متى" }
                "باجر" -> { changed = true; "غداً" }
                "بعدين" -> { changed = true; "لاحقاً" }
                "شلونك" -> { changed = true; "كيف حالك" }
                "شلون" -> { changed = true; "كيف" }
                "شخبارك" -> { changed = true; "ما أخبارك" }
                "زين", "خوش" -> { changed = true; "جيد" }
                "ماشي" -> { changed = true; "حسناً" }
                "كلش" -> { changed = true; "جداً" }
                "هواية" -> { changed = true; "كثيراً" }
                "شوية" -> { changed = true; "قليلاً" }
                "دزلي" -> { changed = true; "أرسل لي" }
                "دزيتلك" -> { changed = true; "أرسلت لك" }
                "جيبلي" -> { changed = true; "أحضر لي" }
                "شوف" -> { changed = true; "انظر" }
                "انت", "انتي" -> { changed = true; "أنت" }
                "انا", "اني" -> { changed = true; "أنا" }
                "اريد" -> { changed = true; "أريد" }
                "اشوفك" -> { changed = true; "أراك" }
                "تساعدني" -> { changed = true; "تساعدني" }
                else -> {
                    val conceptMsa = DialectSynonymCatalog.findConcepts(tok)
                        .firstOrNull { !it.iraqi.any { iq -> ArabicNormalizer.normalize(iq) == norm } }
                    if (tok.startsWith("لل") && tok.length >= 5) {
                        changed = true
                        "إلى ال" + tok.substring(2)
                    } else if (tok.startsWith("بال") && tok.length >= 5) {
                        changed = true
                        "في ال" + tok.substring(3)
                    } else if (conceptMsa != null && conceptMsa.msa.isNotEmpty() && !conceptMsa.msa.first().contains(' ')) {
                        val candidate = conceptMsa.msa.first()
                        if (ArabicNormalizer.normalize(candidate) != norm) {
                            changed = true
                            candidate
                        } else tok
                    } else {
                        tok
                    }
                }
            }
        }
        if (!changed) return null
        return mapped.joinToString(" ")
    }
}
