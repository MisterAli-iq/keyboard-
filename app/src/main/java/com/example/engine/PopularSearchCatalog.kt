package com.example.engine

import com.example.data.preferences.KeyboardLanguage
import com.example.data.repository.ArabicNormalizer

/**
 * Google-Search-style popular, trending, and high-utility everyday phrase completion catalog
 * for Arabic (Iraq & Arab world), Iraqi dialect, and English.
 *
 * Powers:
 * 1. Instant multi-word phrase completions while typing a word (e.g., "رحمة" -> "رحمة رياض", "رحمة الله", "رحمة والديك").
 * 2. Exact next-word / next-phrase continuations after a Space (e.g., "رحمة " -> "رياض", "الله", "والديك").
 * 3. A comprehensive set of known valid real-world words & proper names so Auto-Correct NEVER corrupts valid words.
 */
object PopularSearchCatalog {

    // 1-word trigger (normalized) -> ordered Google-Search-style popular continuations
    private val arabicPopularContinuations: Map<String, List<String>> = linkedMapOf(
        // Famous Iraqi & Arab names, singers, artists & cultural searches
        "رحمه" to listOf("رياض", "الله", "والديك", "الله عليه", "وبركاته"),
        "كاظم" to listOf("الساهر", "الساهر اغاني", "مدلول"),
        "سيف" to listOf("نبيل", "عامر", "الدين"),
        "محمود" to listOf("التركي", "الغياث", "درويش"),
        "حسام" to listOf("الرسام", "الماجد", "حبيب"),
        "حاتم" to listOf("العراقي", "الطائي"),
        "ماجد" to listOf("المهندس", "لعبة"),
        "اصيل" to listOf("هميم", "أبو بكر"),
        "نور" to listOf("الزين", "الدين", "الله", "عيني", "العين"),
        "علي" to listOf("جاسم", "صابر", "نجم", "الوردي", "بن أبي طالب"),
        "محمد" to listOf("السالم", "عبده", "رمضان", "صلاح", "رسول الله"),
        "احمد" to listOf("المصلاوي", "ستار", "البشير", "مكي", "شوقي"),
        "مصطفى" to listOf("الربيعي", "العبدالله", "حسني", "محمود"),
        "حسين" to listOf("الجسمي", "غزال", "الديگ"),
        "عمرو" to listOf("دياب", "خالد"),
        "تامر" to listOf("حسني", "عاشور"),
        "شيرين" to listOf("عبدالوهاب"),
        "نانسي" to listOf("عجرم"),
        "ام" to listOf("كلثوم", "البنين", "الخير"),
        "عبد" to listOf("الله", "الرحمن", "الكريم", "الحليم حافظ", "المجيد عبدالله"),
        "ابو" to listOf("علاوي", "علي", "حسين", "كرار", "تراب", "بكر"),
        "ياسر" to listOf("عبدالوهاب", "القحطاني", "الدوسري"),
        "نصرت" to listOf("البدر"),
        "اوراس" to listOf("ستار"),
        "اسراء" to listOf("الاصيل"),
        "شذى" to listOf("حسون"),
        "سلطان" to listOf("العماني"),
        "باسم" to listOf("الكربلائي", "يوسف"),
        "مرتضى" to listOf("حرب", "العبودي"),
        "كرار" to listOf("السعيدي", "نجم"),
        "عادل" to listOf("امام", "ابراهيم"),

        // Iraq & Arab world everyday trending search queries (prices, weather, news, sports, education)
        "سعر" to listOf("الدولار اليوم", "الذهب اليوم", "الصرف", "الدولار في بغداد", "الايفون"),
        "اسعار" to listOf("الدولار اليوم", "الذهب اليوم", "السيارات", "الموبايلات"),
        "الدولار" to listOf("اليوم", "في بغداد", "في العراق", "مقابل الدينار"),
        "الذهب" to listOf("اليوم", "عيار 21", "في العراق"),
        "طقس" to listOf("بغداد اليوم", "العراق", "اليوم", "غداً", "البصرة"),
        "الطقس" to listOf("اليوم", "في بغداد", "في العراق", "غداً"),
        "اخبار" to listOf("العراق اليوم", "بغداد", "اليوم", "الرياضة", "العالم"),
        "نتائج" to listOf("السادس اعدادي", "الثالث متوسط", "الامتحانات", "القبول المركزي", "المباريات"),
        "جدول" to listOf("الامتحانات", "المباريات اليوم", "الدوري العراقي", "رمضان"),
        "مباراه" to listOf("اليوم", "العراق", "ريال مدريد", "برشلونة", "بث مباشر"),
        "مباريات" to listOf("اليوم", "دوري ابطال اوروبا", "الدوري الاسباني", "الدوري الانجليزي"),
        "بث" to listOf("مباشر", "مباشر مباراة اليوم"),
        "ريال" to listOf("مدريد", "مدريد اليوم", "مدريد وبرشلونة"),
        "برشلونه" to listOf("اليوم", "وريال مدريد", "بث مباشر"),
        "دوري" to listOf("ابطال اوروبا", "نجوم العراق", "روشن السعودي", "الانجليزي"),
        "كاس" to listOf("العالم", "آسيا", "الخليج", "العراق", "السوبر"),
        "منتخب" to listOf("العراق", "الوطني", "العراقي اليوم"),
        "كره" to listOf("القدم", "السلة", "الطائرة"),
        "بغداد" to listOf("اليوم", "الجديدة", "الحبيبة", "الكرخ", "الرصافة"),
        "العراق" to listOf("اليوم", "وبغداد", "العظيم", "مباشر"),
        "عراق" to listOf("الخير", "الحبيب", "اليوم"),
        "البصره" to listOf("اليوم", "الفيحاء", "العراق"),
        "اربيل" to listOf("اليوم", "كردستان", "السياحة"),
        "جامعه" to listOf("بغداد", "البصرة", "الموصل", "التكنولوجية", "المستنصرية", "الكوفة"),
        "وزاره" to listOf("التربية", "التعليم العالي", "الصحة", "الداخلية", "المالية", "العمل"),
        "مجلس" to listOf("الوزراء", "النواب", "الخدمة الاتحادي"),
        "الذكاء" to listOf("الاصطناعي", "العاطفي"),
        "وسائل" to listOf("التواصل الاجتماعي", "النقل"),
        "ترجمه" to listOf("جوجل", "عربي انجليزي", "انجليزي عربي", "فورية"),
        "محرك" to listOf("بحث جوجل", "البحث", "السيارة"),
        "شريط" to listOf("البحث", "المهام", "الادوات"),
        "تدقيق" to listOf("املائي", "لغوي", "الحسابات"),
        "تصحيح" to listOf("املائي", "تلقائي", "الكلمات", "الاخطاء"),
        "اقتراحات" to listOf("الكلمات", "ذكية", "جديدة", "مفيدة"),
        "طريقه" to listOf("عمل", "تحضير", "تفعيل", "تشغيل", "تحديث", "حذف"),
        "كيفيه" to listOf("عمل", "تفعيل", "تحميل", "انشاء", "حذف"),
        "تحميل" to listOf("فيديو", "تطبيق", "لعبة", "واتساب", "تحديث"),
        "تنزيل" to listOf("فيديو", "تطبيق", "لعبة", "صور", "موسيقى"),
        "تطبيق" to listOf("واتساب", "تيليجرام", "انستغرام", "يوتيوب", "تيك توك"),
        "مسلسل" to listOf("رمضان", "عراقي جديد", "تركي", "كوميدي"),
        "فيلم" to listOf("جديد", "اكشن", "كوميدي", "عربي", "مترجم"),
        "اغنيه" to listOf("رحمة رياض", "كاظم الساهر", "سيف نبيل", "محمود التركي", "جديدة"),
        "اغاني" to listOf("عراقية", "رحمة رياض", "كاظم الساهر", "حزينة", "جديدة"),
        "افضل" to listOf("تطبيق", "مطعم", "فيلم", "جهاز", "طريقة", "سعر"),
        "اوقات" to listOf("الصلاة اليوم", "الصلاة في بغداد", "العمل"),
        "مواقيت" to listOf("الصلاة اليوم", "الصلاة في بغداد"),

        // High-frequency everyday Arabic MSA & Iraqi conversational completions
        "السلام" to listOf("عليكم", "عليكم ورحمة الله", "عليكم ورحمة الله وبركاته"),
        "وعليكم" to listOf("السلام", "السلام ورحمة الله", "السلام ورحمة الله وبركاته"),
        "صباح" to listOf("الخير", "النور", "الورد", "العافية", "الخير يا غالي"),
        "مساء" to listOf("الخير", "النور", "الورد", "السعادة", "العافية"),
        "الحمد" to listOf("لله", "لله رب العالمين", "لله على كل حال", "لله على السلامة"),
        "سبحان" to listOf("الله", "الله وبحمده", "الله العظيم"),
        "استغفر" to listOf("الله", "الله العظيم", "الله واتوب اليه"),
        "ما" to listOf("شاء الله", "اكدر", "اعرف", "عندي", "كو شي", "يصير"),
        "ان" to listOf("شاء الله", "شاء الله خير", "الله مع الصابرين"),
        "الله" to listOf("يحفظك", "يبارك بيك", "يسلمك", "يرحمه", "يعطيك العافية", "اكبر", "كريم"),
        "يا" to listOf("رب", "الله", "حبيبي", "غالي", "اخوي", "عيني", "هلا", "عمري"),
        "يعطيك" to listOf("العافية", "الف عافية", "الصحة"),
        "الله يعطيك" to listOf("العافية", "الف عافية"),
        "عاشت" to listOf("ايدك", "ايديك", "الايادي", "ايدج"),
        "تسلم" to listOf("ايدك", "يا غالي", "حبيبي", "ربي يحفظك"),
        "يسلمو" to listOf("ايديك", "يا غالي", "حبيبي", "ما قصرت"),
        "كل" to listOf("عام وانت بخير", "عام وانتم بخير", "الخير", "شي تمام", "واحد"),
        "عيد" to listOf("ميلاد سعيد", "مبارك", "سعيد", "الفطر", "الاضحى"),
        "رمضان" to listOf("كريم", "مبارك"),
        "جمعه" to listOf("مباركة", "طيبة"),
        "تصبح" to listOf("على خير", "على الف خير"),
        "تصبحون" to listOf("على خير", "على الف خير"),
        "الف" to listOf("مبروك", "سلامة", "شكر", "رحمة", "عافية"),
        "مبروك" to listOf("النجاح", "التخرج", "عليك", "يا بطل", "تستاهل"),
        "شكرا" to listOf("جزيلاً", "لك", "حبيبي", "يا غالي", "على كل شي"),
        "مشكور" to listOf("يا غالي", "حبيبي", "ما قصرت", "ربي يحفظك"),
        "عفوا" to listOf("يا غالي", "تدلل", "بالخدمة", "حبيبي"),
        "شلونك" to listOf("حبيبي", "اخوي", "شخبارك", "اليوم", "ان شاء الله بخير"),
        "شلونكم" to listOf("شخباركم", "ان شاء الله بخير", "اليوم"),
        "شخبارك" to listOf("حبيبي", "يا غالي", "شكو ماكو", "اليوم"),
        "شكو" to listOf("ماكو", "جديد", "صار", "بالدنيا"),
        "هلا" to listOf("والله", "حبيبي", "بيك", "ويا مرحبا", "يا غالي"),
        "هلو" to listOf("حبيبي", "شلونك", "شخبارك", "عيني"),
        "مرحبا" to listOf("بيك", "كيف حالك", "شلونك", "يا غالي"),
        "اهلا" to listOf("وسهلا", "بيك", "ومرحبا"),
        "هسه" to listOf("اجي", "ادزلك", "اشوف", "وصلت", "رايح", "خلصت"),
        "اريد" to listOf("اروح", "اشوف", "اعرف", "اسأل", "اطلب", "مساعدة"),
        "اكلك" to listOf("شي", "حبيبي", "اخوي", "صدك", "وين صرت"),
        "ممكن" to listOf("سؤال", "مساعدة", "اعرف", "ترسل", "تتصل"),
        "وين" to listOf("انت", "رايح", "صرت", "مكانك", "الرابط"),
        "يمته" to listOf("تجي", "نلتقي", "توصل", "الموعد", "الدوام"),
        "شكد" to listOf("السعر", "الوقت", "باقي", "يكلف"),
        "شبيك" to listOf("حبيبي", "ضايج", "تعبان", "ليش"),
        "ليش" to listOf("هيج", "ما ترد", "زعلان", "تأخرت"),
        "كيف" to listOf("حالك", "الحال", "يمكنني", "اسوي", "العمل"),
        "متى" to listOf("الموعد", "الامتحان", "المباراة", "تصل", "نلتقي"),
        "ماذا" to listOf("تريد", "حدث", "تفعل", "تقول"),
        "هل" to listOf("يمكنني", "انت بخير", "تعرف", "تستطيع"),
        "انا" to listOf("بخير", "في الطريق", "جاي", "موافق", "جاهز"),
        "اني" to listOf("زين", "بالطريق", "جاي", "موجود", "تعبان"),
        "انت" to listOf("وين", "بخير", "شلونك", "غالي", "تستاهل"),
        "على" to listOf("راسي", "عيني", "خير", "طول", "كل حال", "سبيل المثال"),
        "في" to listOf("بغداد", "العراق", "البيت", "الوقت الحالي", "امان الله"),
        "من" to listOf("فضلك", "جديد", "زمان", "كل قلبي", "بغداد", "العراق"),
        "بعد" to listOf("شوية", "قليل", "الظهر", "العصر", "ما", "عمري"),
        "قبل" to listOf("شوية", "قليل", "ما", "النوم"),
        "احبك" to listOf("كلش", "هواية", "يا قلبي", "يا عمري", "موت"),
        "مشتاق" to listOf("لك", "اشوفك", "الك هواية", "للجميع"),
        "مشتاقلك" to listOf("هواية", "كلش", "يا غالي", "حبيبي"),
        "فدوه" to listOf("لقلبك", "لعينك", "الكم", "اروحلك"),
        "على راسي" to listOf("يا غالي", "حبيبي", "تدلل"),
        "تعبان" to listOf("كلش", "اليوم", "من الشغل", "اريد انام"),
        "ضايج" to listOf("كلش", "اليوم", "هواية"),
        "جوعان" to listOf("كلش", "اريد اكل", "شنو ناكل"),
        "تمام" to listOf("الحمد لله", "حبيبي", "اتفقنا", "ماكو مشكلة"),
        "ماشي" to listOf("الحال", "حبيبي", "اتفقنا", "تمام"),
        "بالتوفيق" to listOf("ان شاء الله", "حبيبي", "يا رب", "للجميع"),
        "مع" to listOf("السلامة", "الشكر", "التحية", "بعض")
    )

    // 2-word context triggers (normalized) -> next continuation
    private val arabicTwoWordContinuations: Map<String, List<String>> = linkedMapOf(
        "السلام عليكم" to listOf("ورحمة الله", "ورحمة الله وبركاته", "شلونك", "اخوي"),
        "وعليكم السلام" to listOf("ورحمة الله", "ورحمة الله وبركاته", "اهلاً"),
        "صباح الخير" to listOf("يا غالي", "للجميع", "حبيبي", "شلونك"),
        "مساء الخير" to listOf("يا غالي", "للجميع", "حبيبي", "شلونك"),
        "كل عام" to listOf("وانت بخير", "وانتم بخير", "وانت بالف خير"),
        "عيد ميلاد" to listOf("سعيد", "سعيد يا غالي"),
        "ان شاء" to listOf("الله", "الله خير", "الله قريباً"),
        "ما شاء" to listOf("الله", "الله تبارك الرحمن"),
        "الحمد لله" to listOf("رب العالمين", "على كل حال", "على السلامة", "بخير"),
        "رحمه الله" to listOf("عليه", "عليها", "عليهم", "واسكنه فسيح جناته"),
        "الف مبروك" to listOf("النجاح", "التخرج", "عليك", "يا بطل"),
        "سعر الدولار" to listOf("اليوم", "في بغداد", "في العراق", "مقابل الدينار"),
        "سعر الذهب" to listOf("اليوم", "في العراق", "عيار 21"),
        "مباراه اليوم" to listOf("بث مباشر", "العراق", "ريال مدريد"),
        "طريقه عمل" to listOf("الكيك", "البيتزا", "القهوة", "الدولمة"),
        "يعطيك الف" to listOf("عافية"),
        "تصبح على" to listOf("خير", "الف خير"),
        "في امان" to listOf("الله"),
        "من كل" to listOf("قلبي")
    )

    // English Google-Search-style everyday & trending completions
    private val englishPopularContinuations: Map<String, List<String>> = linkedMapOf(
        "how" to listOf("are you", "to make", "much is", "to use", "was your day"),
        "what" to listOf("is", "are you doing", "time is it", "do you think", "happened"),
        "where" to listOf("are you", "is", "can i find"),
        "when" to listOf("are you", "will you", "is the meeting"),
        "thank" to listOf("you", "you so much", "you very much", "you for helping"),
        "thanks" to listOf("a lot", "so much", "for everything", "mate"),
        "good" to listOf("morning", "night", "evening", "luck", "job", "idea"),
        "happy" to listOf("birthday", "new year", "to help", "for you"),
        "artificial" to listOf("intelligence"),
        "machine" to listOf("learning"),
        "real" to listOf("madrid", "estate", "time"),
        "world" to listOf("cup", "news", "map"),
        "weather" to listOf("today", "forecast", "in baghdad", "tomorrow"),
        "news" to listOf("today", "update", "live"),
        "google" to listOf("translate", "search", "maps", "drive"),
        "see" to listOf("you soon", "you later", "you tomorrow"),
        "let" to listOf("me know", "me check", "us go"),
        "on" to listOf("my way", "time", "the way"),
        "no" to listOf("problem", "worries", "way"),
        "sounds" to listOf("good", "great", "perfect"),
        "take" to listOf("care", "your time", "a look"),
        "love" to listOf("you", "you so much", "this", "it"),
        "miss" to listOf("you", "you so much"),
        "please" to listOf("send", "let me know", "check", "wait"),
        "can" to listOf("you", "i", "we"),
        "could" to listOf("you please", "you send"),
        "looking" to listOf("forward to", "for"),
        "best" to listOf("regards", "wishes", "friend"),
        "congratulations" to listOf("on your success", "my friend")
    )

    private val englishTwoWordContinuations: Map<String, List<String>> = linkedMapOf(
        "how are" to listOf("you", "you doing", "things"),
        "thank you" to listOf("so much", "very much", "for your help"),
        "good morning" to listOf("everyone", "my friend", "have a great day"),
        "good night" to listOf("sweet dreams", "everyone"),
        "happy birthday" to listOf("to you", "my friend"),
        "see you" to listOf("soon", "later", "tomorrow"),
        "let me" to listOf("know", "check", "help"),
        "on my" to listOf("way"),
        "looking forward" to listOf("to seeing you", "to it")
    )

    // Additional common valid Arabic proper names & everyday words that MUST NEVER be wrongly auto-corrected
    private val extraValidArabicWords: List<String> = listOf(
        // Popular Arabic & Iraqi personal names
        "رحمة", "رياض", "علي", "حيدر", "مرتضى", "مصطفى", "عباس", "كرار", "سجاد", "حسين", "حسن",
        "جعفر", "مقتدى", "كاظم", "قاسم", "باسم", "جاسم", "عادل", "طارق", "ماجد", "وليد", "خالد",
        "يوسف", "ابراهيم", "إبراهيم", "اسماعيل", "إسماعيل", "أحمد", "احمد", "محمد", "محمود", "عمر",
        "عثمان", "سيف", "نور", "أصيل", "اصيل", "حسام", "حاتم", "ياسر", "ناصر", "منصور", "مسلم",
        "مهند", "أنس", "انس", "بشار", "عمار", "رامي", "سامي", "فادي", "هاني", "مازن", "يزن", "زياد",
        "زينب", "فاطمة", "مريم", "زهراء", "سارة", "آية", "اية", "دعاء", "هبة", "شهد", "رسل", "تبارك",
        "بنين", "حور", "ملاك", "روان", "ريماس", "ليلى", "سلمى", "ندى", "هدى", "سجى", "ضحى", "علا",
        "إسراء", "اسراء", "إيمان", "ايمان", "حنين", "يقين", "غدير", "كوثر", "نرجس", "أمل", "امل",
        "رغد", "رند", "داليا", "دانة", "لينا", "تالا", "جنى", "مايا", "شمس", "قمر", "نوران",
        // Iraqi cities & regions
        "بغداد", "البصرة", "بصرة", "الموصل", "موصل", "أربيل", "اربيل", "النجف", "نجف", "كربلاء",
        "السليمانية", "الأنبار", "الانبار", "الحلة", "بابل", "كركوك", "ديالى", "الكوت", "السماوة",
        "الناصرية", "العمارة", "الديوانية", "تكريت", "سامراء", "الفلوجة", "الرمادي", "دهوك", "الكرخ", "الرصافة",
        // Common everyday Arabic words (tech, writing, search, keyboard, daily verbs & adjectives)
        "نظام", "اقتراح", "اقتراحات", "تصحيح", "تدقيق", "إملائي", "املائي", "املاء", "إملاء",
        "صحيح", "صحيحة", "مضبوط", "مضبوطة", "تكملة", "جملة", "الجملة", "معنى", "شريط", "بحث",
        "جوجل", "كوكل", "غوغل", "محرك", "محركات", "كتابة", "الكتابة", "رائج", "رائجة", "متداول",
        "متداولة", "مفيد", "مفيدة", "مكان", "بقية", "تعديل", "تبديل", "إعدادات", "اعدادات",
        "كلمة", "كلمات", "حرف", "حروف", "ايموجي", "إيموجي", "ايموجيات", "تلقائي", "ذكي", "ذكية",
        "ذكاء", "يناسب", "يناسبها", "تناسب", "مناسب", "مناسبة", "اختيار", "استخدام", "إضافة", "اضافة",
        "إخفاء", "اخفاء", "منتصف", "بالمنتصف", "أرقام", "ارقام", "تحديث", "تفعيل", "تشغيل",
        "واتساب", "تيليجرام", "تليجرام", "انستغرام", "انستا", "يوتيوب", "فيسبوك", "تيك", "توك",
        "سناب", "ايفون", "آيفون", "سامسونج", "اندرويد", "أندرويد", "تطبيق", "تطبيقات", "برنامج",
        "برامج", "حاسوب", "لابتوب", "موبايل", "انترنت", "إنترنت", "شبكة", "رسالة", "رسائل",
        "صورة", "صور", "فيديو", "فيديوهات", "ملف", "ملفات", "رابط", "روابط", "موقع", "مواقع",
        "قائمة", "خيار", "خيارات", "ميزة", "ميزات", "مميزات", "سريع", "سريعة", "بسيط", "بسيطة",
        "دقيق", "دقيقة", "واضح", "واضحة", "سهل", "سهلة", "جميل", "جميلة", "جديد", "جديدة",
        "قديم", "قديمة", "كبير", "كبيرة", "صغير", "صغيرة", "طويل", "طويلة", "قصير", "قصيرة",
        "كثير", "كثيرة", "قليل", "قليلة", "أكثر", "اكثر", "أفضل", "افضل", "أحسن", "احسن",
        "يعني", "خاصة", "خاصتا", "حسنا", "حسناً", "مثلا", "مثلاً", "طبعا", "طبعاً", "فعلا", "فعلاً",
        "ابقيها", "اتركها", "خليها", "اضف", "أضف", "اكتب", "أكتب", "اكتبها", "تكتب", "يكتب", "نكتب"
    )

    // All normalized single words extracted from popular phrases + extraValidArabicWords (O(1) valid-word protection)
    val knownValidArabicWords: Set<String> by lazy {
        buildSet(1024) {
            extraValidArabicWords.forEach { w ->
                val norm = ArabicNormalizer.normalize(w)
                if (norm.length >= 2) add(norm)
            }
            arabicPopularContinuations.forEach { (trigger, list) ->
                trigger.split(' ').forEach { tok ->
                    val n = ArabicNormalizer.normalize(tok)
                    if (n.length >= 2) add(n)
                }
                list.forEach { phrase ->
                    phrase.split(' ').forEach { tok ->
                        val n = ArabicNormalizer.normalize(tok)
                        if (n.length >= 2) add(n)
                    }
                }
            }
            arabicTwoWordContinuations.forEach { (trigger, list) ->
                trigger.split(' ').forEach { tok ->
                    val n = ArabicNormalizer.normalize(tok)
                    if (n.length >= 2) add(n)
                }
                list.forEach { phrase ->
                    phrase.split(' ').forEach { tok ->
                        val n = ArabicNormalizer.normalize(tok)
                        if (n.length >= 2) add(n)
                    }
                }
            }
        }
    }

    val knownValidEnglishWords: Set<String> by lazy {
        buildSet(256) {
            englishPopularContinuations.forEach { (trigger, list) ->
                trigger.split(' ').forEach { tok -> if (tok.length >= 2) add(tok.lowercase()) }
                list.forEach { phrase ->
                    phrase.split(' ').forEach { tok -> if (tok.length >= 2) add(tok.lowercase()) }
                }
            }
            englishTwoWordContinuations.forEach { (trigger, list) ->
                trigger.split(' ').forEach { tok -> if (tok.length >= 2) add(tok.lowercase()) }
                list.forEach { phrase ->
                    phrase.split(' ').forEach { tok -> if (tok.length >= 2) add(tok.lowercase()) }
                }
            }
        }
    }

    private val arabicKeys: List<String> by lazy { arabicPopularContinuations.keys.toList() }
    private val englishKeys: List<String> by lazy { englishPopularContinuations.keys.toList() }

    /**
     * Returns Google-Search-style full phrase completions while the user is actively typing a word.
     * Example: typing "رحمة" -> ["رحمة رياض", "رحمة الله", "رحمة والديك"]
     * Example: typing "كاظم" -> ["كاظم الساهر"]
     * Example: typing "how" -> ["how are you", "how to make", "how much is"]
     */
    fun activeWordPhraseCompletions(
        currentWord: String,
        language: KeyboardLanguage,
        maxResults: Int = 4
    ): List<String> {
        val trimmed = currentWord.trim()
        if (trimmed.length < 2) return emptyList()
        val isArabic = language == KeyboardLanguage.ARABIC || trimmed.any { it in '\u0600'..'\u06FF' }
        val norm = ArabicNormalizer.normalize(trimmed)
        if (norm.length < 2) return emptyList()

        val table = if (isArabic) arabicPopularContinuations else englishPopularContinuations
        val results = ArrayList<String>(maxResults)
        val seen = HashSet<String>(maxResults * 2)

        // 1. Exact trigger match (preserves user's exact spelling of the first word, e.g. "رحمة" -> "رحمة رياض")
        table[norm]?.forEach { cont ->
            if (results.size >= maxResults) return@forEach
            val phrase = "$trimmed $cont"
            val normPhrase = ArabicNormalizer.normalize(phrase)
            if (seen.add(normPhrase)) {
                results.add(phrase)
            }
        }

        // 2. Prefix trigger match for 3+ char partial words (e.g. "رحم" -> "رحمة رياض")
        if (results.isEmpty() && norm.length >= 3) {
            val keys = if (isArabic) arabicKeys else englishKeys
            for (k in keys) {
                if (k.startsWith(norm) && k.length > norm.length && k.length - norm.length <= 3) {
                    val displayFirst = restoreArabicDisplayWord(k, isArabic)
                    table[k]?.take(2)?.forEach { cont ->
                        if (results.size < maxResults) {
                            val phrase = "$displayFirst $cont"
                            val normPhrase = ArabicNormalizer.normalize(phrase)
                            if (seen.add(normPhrase)) {
                                results.add(phrase)
                            }
                        }
                    }
                    if (results.size >= maxResults) break
                }
            }
        }

        return results
    }

    /**
     * Returns Google-Search-style next-word / next-phrase continuations right after the user finishes
     * a word (pressed Space). Supports both 2-word trailing context (e.g., "سعر الدولار ") and
     * 1-word triggers (e.g., "رحمة " -> ["رياض", "الله", "والديك", "الله عليه", "وبركاته"]).
     */
    fun nextPhraseCompletions(
        previousWord: String,
        recentContext: String = "",
        language: KeyboardLanguage,
        maxResults: Int = 6
    ): List<String> {
        val prevClean = previousWord.trim()
        val isArabic = language == KeyboardLanguage.ARABIC || prevClean.any { it in '\u0600'..'\u06FF' }
        val results = ArrayList<String>(maxResults)
        val seen = HashSet<String>(maxResults * 2)

        fun addAll(items: List<String>?) {
            items?.forEach { cand ->
                if (results.size >= maxResults) return
                val normCand = ArabicNormalizer.normalize(cand)
                if (normCand.isNotEmpty() && seen.add(normCand)) {
                    results.add(cand)
                }
            }
        }

        // 1. Check 2-word trailing phrase from recentContext (e.g., "سعر الدولار", "السلام عليكم", "رحمة الله")
        if (recentContext.isNotBlank()) {
            val tokens = recentContext.takeLast(80)
                .trim()
                .split(Regex("[\\s،,.!?؟؛:()\"']+"))
                .map { ArabicNormalizer.normalize(it) }
                .filter { it.isNotEmpty() }
            if (tokens.size >= 2) {
                val lastTwo = "${tokens[tokens.size - 2]} ${tokens[tokens.size - 1]}"
                val twoMap = if (isArabic) arabicTwoWordContinuations else englishTwoWordContinuations
                addAll(twoMap[lastTwo])
            }
        }

        // 2. Check 1-word trigger on previousWord (and last token if previousWord has multiple words)
        if (prevClean.isNotEmpty()) {
            val prevNorm = ArabicNormalizer.normalize(prevClean)
            val oneMap = if (isArabic) arabicPopularContinuations else englishPopularContinuations
            addAll(oneMap[prevNorm])
            if (prevNorm.contains(' ')) {
                val lastTok = prevNorm.substringAfterLast(' ')
                addAll(oneMap[lastTok])
            }
        }

        return results
    }

    private fun restoreArabicDisplayWord(normKey: String, isArabic: Boolean): String {
        if (!isArabic) return normKey
        return when (normKey) {
            "رحمه" -> "رحمة"
            "طريقه" -> "طريقة"
            "كيفيه" -> "كيفية"
            "جامعه" -> "جامعة"
            "وزاره" -> "وزارة"
            "مباراه" -> "مباراة"
            "اغنيه" -> "أغنية"
            "جمعه" -> "جمعة"
            "ترجمه" -> "ترجمة"
            "كره" -> "كرة"
            "برشلونه" -> "برشلونة"
            "فدوه" -> "فدوة"
            else -> normKey
        }
    }
}
