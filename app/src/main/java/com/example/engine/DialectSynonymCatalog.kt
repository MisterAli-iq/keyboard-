package com.example.engine

import com.example.data.repository.ArabicNormalizer

enum class LexiconRegion(val labelAr: String) {
    ALL("الكل"),
    IRAQI("عراقي"),
    OTHER_DIALECTS("لهجات عربية"),
    WESTERN("غربي وتقني"),
    MSA("فصحى")
}

data class DialectConcept(
    val id: String,
    val category: String,
    val msa: List<String>,
    val iraqi: List<String>,
    val dialects: List<String>,
    val western: List<String> = emptyList(),
    val similar: List<String> = emptyList(),
    val english: String,
    val englishSimilar: List<String> = emptyList()
)

data class DialectDisplaySummary(
    val msa: List<String>,
    val similar: List<String>,
    val otherDialects: List<String>,
    val western: List<String>,
    val english: String
)

object DialectSynonymCatalog {

    private val diacriticsRegex = Regex("[\u064B-\u065F\u0670\u0640]")

    val allConcepts: List<DialectConcept> = listOf(
        // === أفعال وتواصل (Verbs & Communication) ===
        DialectConcept(
            id = "tell_you",
            category = "أفعال وتواصل",
            msa = listOf("أقول لك", "أخبرك"),
            iraqi = listOf("اكلك", "أكلك", "اگلك", "اقلك"),
            dialects = listOf("بقلك", "أقولك", "أحكي لك", "نقولك"),
            similar = listOf("أحدثك", "أبلغك", "أعلمك"),
            english = "I tell you",
            englishSimilar = listOf("let me tell you", "inform you")
        ),
        DialectConcept(
            id = "speak",
            category = "أفعال وتواصل",
            msa = listOf("تكلم", "أتكلم", "تحدث"),
            iraqi = listOf("احجي", "احچي", "سولف"),
            dialects = listOf("احكي", "اتكلم", "هضر", "قول"),
            similar = listOf("أتحدث", "تحدّث", "عبّر"),
            english = "speak",
            englishSimilar = listOf("talk", "chat", "say")
        ),
        DialectConcept(
            id = "they_speak",
            category = "أفعال وتواصل",
            msa = listOf("نتكلم", "يتكلم", "تتكلم"),
            iraqi = listOf("نحجي", "يحجي", "تحجي"),
            dialects = listOf("نحكي", "يحكي", "تحكي", "نتحدث"),
            similar = listOf("نتحدث", "يتحدث", "يتحاور"),
            english = "talk",
            englishSimilar = listOf("speak", "discuss")
        ),
        DialectConcept(
            id = "want",
            category = "أفعال وتواصل",
            msa = listOf("أريد", "أطلب", "أرغب"),
            iraqi = listOf("اريد", "رايد"),
            dialects = listOf("أبغى", "بدي", "عايز", "عاوز", "ودي", "بغيت", "نشتي"),
            similar = listOf("أود", "أتمنى", "أحتاج"),
            english = "I want",
            englishSimilar = listOf("ask", "request", "wish", "need")
        ),
        DialectConcept(
            id = "dont_want",
            category = "أفعال وتواصل",
            msa = listOf("لا أريد", "لا أرغب", "لا أطلب"),
            iraqi = listOf("ما اريد", "ماريد", "مااريد", "ما رايد"),
            dialects = listOf("ما بدي", "ما أبغى", "مش عايز", "ما ودي", "ما بغيتش"),
            similar = listOf("أرفض", "لا أود", "لست راغباً"),
            english = "I don't want",
            englishSimilar = listOf("refuse", "decline")
        ),
        DialectConcept(
            id = "pour_for_me",
            category = "أفعال وتواصل",
            msa = listOf("اسكب لي", "اسكبلي", "صب لي"),
            iraqi = listOf("صبلي", "صب لي", "ديرلي"),
            dialects = listOf("صبلي", "كب لي", "فرغلي"),
            similar = listOf("املأ لي", "أعطني", "قدّم لي"),
            english = "pour for me",
            englishSimilar = listOf("fill for me", "serve me")
        ),
        DialectConcept(
            id = "be_quiet",
            category = "أفعال وتواصل",
            msa = listOf("اصمت", "اسكت"),
            iraqi = listOf("انجب", "انچب", "اسكت", "اخفض صوتك"),
            dialects = listOf("اسكت", "اخرس", "انطم", "سكت", "بس بقى"),
            similar = listOf("اهدأ", "كف عن الكلام", "الزم الصمت"),
            english = "be quiet",
            englishSimilar = listOf("silence", "hush", "calm down")
        ),
        DialectConcept(
            id = "we_call_you",
            category = "أفعال وتواصل",
            msa = listOf("نتصل بك", "نكلمك"),
            iraqi = listOf("نخابرك", "ندك عليك"),
            dialects = listOf("ندق عليك", "نرن عليك", "نعيطلك", "نتصل عليك"),
            similar = listOf("نتواصل معك", "نهاتفك", "نراسلك"),
            english = "we will call you",
            englishSimilar = listOf("contact you", "ring you")
        ),
        DialectConcept(
            id = "i_call",
            category = "أفعال وتواصل",
            msa = listOf("أتصل", "أتصل بك"),
            iraqi = listOf("اخابر", "اخابرك", "ادك"),
            dialects = listOf("أدق", "أرن", "أكلمك", "نعيط"),
            similar = listOf("أتواصل", "أهاتف", "أكلم"),
            english = "I call",
            englishSimilar = listOf("phone", "contact", "ring")
        ),
        DialectConcept(
            id = "call_me",
            category = "أفعال وتواصل",
            msa = listOf("اتصل بي"),
            iraqi = listOf("خابرني", "دكلي"),
            dialects = listOf("كلمني", "دق علي", "رن علي", "عيطلي"),
            similar = listOf("تواصل معي", "هاتفني", "راسلني"),
            english = "call me",
            englishSimilar = listOf("ring me", "contact me")
        ),
        DialectConcept(
            id = "say",
            category = "أفعال وتواصل",
            msa = listOf("قل", "أخبرني"),
            iraqi = listOf("كول", "گول", "كلي", "گلي"),
            dialects = listOf("قول", "قلي", "احكيلي", "خبرني"),
            similar = listOf("تكلّم", "أفصح", "بُح"),
            english = "say",
            englishSimilar = listOf("tell me", "speak")
        ),
        DialectConcept(
            id = "i_told_you",
            category = "أفعال وتواصل",
            msa = listOf("قلت لك", "أخبرتك"),
            iraqi = listOf("كتلك", "گتلك", "كلتلك"),
            dialects = listOf("قلتلك", "حكيتلك", "خبرتك"),
            similar = listOf("أبلغتك", "نبّهتك", "أعلمتك"),
            english = "I told you",
            englishSimilar = listOf("informed you")
        ),
        DialectConcept(
            id = "send_me",
            category = "أفعال وتواصل",
            msa = listOf("أرسل لي", "ابعث لي"),
            iraqi = listOf("دزلي", "دز لي", "ادزلك"),
            dialects = listOf("ابعتلي", "ارسل لي", "صيفطلي", "طرشلي"),
            similar = listOf("أوصل لي", "مرر لي", "شاركني"),
            english = "send me",
            englishSimilar = listOf("forward", "deliver")
        ),
        DialectConcept(
            id = "i_sent_you",
            category = "أفعال وتواصل",
            msa = listOf("أرسلت لك", "بعثت لك"),
            iraqi = listOf("دزيتلك", "دزيت"),
            dialects = listOf("بعتلك", "طرشتلك", "صيفطتلك"),
            similar = listOf("سلّمتك", "زوّدتك", "شاركتك"),
            english = "I sent you",
            englishSimilar = listOf("forwarded")
        ),
        DialectConcept(
            id = "look",
            category = "أفعال وتواصل",
            msa = listOf("انظر", "شاهد", "أرى"),
            iraqi = listOf("شوف", "باوع", "اشوف", "عاين"),
            dialects = listOf("بص", "طالع", "شوف", "تفرج"),
            similar = listOf("تأمل", "لاحظ", "راقب"),
            english = "look",
            englishSimilar = listOf("see", "watch", "view")
        ),
        DialectConcept(
            id = "show_me",
            category = "أفعال وتواصل",
            msa = listOf("أرني", "أظهر لي"),
            iraqi = listOf("شوفني", "راويني"),
            dialects = listOf("وريني", "فرجيني", "ورّني"),
            similar = listOf("اعرض لي", "بيّن لي", "اطلعني على"),
            english = "show me",
            englishSimilar = listOf("display", "let me see")
        ),
        DialectConcept(
            id = "go",
            category = "أفعال وتواصل",
            msa = listOf("اذهب", "أذهب", "نذهب"),
            iraqi = listOf("روح", "اروح", "نروح", "تروح", "امشي"),
            dialects = listOf("امشي", "سير", "روّح", "بروح"),
            similar = listOf("انطلق", "غادر", "توجه"),
            english = "go",
            englishSimilar = listOf("leave", "head to", "walk")
        ),
        DialectConcept(
            id = "come",
            category = "أفعال وتواصل",
            msa = listOf("تعال", "آتي", "يأتي"),
            iraqi = listOf("تعال", "تعالي", "اجي", "يجي", "نجي"),
            dialects = listOf("تعا", "أجي", "جاي", "اقرب"),
            similar = listOf("أقبل", "احضر", "تفضل"),
            english = "come",
            englishSimilar = listOf("arrive", "approach")
        ),
        DialectConcept(
            id = "sit",
            category = "أفعال وتواصل",
            msa = listOf("اجلس", "جالس", "اجلسوا"),
            iraqi = listOf("اكعد", "گعد", "كاعد", "گاعد"),
            dialects = listOf("اقعد", "قاعد", "جلس", "تفضل اجلس"),
            similar = listOf("استرح", "موجود", "مقيم"),
            english = "sitting",
            englishSimilar = listOf("sit", "present")
        ),
        DialectConcept(
            id = "stand_up",
            category = "أفعال وتواصل",
            msa = listOf("انهض", "قم", "قف"),
            iraqi = listOf("كوم", "گوم", "اوگف", "اوكف"),
            dialects = listOf("قوم", "وقف", "استنى", "نوض"),
            similar = listOf("توقف", "انتظر", "استعد"),
            english = "stand up",
            englishSimilar = listOf("get up", "stop")
        ),
        DialectConcept(
            id = "bring",
            category = "أفعال وتواصل",
            msa = listOf("أحضر", "أحضر لي", "اجلب"),
            iraqi = listOf("جيب", "جيبلي", "چيب"),
            dialects = listOf("هات", "جبلي", "جيب لي", "ناولني"),
            similar = listOf("قدّم لي", "زوّدني بـ", "ائتني بـ"),
            english = "bring",
            englishSimilar = listOf("fetch", "give me")
        ),
        DialectConcept(
            id = "leave_it",
            category = "أفعال وتواصل",
            msa = listOf("اتركه", "اتركني", "دعه"),
            iraqi = listOf("عوفه", "عوفني", "عوف"),
            dialects = listOf("سيبه", "خليه", "اتركو", "فكك"),
            similar = listOf("تجاهله", "تخلّ عنه", "ابتعد"),
            english = "leave it",
            englishSimilar = listOf("let go", "ignore")
        ),
        DialectConcept(
            id = "deliver_take",
            category = "أفعال وتواصل",
            msa = listOf("أوصل", "أوصلني", "خذني"),
            iraqi = listOf("ودي", "وديني", "وصلني"),
            dialects = listOf("وصلني", "خدني", "ديني"),
            similar = listOf("انقلني", "رافقني", "ارشدني"),
            english = "take me",
            englishSimilar = listOf("deliver", "drop me")
        ),
        DialectConcept(
            id = "doing",
            category = "أفعال وتواصل",
            msa = listOf("ماذا تفعل", "أفعل", "فعلت"),
            iraqi = listOf("شتسوي", "اسوي", "دا اسوي", "مسوي"),
            dialects = listOf("بتعمل إيه", "شو عم تعمل", "وش تسوي", "شنو كدير"),
            similar = listOf("أعمل", "أصنع", "أنجز"),
            english = "what are you doing",
            englishSimilar = listOf("do", "make", "working on")
        ),
        DialectConcept(
            id = "know",
            category = "أفعال وتواصل",
            msa = listOf("أعلم", "أعرف"),
            iraqi = listOf("ادري", "اعرف"),
            dialects = listOf("عارف", "بعرف", "نعرف"),
            similar = listOf("أدرك", "أفهم", "أعي"),
            english = "I know",
            englishSimilar = listOf("understand", "aware")
        ),
        DialectConcept(
            id = "dont_know",
            category = "أفعال وتواصل",
            msa = listOf("لا أعرف", "لا أعلم"),
            iraqi = listOf("ما ادري", "مادري", "ماعرف", "ما اعرف"),
            dialects = listOf("مش عارف", "ما بعرف", "ما ادري", "ما نعرفش"),
            similar = listOf("أجهل", "لست متأكداً"),
            english = "I don't know",
            englishSimilar = listOf("unsure", "no idea")
        ),
        DialectConcept(
            id = "finished",
            category = "أفعال وتواصل",
            msa = listOf("انتهى", "انتهيت", "أتممت"),
            iraqi = listOf("خلص", "خلصت", "فضيت"),
            dialects = listOf("خلاص", "كملت", "سليت", "تم"),
            similar = listOf("أنجزت", "اكتمل", "توقّف"),
            english = "finished",
            englishSimilar = listOf("done", "complete")
        ),
        DialectConcept(
            id = "wait",
            category = "أفعال وتواصل",
            msa = listOf("انتظر", "تمهّل"),
            iraqi = listOf("انتظر", "اوكف", "اصبر", "لحظة"),
            dialects = listOf("استنى", "اتريا", "تسنى", "شوي"),
            similar = listOf("تريّث", "تأنّ", "ابقَ"),
            english = "wait",
            englishSimilar = listOf("hold on", "pause")
        ),
        DialectConcept(
            id = "help",
            category = "أفعال وتواصل",
            msa = listOf("ساعدني", "مساعدة", "أعني"),
            iraqi = listOf("ساعدني", "فزعتك", "عيني"),
            dialects = listOf("ساندني", "افزع لي", "عاوني"),
            similar = listOf("عَوْن", "دعم", "إسناد"),
            english = "help me",
            englishSimilar = listOf("assist", "support")
        ),
        DialectConcept(
            id = "write_read",
            category = "أفعال وتواصل",
            msa = listOf("اكتب", "اقرأ"),
            iraqi = listOf("اكتب", "اقرا"),
            dialects = listOf("دوّن", "سطّر", "طالع"),
            similar = listOf("سجّل", "حرّر", "تصفّح"),
            english = "write",
            englishSimilar = listOf("read", "note")
        ),

        // === تحيات ومجاملات (Greetings & Politeness) ===
        DialectConcept(
            id = "hello",
            category = "تحيات",
            msa = listOf("مرحباً", "أهلاً", "أهلاً وسهلاً"),
            iraqi = listOf("هلو", "هلا", "هلاو", "هلا بيك"),
            dialects = listOf("أهلين", "مرحبتين", "يا هلا", "السلام"),
            western = listOf("هلو", "هاي", "hello", "hi"),
            similar = listOf("حيّاك الله", "تشرفنا"),
            english = "Hello",
            englishSimilar = listOf("hi", "welcome")
        ),
        DialectConcept(
            id = "how_are_you",
            category = "تحيات",
            msa = listOf("كيف حالك", "ما أخبارك"),
            iraqi = listOf("شلونك", "شلونج", "شلونكم", "شخبارك", "شخباركم"),
            dialects = listOf("كيفك", "إزيك", "عامل إيه", "وش أخبارك", "كيداير", "لاباس"),
            similar = listOf("كيف أمورك", "كيف صحتك", "عساك بخير"),
            english = "How are you?",
            englishSimilar = listOf("how are you doing", "how is it going")
        ),
        DialectConcept(
            id = "whats_up",
            category = "تحيات",
            msa = listOf("ما الأخبار", "ما الأمر", "ماذا هناك"),
            iraqi = listOf("شكو ماكو", "شكو", "شبيك", "شبيج"),
            dialects = listOf("شو في ما في", "إيه الأخبار", "وش علومك", "شنو كاين"),
            similar = listOf("ما الجديد", "ماذا حدث"),
            english = "What's up?",
            englishSimilar = listOf("what is the news", "what is the matter")
        ),
        DialectConcept(
            id = "thank_you",
            category = "تحيات",
            msa = listOf("شكراً", "شكراً لك", "أشكرك", "ممتن"),
            iraqi = listOf("ممنون", "ممنون منك", "تسلم", "رحم الله والديك", "فدوة لكلبك"),
            dialects = listOf("يسلمو", "مشكور", "يعطيك العافية", "يعطيك الصحة", "كتر خيرك"),
            western = listOf("ثانكس", "thanks", "thank you"),
            similar = listOf("جزاك الله خيراً", "بارك الله فيك", "شاكر لك"),
            english = "Thank you",
            englishSimilar = listOf("thanks", "grateful", "appreciate it")
        ),
        DialectConcept(
            id = "welcome_pleasure",
            category = "تحيات",
            msa = listOf("بكل سرور", "على الرحب", "عفواً"),
            iraqi = listOf("تدلل", "على راسي", "عيوني", "تامر"),
            dialects = listOf("تكرم", "أبشر", "من عيوني", "حاضر", "لا شكر على واجب"),
            similar = listOf("تحت أمرك", "يسعدني ذلك"),
            english = "With pleasure",
            englishSimilar = listOf("you're welcome", "gladly")
        ),
        DialectConcept(
            id = "sorry",
            category = "تحيات",
            msa = listOf("آسف", "أعتذر", "عذراً"),
            iraqi = listOf("اسف", "المعذرة", "حقك علي"),
            dialects = listOf("معلش", "سامحني", "سوري", "العفو"),
            western = listOf("سوري", "sorry", "excuse me"),
            similar = listOf("أعتذر بشدة", "أرجو المعذرة"),
            english = "Sorry",
            englishSimilar = listOf("apologize", "excuse me")
        ),
        DialectConcept(
            id = "please",
            category = "تحيات",
            msa = listOf("من فضلك", "رجاءً", "لو سمحت"),
            iraqi = listOf("يمعود", "فدوة", "لخاطري", "بلا زحمة"),
            dialects = listOf("تكفى", "دخيلك", "عافاك", "برجاء", "ممكن"),
            western = listOf("بليز", "please"),
            similar = listOf("أرجوك", "تكرّماً", "لطفاً"),
            english = "Please",
            englishSimilar = listOf("kindly", "excuse me")
        ),
        DialectConcept(
            id = "well_done",
            category = "تحيات",
            msa = listOf("أحسنت", "ممتاز", "بارك الله فيك"),
            iraqi = listOf("عفية", "عاشت ايدك", "عاشو", "بطل"),
            dialects = listOf("برافو", "كفو", "تبارك الله", "يعطيك العافية"),
            western = listOf("برافو", "برفكت", "bravo", "perfect"),
            similar = listOf("رائع", "مبدع", "موفق"),
            english = "Well done",
            englishSimilar = listOf("excellent", "great", "bravo")
        ),
        DialectConcept(
            id = "morning_greeting",
            category = "تحيات",
            msa = listOf("صباح الخير", "صباح النور"),
            iraqi = listOf("صباحو", "صباح العافية", "صباح الورد"),
            dialects = listOf("يسعد صباحك", "صباح الفل"),
            western = listOf("good morning"),
            similar = listOf("أسعد الله صباحك"),
            english = "Good morning",
            englishSimilar = listOf("morning")
        ),
        DialectConcept(
            id = "goodbye",
            category = "تحيات",
            msa = listOf("مع السلامة", "وداعاً", "في أمان الله", "أراك لاحقاً"),
            iraqi = listOf("الله وياك", "في امان الله", "اشوفك بعدين", "باي"),
            dialects = listOf("بسلامة", "توصّل بالسلامة", "نشوفك على خير"),
            western = listOf("باي", "goodbye", "bye", "see you"),
            similar = listOf("إلى اللقاء", "أستودعك الله"),
            english = "Goodbye",
            englishSimilar = listOf("bye", "see you later")
        ),

        // === يومية وأدوات استفهام ونفي (Daily, Questions, Negation) ===
        DialectConcept(
            id = "yes_agree",
            category = "يومية",
            msa = listOf("نعم", "حسناً", "موافق", "أكيد"),
            iraqi = listOf("اي", "إي", "ماشي", "تم", "اوكي", "صار"),
            dialects = listOf("أيوا", "أه", "زين", "واخا", "حاضر", "أكيد"),
            western = listOf("اوكي", "اوك", "yes", "okay", "ok", "sure"),
            similar = listOf("بالطبع", "بالتأكيد", "صحيح"),
            english = "yes",
            englishSimilar = listOf("okay", "sure", "agreed")
        ),
        DialectConcept(
            id = "no_not",
            category = "يومية",
            msa = listOf("لا", "ليس", "كلا"),
            iraqi = listOf("مو", "لا", "ابد"),
            dialects = listOf("مش", "ماهو", "لأ", "ماشي"),
            similar = listOf("غير", "أبداً", "مستحيل"),
            english = "no",
            englishSimilar = listOf("not", "never")
        ),
        DialectConcept(
            id = "there_is",
            category = "يومية",
            msa = listOf("يوجد", "هناك", "متوفر"),
            iraqi = listOf("اكو", "أكو"),
            dialects = listOf("فيه", "في", "موجود", "كاين"),
            similar = listOf("متاح", "حاضر", "كائن"),
            english = "there is",
            englishSimilar = listOf("available", "exists")
        ),
        DialectConcept(
            id = "there_is_no",
            category = "يومية",
            msa = listOf("لا يوجد", "غير موجود"),
            iraqi = listOf("ماكو", "ما اكو"),
            dialects = listOf("ما في", "مفيش", "ما فيه", "ما كاينش"),
            similar = listOf("منعدم", "نفد", "غائب"),
            english = "there is no",
            englishSimilar = listOf("nothing", "unavailable")
        ),
        DialectConcept(
            id = "what",
            category = "يومية",
            msa = listOf("ماذا", "ما"),
            iraqi = listOf("شنو", "شنهو", "شكو"),
            dialects = listOf("شو", "إيش", "وش", "إيه", "آش", "شنوة"),
            similar = listOf("ما الذي", "أي شيء"),
            english = "what",
            englishSimilar = listOf("which")
        ),
        DialectConcept(
            id = "why",
            category = "يومية",
            msa = listOf("لماذا"),
            iraqi = listOf("ليش", "شعجب"),
            dialects = listOf("ليه", "علاش", "واش"),
            similar = listOf("لأي سبب", "ما الداعي"),
            english = "why",
            englishSimilar = listOf("what for")
        ),
        DialectConcept(
            id = "how",
            category = "يومية",
            msa = listOf("كيف"),
            iraqi = listOf("شلون"),
            dialects = listOf("كيفاش", "إزاي", "شقد"),
            similar = listOf("بأي طريقة", "ما كيفية"),
            english = "how",
            englishSimilar = listOf("in what way")
        ),
        DialectConcept(
            id = "how_much",
            category = "يومية",
            msa = listOf("كم"),
            iraqi = listOf("شكد", "شگد"),
            dialects = listOf("قديش", "بكم", "شحال", "كمية"),
            similar = listOf("ما مقدار", "ما سعر"),
            english = "how much",
            englishSimilar = listOf("how many", "price")
        ),
        DialectConcept(
            id = "who",
            category = "يومية",
            msa = listOf("مَن"),
            iraqi = listOf("منو"),
            dialects = listOf("مين", "شكون"),
            similar = listOf("أي شخص", "من ذا"),
            english = "who",
            englishSimilar = listOf("whom", "whoever")
        ),
        DialectConcept(
            id = "where",
            category = "أماكن وأوقات",
            msa = listOf("أين", "أين أنت"),
            iraqi = listOf("وين", "وينك", "وينج"),
            dialects = listOf("فين", "فينك", "وينت"),
            similar = listOf("في أي مكان", "أين توجد"),
            english = "where",
            englishSimilar = listOf("where are you")
        ),
        DialectConcept(
            id = "when",
            category = "أماكن وأوقات",
            msa = listOf("متى"),
            iraqi = listOf("شوكت", "يمتى"),
            dialects = listOf("إمتى", "إيمتى", "وينتا", "وقتاش"),
            similar = listOf("في أي وقت", "متى موعد"),
            english = "when",
            englishSimilar = listOf("what time")
        ),
        DialectConcept(
            id = "now",
            category = "أماكن وأوقات",
            msa = listOf("الآن", "حالياً"),
            iraqi = listOf("هسه", "هسة", "هساع"),
            dialects = listOf("الحين", "هلق", "هلأ", "دلوقتي", "دابا", "توا"),
            similar = listOf("في هذه اللحظة", "فوراً", "تواً"),
            english = "now",
            englishSimilar = listOf("currently", "right now")
        ),
        DialectConcept(
            id = "tomorrow",
            category = "أماكن وأوقات",
            msa = listOf("غداً"),
            iraqi = listOf("باجر"),
            dialects = listOf("بكرة", "بكرا", "غدوة"),
            similar = listOf("في الغد", "اليوم التالي"),
            english = "tomorrow",
            englishSimilar = listOf("next day")
        ),
        DialectConcept(
            id = "yesterday",
            category = "أماكن وأوقات",
            msa = listOf("أمس"),
            iraqi = listOf("البارحة", "البارحه"),
            dialects = listOf("إمبارح", "امبارح", "البارح"),
            similar = listOf("يوم أمس", "الأمس"),
            english = "yesterday",
            englishSimilar = listOf("last day")
        ),
        DialectConcept(
            id = "later",
            category = "أماكن وأوقات",
            msa = listOf("لاحقاً", "فيما بعد"),
            iraqi = listOf("بعدين", "وره شوية"),
            dialects = listOf("عقب", "بعد شوي", "من بعد"),
            similar = listOf("قريباً", "في وقت لاحق"),
            english = "later",
            englishSimilar = listOf("soon", "afterward")
        ),
        DialectConcept(
            id = "good",
            category = "يومية",
            msa = listOf("جيد", "رائع", "ممتاز"),
            iraqi = listOf("زين", "خوش", "حلو", "تمام"),
            dialects = listOf("منيح", "كويس", "مزيان", "باهي", "طيب", "هايل"),
            similar = listOf("جميل", "لطيف", "عظيم"),
            english = "good",
            englishSimilar = listOf("great", "nice", "excellent", "fine")
        ),
        DialectConcept(
            id = "very_much",
            category = "يومية",
            msa = listOf("جداً", "كثيراً"),
            iraqi = listOf("كلش", "هواية", "كثير"),
            dialects = listOf("وايد", "كتير", "أوي", "بزاف", "برشا", "مرة"),
            similar = listOf("للغاية", "بشدة", "تماماً"),
            english = "very",
            englishSimilar = listOf("a lot", "many", "much")
        ),
        DialectConcept(
            id = "a_little",
            category = "يومية",
            msa = listOf("قليلاً", "بعض الشيء"),
            iraqi = listOf("شوية", "نتفة"),
            dialects = listOf("شوي", "حبة", "شوية"),
            similar = listOf("بسيطاً", "طفيفاً"),
            english = "a little",
            englishSimilar = listOf("slightly", "some")
        ),
        DialectConcept(
            id = "also",
            category = "يومية",
            msa = listOf("أيضاً", "كذلك"),
            iraqi = listOf("هم", "همين", "همينة"),
            dialects = listOf("كمان", "برضو", "بعد", "تاني"),
            similar = listOf("علاوة على ذلك", "بالإضافة إلى"),
            english = "also",
            englishSimilar = listOf("too", "as well")
        ),
        DialectConcept(
            id = "like_this",
            category = "يومية",
            msa = listOf("هكذا", "بهذا الشكل"),
            iraqi = listOf("هيج", "هيجي"),
            dialects = listOf("هيك", "كده", "كذا", "هاكا"),
            similar = listOf("مثل هذا", "على هذا النحو"),
            english = "like this",
            englishSimilar = listOf("so", "this way")
        ),
        DialectConcept(
            id = "really",
            category = "تعابير",
            msa = listOf("حقاً", "فعلاً", "صدقاً"),
            iraqi = listOf("صدك", "صدگ", "والله"),
            dialects = listOf("عنجد", "بجد", "صج", "بصح"),
            similar = listOf("بالفعل", "في الواقع", "أكيد"),
            english = "really",
            englishSimilar = listOf("truly", "actually")
        ),
        DialectConcept(
            id = "enough",
            category = "يومية",
            msa = listOf("يكفي", "كفى"),
            iraqi = listOf("كافي", "بس"),
            dialects = listOf("خلاص", "يكفي", "بركا"),
            similar = listOf("كافٍ", "توقّف"),
            english = "enough",
            englishSimilar = listOf("sufficient")
        ),
        DialectConcept(
            id = "no_problem",
            category = "تعابير",
            msa = listOf("لا بأس", "لا مشكلة", "طبيعي"),
            iraqi = listOf("ميخالف", "عادي", "ماكو مشكلة"),
            dialects = listOf("ما عليه", "بسيطة", "معلش", "ما في مشكلة", "هانيا"),
            similar = listOf("الأمر بسيط", "لا عليك"),
            english = "No problem",
            englishSimilar = listOf("it's okay", "normal")
        ),
        DialectConcept(
            id = "be_careful",
            category = "تعابير",
            msa = listOf("انتبه", "احذر"),
            iraqi = listOf("دير بالك", "ديربالك"),
            dialects = listOf("انتبه لنفسك", "خلي بالك", "رد بالك"),
            similar = listOf("كن حذراً", "تيقّظ"),
            english = "be careful",
            englishSimilar = listOf("watch out", "take care")
        ),
        DialectConcept(
            id = "together",
            category = "يومية",
            msa = listOf("معاً", "سوياً"),
            iraqi = listOf("سوة", "سوا", "وية بعض"),
            dialects = listOf("ويا بعض", "مع بعض", "مجموعين"),
            similar = listOf("جنباً إلى جنب", "معي"),
            english = "together",
            englishSimilar = listOf("jointly")
        ),
        DialectConcept(
            id = "then_so",
            category = "تعابير",
            msa = listOf("إذن", "عندئذٍ"),
            iraqi = listOf("لعد", "چا", "جا"),
            dialects = listOf("عيل", "أجل", "لذا", "إذن"),
            similar = listOf("بالتالي", "فـ"),
            english = "so",
            englishSimilar = listOf("then", "therefore")
        ),
        DialectConcept(
            id = "here",
            category = "أماكن وأوقات",
            msa = listOf("هنا", "في هذا المكان"),
            iraqi = listOf("هنانة", "هنا"),
            dialects = listOf("هون", "اهني", "هنايا"),
            similar = listOf("بالمكان نفسه", "لدينا"),
            english = "here",
            englishSimilar = listOf("right here")
        ),
        DialectConcept(
            id = "beside",
            category = "أماكن وأوقات",
            msa = listOf("بجانب", "عند", "قرب"),
            iraqi = listOf("يم", "يمك", "يمي"),
            dialects = listOf("جنب", "حدي", "بحدا"),
            similar = listOf("بجوار", "لدى", "بالقرب من"),
            english = "near",
            englishSimilar = listOf("beside", "at", "with")
        ),

        // === مشاعر وحالات (Feelings & Personality) ===
        DialectConcept(
            id = "happy",
            category = "مشاعر",
            msa = listOf("سعيد", "مسرور", "فرح"),
            iraqi = listOf("فرحان", "مكيف", "مرتاح"),
            dialects = listOf("مبسوط", "فرحان", "مستانس", "ناشط"),
            similar = listOf("مبتهج", "منشرح", "متفائل"),
            english = "happy",
            englishSimilar = listOf("glad", "joyful")
        ),
        DialectConcept(
            id = "tired",
            category = "مشاعر",
            msa = listOf("متعب", "مرهق"),
            iraqi = listOf("تعبان", "هلكان", "منهد"),
            dialects = listOf("مجهد", "عيان", "منهك"),
            similar = listOf("مكدود", "منهوك"),
            english = "tired",
            englishSimilar = listOf("exhausted")
        ),
        DialectConcept(
            id = "upset_bored",
            category = "مشاعر",
            msa = listOf("منزعج", "حزين", "ملل"),
            iraqi = listOf("ضايج", "ضوجة", "مقهور"),
            dialects = listOf("زهقان", "زعلان", "متضايق", "مقلق"),
            similar = listOf("مكتئب", "سئم", "ضجر"),
            english = "upset",
            englishSimilar = listOf("sad", "bored")
        ),
        DialectConcept(
            id = "miss_you",
            category = "مشاعر",
            msa = listOf("أشتاق إليك", "أشتاق"),
            iraqi = listOf("مشتاقلك", "مشتاق"),
            dialects = listOf("اشتقتلك", "واحشني", "توحشتك"),
            similar = listOf("أحنّ إليك", "أتوق لرؤيتك"),
            english = "I miss you",
            englishSimilar = listOf("miss")
        ),
        DialectConcept(
            id = "love_you",
            category = "مشاعر",
            msa = listOf("أحبك", "أعزك"),
            iraqi = listOf("احبك", "احبتس", "فديتك"),
            dialects = listOf("بحبك", "أحبك", "نبغيك"),
            similar = listOf("أقدّرك", "أهواك", "أودّك"),
            english = "I love you",
            englishSimilar = listOf("love", "adore")
        ),
        DialectConcept(
            id = "my_heart",
            category = "مشاعر",
            msa = listOf("قلبي", "قلب", "عزيزي"),
            iraqi = listOf("كلبي", "گلبي", "گلب", "غالي", "عيني", "ورداية"),
            dialects = listOf("حبيبي", "قلبي", "يا غالي", "روحي"),
            similar = listOf("فؤادي", "عزيزي", "المقرّب"),
            english = "my heart",
            englishSimilar = listOf("my dear", "beloved")
        ),
        DialectConcept(
            id = "poor_pity",
            category = "مشاعر",
            msa = listOf("مسكين", "مؤسف"),
            iraqi = listOf("خطية", "حرامات"),
            dialects = listOf("يا حرام", "مسكين", "غلبان"),
            similar = listOf("يدعو للشفقة", "مظلوم"),
            english = "poor",
            englishSimilar = listOf("unfortunate", "pity")
        ),

        // === حياة يومية وطعام وعمل (Daily Life, Food, Work, Money) ===
        DialectConcept(
            id = "work",
            category = "يومية",
            msa = listOf("عمل", "وظيفة", "في العمل"),
            iraqi = listOf("شغل", "شغلة", "بالشغل", "بشغلي"),
            dialects = listOf("دوام", "خدمة", "وظيفة", "شغل"),
            similar = listOf("مهنة", "مهمة", "مشروع"),
            english = "work",
            englishSimilar = listOf("job", "business", "at work")
        ),
        DialectConcept(
            id = "home",
            category = "أماكن وأوقات",
            msa = listOf("منزل", "بيت", "في البيت"),
            iraqi = listOf("بيت", "بالبيت", "دار"),
            dialects = listOf("دار", "البيت", "شقة"),
            similar = listOf("مسكن", "مأوى", "غرفة"),
            english = "home",
            englishSimilar = listOf("house", "at home")
        ),
        DialectConcept(
            id = "man_friend",
            category = "يومية",
            msa = listOf("رجل", "صديقي", "أخي"),
            iraqi = listOf("زلمة", "خوي", "صاحبي", "ولك"),
            dialects = listOf("رجّال", "راجل", "خويا", "يا زول", "صديقي"),
            similar = listOf("شهم", "رفيقي", "زميلي"),
            english = "friend",
            englishSimilar = listOf("man", "brother", "buddy")
        ),
        DialectConcept(
            id = "money",
            category = "يومية",
            msa = listOf("مال", "نقود", "عملة"),
            iraqi = listOf("فلوس", "خردة"),
            dialects = listOf("مصاري", "قروش", "دراهم", "فكة"),
            western = listOf("كاش", "كارت", "cash"),
            similar = listOf("ثروة", "مبلغ", "سعر"),
            english = "money",
            englishSimilar = listOf("cash", "currency")
        ),
        DialectConcept(
            id = "items_shopping",
            category = "يومية",
            msa = listOf("أغراض", "مشتريات", "تسوق"),
            iraqi = listOf("غراض", "غرض", "مسواك", "مسواگ"),
            dialects = listOf("حاجيات", "مقاضي", "مشتريات"),
            western = listOf("شوبينج", "اوردر", "shopping", "order"),
            similar = listOf("لوازم", "احتياجات", "بضائع"),
            english = "groceries",
            englishSimilar = listOf("items", "shopping", "things")
        ),
        DialectConcept(
            id = "water",
            category = "يومية",
            msa = listOf("ماء"),
            iraqi = listOf("مي", "ماي"),
            dialects = listOf("مويه", "مية", "ماء"),
            similar = listOf("مياه", "شراب"),
            english = "water",
            englishSimilar = listOf("drink")
        ),
        DialectConcept(
            id = "tea",
            category = "يومية",
            msa = listOf("شاي"),
            iraqi = listOf("چاي", "جاي"),
            dialects = listOf("شاي", "أتاي"),
            similar = listOf("مشروب ساخن"),
            english = "tea",
            englishSimilar = listOf("chai")
        ),
        DialectConcept(
            id = "coffee",
            category = "يومية",
            msa = listOf("قهوة"),
            iraqi = listOf("كهوة", "گھوة"),
            dialects = listOf("قهوة", "فنجان"),
            western = listOf("كوفي", "كافي", "coffee", "cafe"),
            similar = listOf("إسبريسو", "مقهى"),
            english = "coffee",
            englishSimilar = listOf("cafe", "latte")
        ),
        DialectConcept(
            id = "bread",
            category = "يومية",
            msa = listOf("خبز"),
            iraqi = listOf("صمون", "خبز"),
            dialects = listOf("عيش", "خبز", "رغيف"),
            similar = listOf("معجنات", "طعام"),
            english = "bread",
            englishSimilar = listOf("loaf")
        ),
        DialectConcept(
            id = "rice_stew",
            category = "يومية",
            msa = listOf("أرز", "مرق", "طعام"),
            iraqi = listOf("تمن", "مركة", "مرگة", "اكل", "زلاطة"),
            dialects = listOf("رز", "عيش", "طبيخ", "سلطة"),
            similar = listOf("وجبة", "غداء", "عشاء"),
            english = "food",
            englishSimilar = listOf("rice", "stew", "meal")
        ),
        DialectConcept(
            id = "hurry_slowly",
            category = "يومية",
            msa = listOf("سريع", "مسرع", "تمهل"),
            iraqi = listOf("مستعجل", "بسرعة", "على كيفك"),
            dialects = listOf("مستعيل", "عالسريع", "شوي شوي", "بشوية"),
            similar = listOf("بسرعة", "بهدوء", "تأنّ"),
            english = "fast",
            englishSimilar = listOf("hurry", "slowly")
        ),

        // === عبارات غربية وتقنية وحديثة (Western & Tech Loanwords) ===
        DialectConcept(
            id = "phone",
            category = "عبارات غربية",
            msa = listOf("هاتف", "جوال"),
            iraqi = listOf("تلفون", "موبايل", "جهاز"),
            dialects = listOf("جوال", "موبايل", "تليفون", "بورتابل"),
            western = listOf("موبايل", "تلفون", "آيفون", "phone", "mobile"),
            similar = listOf("هاتف ذكي", "اتصال"),
            english = "phone",
            englishSimilar = listOf("mobile", "smartphone")
        ),
        DialectConcept(
            id = "internet",
            category = "عبارات غربية",
            msa = listOf("إنترنت", "شبكة"),
            iraqi = listOf("نت", "انترنت", "راوتر"),
            dialects = listOf("نت", "الواي فاي", "كونيكسيون"),
            western = listOf("انترنت", "واي فاي", "نت", "internet", "wifi"),
            similar = listOf("اتصال شبكي", "الشبكة العنكبوتية"),
            english = "internet",
            englishSimilar = listOf("wifi", "network", "online")
        ),
        DialectConcept(
            id = "computer_laptop",
            category = "عبارات غربية",
            msa = listOf("حاسوب", "حاسوب محمول"),
            iraqi = listOf("حاسبة", "لابتوب", "كمبيوتر"),
            dialects = listOf("كمبيوتر", "لابتوب", "بي سي"),
            western = listOf("لابتوب", "كمبيوتر", "laptop", "computer"),
            similar = listOf("جهاز لوحي", "نظام"),
            english = "computer",
            englishSimilar = listOf("laptop", "pc")
        ),
        DialectConcept(
            id = "password",
            category = "عبارات غربية",
            msa = listOf("كلمة المرور", "رمز سري"),
            iraqi = listOf("باسورد", "رمز"),
            dialects = listOf("الرقم السري", "باسوورد", "كود"),
            western = listOf("باسورد", "باسوورد", "password", "pin"),
            similar = listOf("رمز التحقق", "مفتاح الأمان"),
            english = "password",
            englishSimilar = listOf("passcode", "pin")
        ),
        DialectConcept(
            id = "email_account",
            category = "عبارات غربية",
            msa = listOf("بريد إلكتروني", "حساب", "رابط"),
            iraqi = listOf("ايميل", "حساب", "لينك"),
            dialects = listOf("إيميل", "أكاونت", "رابط"),
            western = listOf("ايميل", "اكاونت", "لينك", "email", "account", "link"),
            similar = listOf("ملف شخصي", "رسالة إلكترونية"),
            english = "email",
            englishSimilar = listOf("account", "link")
        ),
        DialectConcept(
            id = "app_update",
            category = "عبارات غربية",
            msa = listOf("تطبيق", "تحديث", "تنزيل"),
            iraqi = listOf("برنامج", "ابديت", "تنزيل"),
            dialects = listOf("ابلكيشن", "تحديث", "تحميل"),
            western = listOf("ابلكيشن", "ابديت", "داونلود", "app", "update", "download"),
            similar = listOf("برمجية", "نظام", "إصدار"),
            english = "app",
            englishSimilar = listOf("application", "update", "download")
        ),
        DialectConcept(
            id = "camera_media",
            category = "عبارات غربية",
            msa = listOf("آلة تصوير", "مقطع مرئي", "صورة"),
            iraqi = listOf("كاميرا", "فيديو", "صورة"),
            dialects = listOf("كام", "فيديو", "لقطة"),
            western = listOf("كاميرا", "فيديو", "ستوري", "بوست", "camera", "video"),
            similar = listOf("تصوير", "ملف مرئي", "منشور"),
            english = "camera",
            englishSimilar = listOf("video", "photo")
        ),
        DialectConcept(
            id = "social_actions",
            category = "عبارات غربية",
            msa = listOf("إعجاب", "مشاركة", "متابعة", "حظر"),
            iraqi = listOf("لايك", "شير", "فولو", "بلوك"),
            dialects = listOf("تاغ", "ريبوست", "متابعة"),
            western = listOf("لايك", "شير", "فولو", "بلوك", "like", "share", "follow", "block"),
            similar = listOf("تفاعل", "تأييد", "منع"),
            english = "share",
            englishSimilar = listOf("like", "follow", "block")
        ),
        DialectConcept(
            id = "taxi_transport",
            category = "عبارات غربية",
            msa = listOf("سيارة أجرة", "حافلة", "تذكرة"),
            iraqi = listOf("تاكسي", "كوستر", "كيا", "باص"),
            dialects = listOf("أجرة", "طاكسي", "ميكرو", "سرفيس"),
            western = listOf("تاكسي", "باص", "مترو", "تكت", "taxi", "bus", "ticket"),
            similar = listOf("مركبة", "نقل", "رحلة"),
            english = "taxi",
            englishSimilar = listOf("bus", "cab", "ticket")
        ),
        DialectConcept(
            id = "delivery_order",
            category = "عبارات غربية",
            msa = listOf("توصيل", "طلب", "متجر"),
            iraqi = listOf("دليفري", "توصيل", "اوردر", "اسواق"),
            dialects = listOf("توصيل", "طلبية", "ماركت", "سوبرماركت"),
            western = listOf("دليفري", "اوردر", "سوبرماركت", "مول", "delivery", "order", "mall"),
            similar = listOf("شحن", "حجز", "تسوق"),
            english = "delivery",
            englishSimilar = listOf("order", "supermarket", "mall")
        ),
        DialectConcept(
            id = "doctor_hospital",
            category = "عبارات غربية",
            msa = listOf("طبيب", "مستشفى", "صيدلية"),
            iraqi = listOf("دكتور", "مستشفى", "صيدلية"),
            dialects = listOf("دكتور", "مشفى", "سبيطار"),
            western = listOf("دكتور", "كلينك", "doctor", "hospital"),
            similar = listOf("معالج", "عيادة", "صحة"),
            english = "doctor",
            englishSimilar = listOf("hospital", "clinic")
        ),
        DialectConcept(
            id = "cafe_food_western",
            category = "عبارات غربية",
            msa = listOf("مقهى", "مطعم", "شطيرة"),
            iraqi = listOf("كوفي", "كافتيريا", "مطعم", "لفة"),
            dialects = listOf("كافيه", "قهوة", "ساندويش"),
            western = listOf("كوفي", "كافتيريا", "برغر", "بيتزا", "cafe", "pizza", "burger"),
            similar = listOf("استراحة", "وجبة سريعة"),
            english = "cafe",
            englishSimilar = listOf("restaurant", "coffee shop")
        ),
        DialectConcept(
            id = "battery_charger",
            category = "عبارات غربية",
            msa = listOf("بطارية", "شاحن", "سماعات"),
            iraqi = listOf("شاحنة", "شاحن", "باتري", "هيدفون", "سماعة"),
            dialects = listOf("شاحن", "بطارية", "باوربانك"),
            western = listOf("شاحن", "باتري", "بلوتوث", "charger", "battery", "bluetooth"),
            similar = listOf("طاقة", "توصيلة", "ملحق"),
            english = "charger",
            englishSimilar = listOf("battery", "headphones")
        ),

        // === فصحى ومعاني (Rich MSA Synonyms & Vocabulary) ===
        DialectConcept(
            id = "important",
            category = "فصحى ومعاني",
            msa = listOf("مهم", "ضروري", "أساسي"),
            iraqi = listOf("كلش مهم", "لازم"),
            dialects = listOf("ضروري", "لازم"),
            similar = listOf("حيوي", "جوهري", "مؤثر"),
            english = "important",
            englishSimilar = listOf("essential", "necessary")
        ),
        DialectConcept(
            id = "possible",
            category = "فصحى ومعاني",
            msa = listOf("ممكن", "محتمل", "متاح"),
            iraqi = listOf("يصير", "معقولة"),
            dialects = listOf("يمدي", "يصير", "ينفع", "ممكن"),
            similar = listOf("جائز", "مستطاع", "وارد"),
            english = "possible",
            englishSimilar = listOf("maybe", "available")
        ),
        DialectConcept(
            id = "beautiful",
            category = "فصحى ومعاني",
            msa = listOf("جميل", "رائع", "بديع"),
            iraqi = listOf("حلو", "يخبل", "خرافي"),
            dialects = listOf("مزيان", "زوين", "قمر", "روعة"),
            similar = listOf("فاتن", "أنيق", "باهر"),
            english = "beautiful",
            englishSimilar = listOf("nice", "wonderful", "lovely")
        ),
        DialectConcept(
            id = "big_small",
            category = "فصحى ومعاني",
            msa = listOf("كبير", "ضخم", "واسع"),
            iraqi = listOf("جبير", "چبير", "كبير"),
            dialects = listOf("ضخم", "كبير", "عظيم"),
            similar = listOf("عريض", "طويل", "فسيح"),
            english = "big",
            englishSimilar = listOf("large", "huge")
        ),
        DialectConcept(
            id = "small",
            category = "فصحى ومعاني",
            msa = listOf("صغير", "دقيق", "قليل"),
            iraqi = listOf("زغير", "صغير", "زغيرون"),
            dialects = listOf("صغير", "صغيّر"),
            similar = listOf("ضئيل", "ناعم", "وجيز"),
            english = "small",
            englishSimilar = listOf("little", "tiny")
        ),
        DialectConcept(
            id = "new_old",
            category = "فصحى ومعاني",
            msa = listOf("جديد", "حديث", "معاصر"),
            iraqi = listOf("جديد", "باكيت"),
            dialects = listOf("جديد", "طازة"),
            western = listOf("مودرن", "نيو", "modern"),
            similar = listOf("مبتكر", "عصري", "متطور"),
            english = "new",
            englishSimilar = listOf("modern", "fresh")
        ),
        DialectConcept(
            id = "easy_hard",
            category = "فصحى ومعاني",
            msa = listOf("سهل", "بسيط", "يسير"),
            iraqi = listOf("سهل", "مي"),
            dialects = listOf("ساهل", "بسيط", "هين"),
            similar = listOf("واضح", "سلس", "مريح"),
            english = "easy",
            englishSimilar = listOf("simple", "smooth")
        ),
        DialectConcept(
            id = "hard",
            category = "فصحى ومعاني",
            msa = listOf("صعب", "شاق", "عسير"),
            iraqi = listOf("صعب", "ثكيل"),
            dialects = listOf("صعيب", "قاسي", "متعب"),
            similar = listOf("معقّد", "عصيب", "مرهق"),
            english = "hard",
            englishSimilar = listOf("difficult", "tough")
        ),
        DialectConcept(
            id = "correct_wrong",
            category = "فصحى ومعاني",
            msa = listOf("صحيح", "صواب", "دقيق"),
            iraqi = listOf("صح", "مضبوط"),
            dialects = listOf("صح", "تمام", "نيشان"),
            similar = listOf("سليم", "مؤكّد", "صادق"),
            english = "correct",
            englishSimilar = listOf("right", "accurate")
        ),
        DialectConcept(
            id = "message_details",
            category = "فصحى ومعاني",
            msa = listOf("رسالة", "تفاصيل", "معلومة"),
            iraqi = listOf("رسالة", "حجي", "سالفه"),
            dialects = listOf("مسج", "خبر", "تفاصيل"),
            western = listOf("مسج", "نوت", "message"),
            similar = listOf("محتوى", "بيان", "موضوع"),
            english = "message",
            englishSimilar = listOf("details", "note")
        ),
        DialectConcept(
            id = "success_luck",
            category = "فصحى ومعاني",
            msa = listOf("النجاح", "التوفيق", "بالتوفيق"),
            iraqi = listOf("الله يوفقك", "موفق", "بالتوفيق"),
            dialects = listOf("موفق", "بالتوفيق", "الله ييسر لك"),
            similar = listOf("الفلاح", "التفوق", "الإنجاز"),
            english = "Good luck",
            englishSimilar = listOf("success", "best wishes")
        )
    )

    private val normToConcepts: Map<String, List<DialectConcept>> by lazy {
        val map = HashMap<String, MutableList<DialectConcept>>(512)
        fun indexToken(raw: String, concept: DialectConcept) {
            val clean = raw.trim()
            if (clean.isEmpty()) return
            val norm = normalize(clean)
            if (norm.isEmpty()) return
            val list = map.getOrPut(norm) { ArrayList(2) }
            if (list.none { it.id == concept.id }) {
                list.add(concept)
            }
        }
        allConcepts.forEach { concept ->
            concept.msa.forEach { indexToken(it, concept) }
            concept.iraqi.forEach { indexToken(it, concept) }
            concept.dialects.forEach { indexToken(it, concept) }
            concept.western.forEach { indexToken(it, concept) }
            concept.similar.forEach { indexToken(it, concept) }
        }
        map
    }

    private val arToEnMap: Map<String, String> by lazy {
        val map = HashMap<String, String>(512)
        allConcepts.forEach { concept ->
            val en = concept.english.trim()
            if (en.isNotEmpty()) {
                (concept.msa + concept.iraqi + concept.dialects + concept.western + concept.similar).forEach { ar ->
                    val norm = normalize(ar)
                    if (norm.isNotEmpty() && !map.containsKey(norm)) {
                        map[norm] = en
                    }
                }
            }
        }
        map
    }

    private val enToConceptMap: Map<String, List<DialectConcept>> by lazy {
        val map = HashMap<String, MutableList<DialectConcept>>(256)
        allConcepts.forEach { concept ->
            val keys = buildList {
                add(concept.english.lowercase().trim())
                concept.englishSimilar.forEach { add(it.lowercase().trim()) }
            }
            keys.forEach { k ->
                if (k.isNotEmpty()) {
                    val list = map.getOrPut(k) { ArrayList(2) }
                    if (list.none { it.id == concept.id }) {
                        list.add(concept)
                    }
                }
            }
        }
        map
    }

    val allKnownLexiconWords: List<Pair<String, Int>> by lazy {
        val map = LinkedHashMap<String, Int>(1024)
        fun putWord(w: String, weight: Int) {
            val clean = w.trim()
            if (clean.length < 2 || clean.contains(' ')) return
            val existing = map[clean]
            if (existing == null || weight > existing) {
                map[clean] = weight
            }
        }
        allConcepts.forEach { c ->
            c.msa.forEach { putWord(it, 930) }
            c.iraqi.forEach { putWord(it, 915) }
            c.dialects.forEach { putWord(it, 890) }
            c.western.forEach {
                if (it.any { ch -> ch in '\u0600'..'\u06FF' }) {
                    putWord(it, 885)
                }
            }
            c.similar.forEach { putWord(it, 880) }
        }
        map.entries.map { it.key to it.value }
    }

    val allMsaSingleWords: List<String> by lazy {
        val set = LinkedHashSet<String>(512)
        allConcepts.forEach { c ->
            c.msa.forEach { if (!it.contains(' ')) set.add(it) }
            c.similar.forEach { if (!it.contains(' ')) set.add(it) }
        }
        set.toList()
    }

    val allDialectLookupKeys: Map<String, List<DialectConcept>> by lazy { normToConcepts }

    fun normalize(input: String): String {
        return ArabicNormalizer.normalize(input.replace(diacriticsRegex, ""))
    }

    fun findConcepts(tokenOrPhrase: String): List<DialectConcept> {
        val norm = normalize(tokenOrPhrase)
        if (norm.isEmpty()) return emptyList()
        return normToConcepts[norm].orEmpty()
    }

    fun findEnglishConcepts(enTokenOrPhrase: String): List<DialectConcept> {
        val lower = enTokenOrPhrase.trim().lowercase()
        if (lower.isEmpty()) return emptyList()
        return enToConceptMap[lower].orEmpty()
    }

    fun translateArabicToEnglish(tokenOrPhrase: String): String? {
        val norm = normalize(tokenOrPhrase)
        if (norm.isEmpty()) return null
        return arToEnMap[norm]
    }

    fun lookupDisplaySummary(word: String): DialectDisplaySummary? {
        val concepts = findConcepts(word)
        if (concepts.isEmpty()) return null
        val normInput = normalize(word)
        val msa = LinkedHashSet<String>()
        val similar = LinkedHashSet<String>()
        val others = LinkedHashSet<String>()
        val western = LinkedHashSet<String>()
        var en = ""

        concepts.forEach { c ->
            if (en.isEmpty()) en = c.english
            c.msa.forEach { if (normalize(it) != normInput) msa.add(it) }
            c.similar.forEach { if (normalize(it) != normInput) similar.add(it) }
            c.iraqi.forEach { if (normalize(it) != normInput) others.add(it) }
            c.dialects.forEach { if (normalize(it) != normInput) others.add(it) }
            c.western.forEach { if (normalize(it) != normInput) western.add(it) }
        }

        if (msa.isEmpty() && similar.isEmpty() && others.isEmpty() && western.isEmpty()) {
            return null
        }
        return DialectDisplaySummary(
            msa = msa.take(3),
            similar = similar.take(3),
            otherDialects = others.take(4),
            western = western.take(3),
            english = en
        )
    }

    fun filterConcepts(query: String, region: LexiconRegion): List<DialectConcept> {
        val q = query.trim()
        val normQ = normalize(q)
        return allConcepts.filter { concept ->
            val matchesRegion = when (region) {
                LexiconRegion.ALL -> true
                LexiconRegion.IRAQI -> concept.iraqi.isNotEmpty()
                LexiconRegion.OTHER_DIALECTS -> concept.dialects.isNotEmpty()
                LexiconRegion.WESTERN -> concept.western.isNotEmpty() || concept.category == "عبارات غربية"
                LexiconRegion.MSA -> concept.msa.isNotEmpty()
            }
            if (!matchesRegion) return@filter false
            if (q.isEmpty()) return@filter true

            concept.english.contains(q, ignoreCase = true) ||
                concept.englishSimilar.any { it.contains(q, ignoreCase = true) } ||
                concept.category.contains(q, ignoreCase = true) ||
                concept.msa.any { it.contains(q, ignoreCase = true) || normalize(it).contains(normQ) } ||
                concept.iraqi.any { it.contains(q, ignoreCase = true) || normalize(it).contains(normQ) } ||
                concept.dialects.any { it.contains(q, ignoreCase = true) || normalize(it).contains(normQ) } ||
                concept.western.any { it.contains(q, ignoreCase = true) || normalize(it).contains(normQ) } ||
                concept.similar.any { it.contains(q, ignoreCase = true) || normalize(it).contains(normQ) }
        }
    }
}
