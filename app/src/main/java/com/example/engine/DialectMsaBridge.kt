package com.example.engine

import com.example.data.repository.ArabicNormalizer

/**
 * High-accuracy Dialect-to-MSA bridge & text normalizer used BEFORE ML Kit neural translation
 * and by the offline translation engine.
 *
 * Converts Iraqi, Gulf, Levantine, Egyptian, and Maghrebi colloquial phrasing into clean
 * Modern Standard Arabic (MSA) so neural translation produces natural, accurate English
 * instead of mistranslating regional expressions.
 */
object DialectMsaBridge {

    private val whitespaceRegex = Regex("\\s+")
    private val diacriticsRegex = Regex("[\u064B-\u065F\u0670\u0640]")
    private val spaceBeforePunctEn = Regex("\\s+([,\\.\\?!:;\\)\\]])")
    private val spaceBeforePunctAr = Regex("\\s+([،؛\\.\\؟!:;\\)\\]])")
    private val multiSpaceRegex = Regex("[ \\t]{2,}")

    /**
     * Exact idiomatic expressions where curated translations are strictly more natural
     * than literal machine translation.
     */
    private val curatedArToEnIdioms: Map<String, String> by lazy {
        val raw = mapOf(
            "شكو ماكو" to "What's up?",
            "شلونك" to "How are you?",
            "شلونج" to "How are you?",
            "شلونكم" to "How are you all?",
            "شخبارك" to "How are you doing?",
            "شخباركم" to "How are you all doing?",
            "تدلل" to "You're very welcome",
            "على راسي" to "With pleasure",
            "عاشت ايدك" to "Well done",
            "عاشت ايديك" to "Well done",
            "فدوة لكلبك" to "Thank you so much",
            "رحم الله والديك" to "May God bless your parents",
            "الله وياك" to "Goodbye",
            "بلا زحمة" to "Excuse me, please",
            "ماكو مشكلة" to "No problem",
            "ميخالف" to "No problem",
            "دير بالك" to "Be careful",
            "ديربالك" to "Be careful",
            "يعطيك العافية" to "Thank you for your hard work",
            "الله يعطيك العافية" to "Thank you for your hard work",
            "صباح الورد" to "Good morning",
            "تصبح على خير" to "Good night",
            "وانت من اهله" to "Good night to you too",
            "ان شاء الله" to "God willing",
            "ما شاء الله" to "MashaAllah",
            "الحمد لله" to "Thank God",
            "الحمد لله على السلامة" to "Glad you are safe",
            "كل عام وانت بخير" to "Happy holiday",
            "رمضان كريم" to "Ramadan Kareem",
            "عيد مبارك" to "Eid Mubarak"
        )
        raw.entries.associate { normalizeKey(it.key) to it.value }
    }

    private val curatedEnToArIdioms: Map<String, String> = mapOf(
        "what's up" to "ما الأخبار؟",
        "whats up" to "ما الأخبار؟",
        "how's it going" to "كيف تسير الأمور؟",
        "hows it going" to "كيف تسير الأمور؟",
        "on my way" to "في طريقي",
        "i'm on my way" to "أنا في طريقي",
        "im on my way" to "أنا في طريقي",
        "be right back" to "سأعود حالاً",
        "take care" to "اعتنِ بنفسك",
        "no worries" to "لا تقلق",
        "never mind" to "لا يهم",
        "by the way" to "بالمناسبة",
        "as soon as possible" to "في أقرب وقت ممكن",
        "see you soon" to "أراك قريباً",
        "see you later" to "أراك لاحقاً",
        "see you tomorrow" to "أراك غداً",
        "have a nice day" to "أتمنى لك يوماً سعيداً",
        "have a good night" to "أتمنى لك ليلة سعيدة",
        "long time no see" to "لم أرك منذ وقت طويل",
        "thank you so much" to "شكراً جزيلاً لك",
        "you're welcome" to "على الرحب والسعة",
        "youre welcome" to "على الرحب والسعة",
        "excuse me" to "عذراً",
        "bless you" to "بارك الله فيك"
    )

    /**
     * Multi-word colloquial Arabic phrases -> clean Modern Standard Arabic.
     * Matched longest-first (up to 4 tokens).
     */
    private val multiWordDialectToMsa: Map<String, String> by lazy {
        val raw = mapOf(
            "شكو ماكو" to "ما الأخبار",
            "ما اريد اروح" to "لا أريد أن أذهب",
            "ما اريد اجي" to "لا أريد أن آتي",
            "ما اريد احجي" to "لا أريد أن أتحدث",
            "ما اريد اسوي" to "لا أريد أن أفعل",
            "ما اريد اكل" to "لا أريد أن آكل",
            "ما اريد انام" to "لا أريد أن أنام",
            "ما اريد" to "لا أريد",
            "ما رايد" to "لا أريد",
            "ما بدي" to "لا أريد",
            "ما ابغى" to "لا أريد",
            "مش عايز" to "لا أريد",
            "مش عاوز" to "لا أريد",
            "ما ادري" to "لا أعرف",
            "ما اعرف" to "لا أعرف",
            "مش عارف" to "لا أعرف",
            "ما بعرف" to "لا أعرف",
            "ما اكدر" to "لا أستطيع",
            "ما اقدر" to "لا أستطيع",
            "مش قادر" to "لا أستطيع",
            "ما عندي" to "ليس لدي",
            "ما عندك" to "ليس لديك",
            "ما عنده" to "ليس لديه",
            "ماكو مشكلة" to "لا توجد مشكلة",
            "ما في مشكلة" to "لا توجد مشكلة",
            "ما فيه مشكلة" to "لا توجد مشكلة",
            "ماكو شي" to "لا يوجد شيء",
            "ما في شي" to "لا يوجد شيء",
            "دير بالك" to "انتبه جيداً",
            "خلي بالك" to "انتبه جيداً",
            "رد بالك" to "انتبه جيداً",
            "عاشت ايدك" to "أحسنت",
            "عاشت ايديك" to "أحسنت",
            "الله وياك" to "مع السلامة",
            "بلا زحمة" to "من فضلك",
            "على كيفك" to "تمهل",
            "وره شوية" to "بعد قليل",
            "بعد شوية" to "بعد قليل",
            "بعد شوي" to "بعد قليل",
            "قبل شوية" to "قبل قليل",
            "قبل شوي" to "قبل قليل",
            "كلش زين" to "جيد جداً",
            "كلش حلو" to "جميل جداً",
            "كلش مهم" to "مهم جداً",
            "كلش تعبان" to "متعب جداً",
            "كلش كبير" to "كبير جداً",
            "كلش صغير" to "صغير جداً",
            "كلش غالي" to "غالٍ جداً",
            "كلش رخيص" to "رخيص جداً",
            "دا اروح" to "أنا ذاهب",
            "دا اجي" to "أنا قادم",
            "دا اشتغل" to "أنا أعمل",
            "دا اكل" to "أنا آكل",
            "دا احجي" to "أنا أتحدث",
            "دا ادرس" to "أنا أدرس",
            "دا اسوي" to "أنا أفعل",
            "دا انتظر" to "أنا أنتظر",
            "اريد اروح" to "أريد أن أذهب",
            "اريد اجي" to "أريد أن آتي",
            "اريد اشوفك" to "أريد أن أراك",
            "اريد احجي" to "أريد أن أتحدث",
            "اريد اكل" to "أريد أن آكل",
            "اريد انام" to "أريد أن أنام",
            "اريد اشتري" to "أريد أن أشتري",
            "وين رايح" to "إلى أين تذهب",
            "وين جنت" to "أين كنت",
            "وين انت" to "أين أنت",
            "وين صاير" to "أين يقع",
            "شوكت تجي" to "متى تأتي",
            "شوكت تروح" to "متى تذهب",
            "شوكت نطلع" to "متى نخرج",
            "شكد السعر" to "كم السعر",
            "شكد عمرك" to "كم عمرك",
            "شكد الساعة" to "كم الساعة",
            "شنو اسمك" to "ما اسمك",
            "شنو رايك" to "ما رأيك",
            "شنو صار" to "ماذا حدث",
            "شنو السالفة" to "ما الأمر",
            "شنو السبب" to "ما السبب",
            "شنو تريد" to "ماذا تريد",
            "ليش هيج" to "لماذا هكذا",
            "ليش لا" to "لماذا لا",
            "منو هذا" to "من هذا",
            "منو انت" to "من أنت",
            "ممنون منك" to "شكراً لك",
            "صب لي" to "اسكب لي",
            "دز لي" to "أرسل لي",
            "جيب لي" to "أحضر لي",
            "كول لي" to "قل لي",
            "احجي لي" to "أخبرني",
            "وية بعض" to "معاً",
            "مع بعض" to "معاً",
            "ان شاء الله" to "إن شاء الله",
            "ما شاء الله" to "ما شاء الله",
            "الحمد لله" to "الحمد لله",
            "في امان الله" to "في أمان الله",
            "تعبان شوية" to "متعب قليلاً",
            "مشتاقلك هواية" to "أشتاق إليك كثيراً"
        )
        raw.entries.associate { normalizeKey(it.key) to it.value }
    }

    /**
     * Single-token colloquial dialect -> clean MSA.
     * Carefully curated so pure MSA words are NEVER altered.
     */
    private val singleWordDialectToMsa: Map<String, String> by lazy {
        val raw = mapOf(
            // Time & adverbs
            "هسه" to "الآن",
            "هسة" to "الآن",
            "هساع" to "الآن",
            "الحين" to "الآن",
            "هلق" to "الآن",
            "هلأ" to "الآن",
            "دلوقتي" to "الآن",
            "دابا" to "الآن",
            "باجر" to "غداً",
            "بكرة" to "غداً",
            "بكرا" to "غداً",
            "غدوة" to "غداً",
            "البارحة" to "أمس",
            "البارحه" to "أمس",
            "امبارح" to "أمس",
            "إمبارح" to "أمس",
            "بعدين" to "لاحقاً",
            "كلش" to "جداً",
            "هواية" to "كثيراً",
            "هواي" to "كثيراً",
            "وايد" to "كثيراً",
            "كتير" to "كثيراً",
            "أوي" to "جداً",
            "بزاف" to "كثيراً",
            "برشا" to "كثيراً",
            "شوية" to "قليلاً",
            "شوي" to "قليلاً",
            "همين" to "أيضاً",
            "همينة" to "أيضاً",
            "كمان" to "أيضاً",
            "برضو" to "أيضاً",
            "هيج" to "هكذا",
            "هيجي" to "هكذا",
            "هيك" to "هكذا",
            "كده" to "هكذا",
            "هنانة" to "هنا",
            "هون" to "هنا",
            "هناك" to "هناك",

            // Questions & function words
            "شلونك" to "كيف حالك",
            "شلونج" to "كيف حالك",
            "شلونكم" to "كيف حالكم",
            "كيفك" to "كيف حالك",
            "ازيك" to "كيف حالك",
            "شخبارك" to "ما أخبارك",
            "شخباركم" to "ما أخباركم",
            "شلون" to "كيف",
            "ازاي" to "كيف",
            "كيفاش" to "كيف",
            "شنو" to "ماذا",
            "شنهو" to "ماذا",
            "شكو" to "ماذا يوجد",
            "شو" to "ماذا",
            "ايش" to "ماذا",
            "وش" to "ماذا",
            "ليش" to "لماذا",
            "ليه" to "لماذا",
            "علاش" to "لماذا",
            "وين" to "أين",
            "وينك" to "أين أنت",
            "وينج" to "أين أنتِ",
            "فين" to "أين",
            "فينك" to "أين أنت",
            "شوكت" to "متى",
            "يمتى" to "متى",
            "امتى" to "متى",
            "شكد" to "كم",
            "شگد" to "كم",
            "قديش" to "كم",
            "شحال" to "كم",
            "منو" to "من",
            "مين" to "من",
            "اكو" to "يوجد",
            "أكو" to "يوجد",
            "ماكو" to "لا يوجد",
            "مفيش" to "لا يوجد",
            "مو" to "ليس",
            "مش" to "ليس",
            "لعد" to "إذن",
            "چا" to "إذن",
            "يم" to "بجانب",
            "يمي" to "عندي",
            "يمك" to "عندك",
            "وية" to "مع",
            "وياك" to "معك",
            "وياي" to "معي",
            "وياه" to "معه",
            "وياهم" to "معهم",
            "سوة" to "معاً",
            "سوا" to "معاً",

            // High-frequency Iraqi / Arab verbs
            "اروح" to "أذهب",
            "أروح" to "أذهب",
            "تروح" to "تذهب",
            "يروح" to "يذهب",
            "نروح" to "نذهب",
            "روح" to "اذهب",
            "رايح" to "ذاهب",
            "رايحة" to "ذاهبة",
            "رحت" to "ذهبت",
            "رحنا" to "ذهبنا",
            "اجي" to "آتي",
            "تجي" to "تأتي",
            "يجي" to "يأتي",
            "نجي" to "نأتي",
            "جيت" to "جئت",
            "جينا" to "جئنا",
            "تعا" to "تعال",
            "اشوف" to "أرى",
            "تشوف" to "ترى",
            "يشوف" to "يرى",
            "نشوف" to "نرى",
            "اشوفك" to "أراك",
            "شفت" to "رأيت",
            "شفتك" to "رأيتك",
            "شوف" to "انظر",
            "شوفني" to "أرني",
            "راويني" to "أرني",
            "وريني" to "أرني",
            "باوع" to "انظر",
            "احجي" to "أتكلم",
            "احچي" to "أتكلم",
            "تحجي" to "تتكلم",
            "يحجي" to "يتكلم",
            "نحجي" to "نتكلم",
            "حجيت" to "تكلمت",
            "احكي" to "أتكلم",
            "سولف" to "تحدث",
            "اكلك" to "أقول لك",
            "أكلك" to "أقول لك",
            "اگلك" to "أقول لك",
            "اقلك" to "أقول لك",
            "بقلك" to "أقول لك",
            "كتلك" to "قلت لك",
            "گتلك" to "قلت لك",
            "قلتلك" to "قلت لك",
            "كول" to "قل",
            "گول" to "قل",
            "كلي" to "قل لي",
            "گلي" to "قل لي",
            "قلي" to "قل لي",
            "اكول" to "أقول",
            "دز" to "أرسل",
            "دزلي" to "أرسل لي",
            "ادزلك" to "أرسل لك",
            "دزيت" to "أرسلت",
            "دزيتلك" to "أرسلت لك",
            "ابعتلي" to "أرسل لي",
            "بعتلك" to "أرسلت لك",
            "طرشلي" to "أرسل لي",
            "خابرني" to "اتصل بي",
            "دكلي" to "اتصل بي",
            "اخابر" to "أتصل",
            "اخابرك" to "أتصل بك",
            "نخابرك" to "نتصل بك",
            "خابرتك" to "اتصلت بك",
            "جيب" to "أحضر",
            "جيبلي" to "أحضر لي",
            "جبلي" to "أحضر لي",
            "هات" to "أحضر",
            "جبت" to "أحضرت",
            "اريد" to "أريد",
            "رايد" to "أريد",
            "ابغى" to "أريد",
            "بدي" to "أريد",
            "عايز" to "أريد",
            "عاوز" to "أريد",
            "ماريد" to "لا أريد",
            "مااريد" to "لا أريد",
            "اكدر" to "أستطيع",
            "أكدر" to "أستطيع",
            "تكدر" to "تستطيع",
            "يكدر" to "يستطيع",
            "نكدر" to "نستطيع",
            "ماكدر" to "لا أستطيع",
            "ادري" to "أعلم",
            "مادري" to "لا أعلم",
            "ماعرف" to "لا أعرف",
            "ماعندي" to "ليس لدي",
            "اسوي" to "أفعل",
            "تسوي" to "تفعل",
            "يسوي" to "يفعل",
            "نسوي" to "نفعل",
            "سويت" to "فعلت",
            "شتسوي" to "ماذا تفعل",
            "مسوي" to "فعل",
            "اكعد" to "اجلس",
            "كاعد" to "جالس",
            "گاعد" to "جالس",
            "قاعد" to "جالس",
            "كوم" to "انهض",
            "گوم" to "انهض",
            "اوكف" to "توقف",
            "اوگف" to "توقف",
            "استنى" to "انتظر",
            "عوف" to "اترك",
            "عوفه" to "اتركه",
            "عوفني" to "اتركني",
            "سيبه" to "اتركه",
            "وديني" to "أوصلني",
            "وصلني" to "أوصلني",
            "صبلي" to "اسكب لي",
            "ديرلي" to "اسكب لي",
            "انجب" to "اصمت",
            "انچب" to "اصمت",
            "خلص" to "انتهى",
            "خلصت" to "انتهيت",
            "خلاص" to "انتهى",
            "كملت" to "أتممت",
            "انطيني" to "أعطني",
            "انطي" to "أعطِ",
            "نطيت" to "أعطيت",
            "اخذ" to "آخذ",
            "اخذت" to "أخذت",
            "جنت" to "كنت",
            "جان" to "كان",
            "جانت" to "كانت",
            "جنا" to "كنا",
            "جانو" to "كانوا",
            "صار" to "أصبح",
            "يصير" to "يمكن",
            "مايصير" to "لا يمكن",
            "لازم" to "يجب",
            "محتاج" to "أحتاج",
            "مشتاقلك" to "أشتاق إليك",
            "اشتقتلك" to "أشتاق إليك",
            "واحشني" to "أشتاق إليك",
            "بحبك" to "أحبك",
            "احبك" to "أحبك",
            "امشي" to "أمشي",
            "اطلع" to "أخرج",
            "نطلع" to "نخرج",
            "طلعت" to "خرجت",
            "ارجع" to "أعود",
            "نرجع" to "نعود",
            "رجعت" to "عدت",
            "اقرا" to "أقرأ",
            "انام" to "أنام",
            "نايم" to "نائم",
            "كعدت" to "استيقظت",

            // Nouns, adjectives & daily life
            "زين" to "جيد",
            "خوش" to "جيد",
            "منيح" to "جيد",
            "كويس" to "جيد",
            "مزيان" to "جيد",
            "حلو" to "جميل",
            "يخبل" to "رائع",
            "جبير" to "كبير",
            "چبير" to "كبير",
            "زغير" to "صغير",
            "تعبان" to "متعب",
            "هلكان" to "مرهق",
            "فرحان" to "سعيد",
            "مبسوط" to "سعيد",
            "مكيف" to "سعيد",
            "ضايج" to "منزعج",
            "زعلان" to "حزين",
            "جوعان" to "جائع",
            "شغل" to "عمل",
            "شغلة" to "أمر",
            "بالشغل" to "في العمل",
            "للشغل" to "إلى العمل",
            "بشغلي" to "في عملي",
            "بالبيت" to "في البيت",
            "للبيت" to "إلى البيت",
            "للمستشفى" to "إلى المستشفى",
            "للمدرسة" to "إلى المدرسة",
            "للجامعة" to "إلى الجامعة",
            "للسوق" to "إلى السوق",
            "للمطار" to "إلى المطار",
            "للمطعم" to "إلى المطعم",
            "بالطريق" to "في الطريق",
            "فلوس" to "نقود",
            "مصاري" to "نقود",
            "غراض" to "أغراض",
            "مسواك" to "تسوق",
            "مسواگ" to "تسوق",
            "مي" to "ماء",
            "ماي" to "ماء",
            "مويه" to "ماء",
            "چاي" to "شاي",
            "كهوة" to "قهوة",
            "صمون" to "خبز",
            "تمن" to "أرز",
            "مركة" to "مرق",
            "زلاطة" to "سلطة",
            "زلمة" to "رجل",
            "خوي" to "أخي",
            "صاحبي" to "صديقي",
            "كلبي" to "قلبي",
            "گلبي" to "قلبي",
            "صدك" to "حقاً",
            "صدگ" to "حقاً",
            "عنجد" to "حقاً",
            "بجد" to "حقاً",
            "كافي" to "يكفي",
            "ميخالف" to "لا بأس",
            "معلش" to "لا بأس",
            "ممنون" to "شكراً",
            "يسلمو" to "شكراً",
            "عفية" to "أحسنت",
            "يمعود" to "من فضلك",
            "تكفى" to "من فضلك",
            "بليز" to "من فضلك",
            "سوري" to "آسف",
            "ثانكس" to "شكراً",
            "هلو" to "مرحباً",
            "هلاو" to "مرحباً",
            "هلا" to "مرحباً",
            "باي" to "وداعاً",
            "اوكي" to "حسناً",
            "ماشي" to "حسناً",
            "اي" to "نعم",
            "أيوا" to "نعم",
            "موبايل" to "هاتف",
            "تلفون" to "هاتف",
            "لابتوب" to "حاسوب محمول",
            "باسورد" to "كلمة المرور",
            "ايميل" to "بريد إلكتروني",
            "دليفري" to "توصيل",
            "حجي" to "كلام",
            "سالفه" to "موضوع",
            "سالفة" to "موضوع",
            "خطية" to "مسكين"
        )
        raw.entries.associate { normalizeKey(it.key) to it.value }
    }

    private val drinkContextWords = setOf(
        "اشرب", "أشرب", "صبلي", "صب", "اسكب", "كوب", "استكان", "اريد", "أريد", "جيب", "أحضر", "مع"
    )

    private val futureVerbPrefixes = setOf('ا', 'أ', 'ت', 'ي', 'ن')

    private val msaSingleSet: Set<String> by lazy {
        DialectSynonymCatalog.allMsaSingleWords.mapTo(HashSet(512)) { normalizeKey(it) }
    }

    fun warmUp() {
        curatedArToEnIdioms.size
        multiWordDialectToMsa.size
        singleWordDialectToMsa.size
        msaSingleSet.size
    }

    fun curatedDirectTranslation(text: String, direction: TranslationDirection): String? {
        val clean = text.trim()
        if (clean.isEmpty() || clean.contains('\n')) return null
        return when (direction) {
            TranslationDirection.AR_TO_EN -> {
                val stripped = clean.trimEnd('؟', '?', '!', '.', '،')
                curatedArToEnIdioms[normalizeKey(stripped)]
            }
            TranslationDirection.EN_TO_AR -> {
                val stripped = clean.lowercase().trimEnd('?', '!', '.', ',')
                curatedEnToArIdioms[stripped]
            }
        }
    }

    /**
     * Repairs run-on glued words (e.g. "هسهاروحللمستشفى" -> "هسه اروح للمستشفى"
     * or "howareyoutoday" -> "how are you today") while leaving normal text untouched.
     */
    fun repairGluedText(text: String, direction: TranslationDirection): String {
        val isArabic = direction == TranslationDirection.AR_TO_EN
        return text.split('\n').joinToString("\n") { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@joinToString ""
            val tokens = trimmed.split(whitespaceRegex)
            tokens.joinToString(" ") { raw ->
                val leading = raw.takeWhile { it in "(\"«'[" }
                val trailing = raw.takeLastWhile { it in "،؟.,!:;)\"»']" }
                val core = raw.substring(leading.length, (raw.length - trailing.length).coerceAtLeast(leading.length))
                val minLen = if (isArabic) 7 else 8
                if (core.length >= minLen && core.all { ch ->
                        if (isArabic) ch in '\u0600'..'\u06FF' else ch in 'a'..'z' || ch in 'A'..'Z'
                    }
                ) {
                    val segmented = RunOnSentenceSegmenter.segment(core, isArabic = isArabic)
                        .firstOrNull()
                        ?.spacedText
                    if (segmented != null && segmented.contains(' ')) {
                        leading + segmented + trailing
                    } else {
                        raw
                    }
                } else {
                    raw
                }
            }
        }
    }

    /**
     * Converts colloquial Arabic (Iraqi, Gulf, Levantine, Egyptian, Maghrebi) into
     * clean Modern Standard Arabic while preserving punctuation, emojis, numbers, and line breaks.
     */
    fun toStandardArabic(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed.split('\n').joinToString("\n") { line ->
            convertLineToMsa(line)
        }
    }

    private fun convertLineToMsa(line: String): String {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return ""
        val tokens = trimmed.split(whitespaceRegex)
        val out = ArrayList<String>(tokens.size + 4)
        var i = 0
        while (i < tokens.size) {
            var matchedMulti = false
            val maxSpan = minOf(4, tokens.size - i)
            for (span in maxSpan downTo 2) {
                val lastRaw = tokens[i + span - 1]
                val firstRaw = tokens[i]
                val leading = firstRaw.takeWhile { it in "(\"«'[" }
                val trailing = lastRaw.takeLastWhile { it in "،؟.,!:;)\"»']" }
                val candidate = tokens.subList(i, i + span).joinToString(" ")
                    .trim('(', '"', '«', '\'', '[', '،', '؟', '.', ',', '!', ':', ';', ')', '»', ']')
                val hit = multiWordDialectToMsa[normalizeKey(candidate)]
                if (hit != null) {
                    out.add(leading + hit + trailing)
                    i += span
                    matchedMulti = true
                    break
                }
            }
            if (matchedMulti) continue

            val raw = tokens[i]
            val leading = raw.takeWhile { it in "(\"«'[" }
            val trailing = raw.takeLastWhile { it in "،؟.,!:;)\"»']" }
            val core = raw.substring(leading.length, (raw.length - trailing.length).coerceAtLeast(leading.length))
            val norm = normalizeKey(core)

            if (core.isEmpty()) {
                out.add(raw)
                i++
                continue
            }

            // Context-aware disambiguation for "جاي" (tea vs coming) and "راح" (will vs went)
            if (norm == "جاي") {
                val prevNorm = if (i > 0) normalizeKey(tokens[i - 1].trim('،', '؟', '.', '!')) else ""
                val replacement = if (prevNorm in drinkContextWords) "شاي" else "قادم"
                out.add(leading + replacement + trailing)
                i++
                continue
            }
            if (norm == "راح") {
                val nextCore = if (i + 1 < tokens.size) {
                    tokens[i + 1].trim('،', '؟', '.', '!', '"', '\'')
                } else ""
                val nextFirst = nextCore.firstOrNull()
                val replacement = if (nextCore.length >= 3 && nextFirst != null && nextFirst in futureVerbPrefixes) {
                    "سوف"
                } else {
                    "ذهب"
                }
                out.add(leading + replacement + trailing)
                i++
                continue
            }

            val mapped = singleWordDialectToMsa[norm] ?: run {
                // Only fall back to DialectSynonymCatalog if the token isn't already a standard MSA word
                if (norm !in msaSingleSet) {
                    val concept = DialectSynonymCatalog.findConcepts(core).firstOrNull()
                    val isDialectTerm = concept != null && (
                        concept.iraqi.any { normalizeKey(it) == norm } ||
                            concept.dialects.any { normalizeKey(it) == norm }
                        )
                    if (isDialectTerm) concept.msa.firstOrNull() else null
                } else null
            }

            if (mapped != null) {
                out.add(leading + mapped + trailing)
            } else {
                out.add(raw)
            }
            i++
        }
        return out.joinToString(" ")
    }

    /**
     * Cleans spacing, punctuation, and formatting after neural or offline translation.
     */
    fun postProcessTranslation(text: String, direction: TranslationDirection): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed.split('\n').joinToString("\n") { line ->
            val cleanedSpaces = multiSpaceRegex.replace(line.trim(), " ")
            when (direction) {
                TranslationDirection.AR_TO_EN -> {
                    spaceBeforePunctEn.replace(cleanedSpaces, "$1")
                        .replace(" ,", ",")
                        .replace(" ?", "?")
                        .replace(" !", "!")
                        .replace(" .", ".")
                }
                TranslationDirection.EN_TO_AR -> {
                    spaceBeforePunctAr.replace(cleanedSpaces, "$1")
                        .replace(" ?", "؟")
                        .replace(" ,", "،")
                }
            }
        }
    }

    private fun normalizeKey(token: String): String {
        return ArabicNormalizer.normalize(token.replace(diacriticsRegex, "").trim())
    }
}
