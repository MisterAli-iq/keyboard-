package com.example.engine

import com.example.data.repository.ArabicNormalizer
import kotlin.math.min

/**
 * Smart bilingual (Arabic MSA + Iraqi dialect + English) word-to-emoji suggestion engine.
 *
 * Ranks candidate emojis by combining:
 * 1. Learned per-word user emoji preferences (`wordEmojiUsage`)
 * 2. Multi-word phrase & sentence mood context
 * 3. Rich curated Arabic/Iraqi/English semantic concept groups with morphological stem matching
 * 4. Full [EmojiCatalog] bilingual keyword index
 * 5. Personalized user emoji frequency & recency (`emojiUsageCounts` + `recentEmojis`)
 * 6. User skin-tone variant preferences ([EmojiSkinToneHelper])
 *
 * Always produces up to 2 crisp `<word> <emoji>` suggestions placed at the front of the
 * suggestion strip (right after any exact text shortcut).
 */
object SmartEmojiSuggestionEngine {

    private data class SemanticGroup(
        val keywords: List<String>,
        val emojis: List<String>
    )

    private data class PhraseRule(
        val phraseNormalized: String,
        val emojis: List<String>
    )

    // Curated high-precision semantic groups covering Arabic MSA, Iraqi dialect, and English
    private val semanticGroups: List<SemanticGroup> = listOf(
        // Love, Affection & Iraqi Warmth
        SemanticGroup(
            keywords = listOf(
                "حب", "احب", "احبك", "احبه", "احبها", "احبكم", "حبيب", "حبيبي", "حبيبتي", "حبي",
                "عشق", "اعشق", "اعشقك", "قلب", "قلبي", "عمري", "روحي", "حياتي", "فدوه", "فديت",
                "فديتك", "غالي", "غاليه", "مشتاق", "مشتاقلك", "مشتاقلج", "اشتقت", "اشتياق", "ولهان",
                "ياقلبي", "ياعمري", "ياروحي", "بوسه", "حضن", "عناق", "احضان", "محبه", "حنان",
                "love", "lovely", "lover", "babe", "baby", "darling", "sweetheart", "heart", "miss",
                "crush", "adore", "kiss", "hug", "romance", "romantic", "dear", "honey"
            ),
            emojis = listOf("❤️", "🥰", "🫶", "😍", "💕", "🫂", "😘", "🥹", "🤍")
        ),
        // Greetings & Social Warmth (MSA + Iraqi)
        SemanticGroup(
            keywords = listOf(
                "سلام", "مرحبا", "اهلا", "اهلين", "هلا", "هلو", "هلوو", "شلون", "شلونك", "شلونج",
                "شلونكم", "شخبار", "شخبارك", "شخباركم", "شكو", "ماكو", "عيني", "خويه", "خويي",
                "ضلعي", "ورد", "غلاي", "منور", "منوره", "نورت", "نورتي", "يا هلا", "حياك", "حياكم",
                "hello", "hi", "hey", "welcome", "greetings", "sup", "howdy"
            ),
            emojis = listOf("😊", "👋", "🌹", "✨", "🫶", "🤗", "😄")
        ),
        // Morning & Sunrise
        SemanticGroup(
            keywords = listOf(
                "صباح", "صباحو", "صباحكم", "صباحك", "صبح", "شروق", "فجر", "ريوك", "فطور",
                "morning", "sunrise", "dawn", "breakfast"
            ),
            emojis = listOf("☀️", "🌹", "🌅", "✨", "☕", "😊")
        ),
        // Evening, Night & Sleep
        SemanticGroup(
            keywords = listOf(
                "مساء", "مساكم", "مسائكم", "ليل", "ليله", "تصبح", "تصبحون", "نوم", "نايم", "نايمه",
                "نعسان", "نعسانه", "انام", "غفوه", "احلام", "سهر", "سهران", "قمر",
                "evening", "night", "goodnight", "sleep", "sleepy", "dream", "moon", "bed"
            ),
            emojis = listOf("🌙", "✨", "😴", "🌟", "💤", "🌃")
        ),
        // Gratitude & Appreciation
        SemanticGroup(
            keywords = listOf(
                "شكر", "شكرا", "مشكور", "مشكوره", "مشكورين", "يسلمو", "تسلم", "تسلمين", "تسلمون",
                "عافيه", "عاشت", "ايدك", "ايدج", "ايديكم", "ممنون", "ممنونه", "يعطيك", "ربي يحفظك",
                "عفوا", "تقدير", "امتنان", "الله يبارك", "جزاك",
                "thank", "thanks", "thx", "ty", "appreciate", "grateful", "cheers", "blessed"
            ),
            emojis = listOf("🙏", "🌹", "❤️", "🫶", "😊", "✨", "🤲")
        ),
        // Apologies & Politeness
        SemanticGroup(
            keywords = listOf(
                "اسف", "اسفه", "اعتذر", "اعتذار", "اعذرني", "سامحني", "معذره", "عذرا", "السموحه",
                "خطا", "غلطت", "sorry", "apologize", "apology", "forgive", "oops", "my bad"
            ),
            emojis = listOf("🙏", "😔", "🥺", "💐", "🤍")
        ),
        // Prayers, Blessings & Faith
        SemanticGroup(
            keywords = listOf(
                "الله", "الحمدلله", "حمدلله", "سبحان", "استغفر", "ماشاء", "مشاء", "انشاء", "يارب",
                "ربي", "دعاء", "ادعي", "امين", "جمعه", "مباركه", "رمضان", "عيد", "صلاه", "قران",
                "مكه", "مسجد", "جامع", "رحمه", "يرحم", "بركه", "توفيق", "تقبل", "حسبي",
                "allah", "pray", "prayer", "bless", "blessing", "ramadan", "eid", "amen", "inshallah", "mashallah"
            ),
            emojis = listOf("🤲", "✨", "🤍", "🕌", "🌙", "🙏", "❤️")
        ),
        // Celebrations, Congratulations & Success
        SemanticGroup(
            keywords = listOf(
                "مبروك", "مبارك", "تهنئه", "نجاح", "ناجح", "ناجحه", "تخرج", "خريج", "حفله", "احتفال",
                "ميلاد", "زواج", "عرس", "خطوبه", "فوز", "فزنا", "بطل", "بطله", "كفو", "اسطوره",
                "هديه", "هدايا", "مفاجاه", "عقبال", "تستاهل", "تستاهلين",
                "congrats", "congratulations", "birthday", "party", "celebrate", "graduation",
                "wedding", "winner", "win", "won", "trophy", "champion", "gift", "surprise", "success"
            ),
            emojis = listOf("🎉", "🥳", "🎊", "👏", "🏆", "🎂", "✨", "❤️")
        ),
        // Laughter, Fun & Jokes
        SemanticGroup(
            keywords = listOf(
                "ضحك", "اضحك", "مضحك", "ضحكت", "ضحكتني", "نكته", "شقا", "مزح", "مزاح", "ونسه",
                "يموت", "خرب", "فطست", "ههه", "هههه", "ههههه", "هههههه", "هعهع", "ككك",
                "lol", "lmao", "rofl", "haha", "hahaha", "hehe", "funny", "hilarious", "joke", "laugh"
            ),
            emojis = listOf("😂", "🤣", "😆", "😄", "😁", "💀")
        ),
        // Fire, Cool, Amazing & Iraqi Praise
        SemanticGroup(
            keywords = listOf(
                "نار", "حريقه", "رهيب", "خرافي", "يخبل", "يجنن", "روعه", "ممتاز", "رائع", "فخم",
                "فخامه", "تحفه", "اسطوري", "حلو", "حلوه", "جميل", "جميله", "اناقه", "كشخه", "قوي",
                "مبدع", "ابداع", "عظيم", "ذوق", "راقي", "عسل", "قمر",
                "fire", "lit", "awesome", "amazing", "cool", "epic", "great", "perfect", "best",
                "gorgeous", "beautiful", "stunning", "wow", "brilliant", "legend", "boss", "goat"
            ),
            emojis = listOf("🔥", "✨", "😍", "👏", "💯", "🤩", "😎", "🌹")
        ),
        // Happiness & Positive Mood
        SemanticGroup(
            keywords = listOf(
                "فرح", "فرحان", "فرحانه", "سعيد", "سعيده", "سعاده", "مبسوط", "مبسوطه", "مرتاح",
                "متونس", "متونسه", "تمام", "بخير", "الحمد", "زين", "زينه", "ماشي الحال", "طيب", "امور",
                "تفاؤل", "امل", "ابتسامه", "ابتسم",
                "happy", "glad", "joy", "cheerful", "excited", "smile", "smiling", "good", "nice", "fine", "wonderful"
            ),
            emojis = listOf("😊", "😄", "✨", "🥰", "😁", "🙌", "❤️")
        ),
        // Sadness, Boredom & Iraqi "ضايج / مقهور"
        SemanticGroup(
            keywords = listOf(
                "حزن", "حزين", "حزينه", "زعلان", "زعلانه", "زعل", "ضايج", "ضايجه", "ضوجه", "طفش",
                "طفشان", "ملل", "ملان", "مقهور", "قهر", "بكي", "بكاء", "ابجي", "ابكي", "دموع",
                "وحيد", "وحده", "تعبان نفسيا", "مكسور", "ضيق", "هموم", "اسفاه", "حرامات", "يا حسافه",
                "sad", "unhappy", "cry", "crying", "tears", "bored", "lonely", "upset", "depressed", "heartbroken", "miss"
            ),
            emojis = listOf("😔", "😢", "😭", "💔", "😒", "🥺", "😮‍💨")
        ),
        // Tiredness, Exhaustion & Illness
        SemanticGroup(
            keywords = listOf(
                "تعب", "تعبان", "تعبانه", "مرهق", "مرهقه", "ارهاق", "هلكت", "هلكان", "منهك",
                "مريض", "مريضه", "مرض", "وجع", "الم", "صداع", "راس", "مستشفى", "دكتور", "طبيب",
                "دواء", "علاج", "زكام", "حمى", "سخونه", "صحه", "سلامتك", "ما تشوف شر",
                "tired", "exhausted", "fatigue", "sick", "ill", "fever", "headache", "pain", "hospital", "doctor", "medicine"
            ),
            emojis = listOf("😮‍💨", "😴", "🤒", "🤕", "💊", "🩺", "🙏")
        ),
        // Anger, Frustration & Shock
        SemanticGroup(
            keywords = listOf(
                "عصبي", "عصبيه", "معصب", "معصبه", "غضب", "غاضب", "منرفز", "نرفزه", "مزعج", "انزعاج",
                "كره", "اكره", "مستفز", "قرف", "شعور سيء", "مصدوم", "صدمه", "معقول", "مستحيل",
                "angry", "mad", "furious", "annoyed", "annoying", "hate", "shocked", "wtf", "omg", "crazy"
            ),
            emojis = listOf("😡", "😤", "😠", "🤯", "😱", "🙄")
        ),
        // Fear, Worry & Thinking / Questions
        SemanticGroup(
            keywords = listOf(
                "خوف", "خايف", "خايفه", "رعب", "قلق", "قلقان", "متوتر", "توتر", "حيره", "محتار",
                "افكر", "تفكير", "تعتقد", "مدري", "ما ادري", "ليش", "لماذا", "شنو", "وين", "يمته", "كيف",
                "scared", "afraid", "fear", "worried", "nervous", "anxious", "think", "thinking", "wonder", "confused", "why", "hmm"
            ),
            emojis = listOf("🤔", "😰", "😟", "😬", "🧐", "❓")
        ),
        // Agreement, Confirmation & Readiness (MSA + Iraqi)
        SemanticGroup(
            keywords = listOf(
                "نعم", "اي", "ايوه", "اوكي", "اوك", "ماشي", "حاضر", "ابشر", "تدلل", "صار", "تم",
                "موافق", "صح", "صحيح", "اكيد", "طبعا", "بالتاكيد", "مضبوط", "تماما", "يلا", "هيا",
                "yes", "yeah", "yep", "ok", "okay", "sure", "done", "agreed", "deal", "right", "correct", "yep", "ready"
            ),
            emojis = listOf("👍", "👌", "✅", "🤝", "💯", "🙌")
        ),
        // Refusal / No / Stop
        SemanticGroup(
            keywords = listOf(
                "لا", "كلا", "ابدا", "مستحيل", "ممنوع", "توقف", "كافي", "غلط", "خطا", "رفض",
                "no", "nope", "never", "stop", "wrong", "cancel", "nope"
            ),
            emojis = listOf("❌", "🙅", "🚫", "✋", "👎")
        ),
        // Coffee, Tea & Drinks
        SemanticGroup(
            keywords = listOf(
                "قهوه", "كوفي", "نسكافيه", "اسبريسو", "لاتيه", "كابتشينو", "شاي", "جاي", "استكان",
                "عصير", "ماء", "مي", "ماي", "مشروب", "بارد", "حليب", "كافيه", "مقهى",
                "coffee", "cafe", "latte", "espresso", "tea", "chai", "drink", "juice", "water", "milk"
            ),
            emojis = listOf("☕", "🍵", "🧋", "🥤", "🤎", "😋")
        ),
        // Food, Iraqi Dishes & Hunger
        SemanticGroup(
            keywords = listOf(
                "اكل", "طعام", "جوع", "جوعان", "جوعانه", "غداء", "غدا", "عشاء", "عشا", "وجبه", "مطعم",
                "بيتزا", "برغر", "برجر", "شاورما", "كباب", "دولمه", "مسكوف", "برياني", "قوزي", "فلافل",
                "دجاج", "لحم", "سمك", "كيك", "كيكه", "حلى", "حلويات", "شوكولاته", "ايسكريم", "فواكه",
                "لذيذ", "زاكي", "طبخ", "مطبخ",
                "food", "eat", "eating", "hungry", "lunch", "dinner", "pizza", "burger", "shawarma",
                "kebab", "chicken", "meat", "cake", "chocolate", "sweet", "dessert", "yummy", "delicious", "cook"
            ),
            emojis = listOf("🍽️", "😋", "🍕", "🍔", "🥙", "🍰", "🤤", "🔥")
        ),
        // Weather & Nature
        SemanticGroup(
            keywords = listOf(
                "شمس", "مطر", "تمطر", "شتاء", "برد", "بارد", "ثلج", "صيف", "حر", "حار", "جو", "طقس",
                "غيم", "غيوم", "برق", "رعد", "ربيع", "خريف", "بحر", "شاطئ", "نهر", "دجله", "فرات",
                "ورد", "ورده", "زهره", "شجره", "طبيعه", "سماء", "نجمه", "نجوم", "جبل",
                "sun", "sunny", "rain", "rainy", "winter", "cold", "snow", "summer", "hot", "weather",
                "cloud", "sea", "beach", "flower", "rose", "tree", "nature", "sky", "star", "mountain"
            ),
            emojis = listOf("🌹", "☀️", "🌧️", "❄️", "🌸", "🌊", "⭐", "🌿")
        ),
        // Work, Study, Books & Productivity
        SemanticGroup(
            keywords = listOf(
                "شغل", "عمل", "دوام", "وظيفه", "مكتب", "اجتماع", "مشروع", "مهمه", "مدير", "شركه",
                "دراسه", "ادرس", "قرايه", "امتحان", "اختبار", "جامعه", "كليه", "مدرسه", "صف", "طالب",
                "استاذ", "معلم", "كتاب", "قراءه", "كتابه", "محاضره", "تقرير", "بحث", "واجب",
                "work", "job", "office", "meeting", "project", "study", "exam", "test", "school",
                "college", "university", "book", "read", "reading", "write", "class", "homework"
            ),
            emojis = listOf("💼", "📚", "💻", "📝", "🎓", "✏️", "⚡")
        ),
        // Technology, Phone, Media & Music
        SemanticGroup(
            keywords = listOf(
                "موبايل", "هاتف", "جوال", "تلفون", "تليفون", "اتصال", "مكالمه", "رساله", "واتساب",
                "تطبيق", "برنامج", "برمجه", "كود", "لابتوب", "كمبيوتر", "حاسوب", "انترنت", "نت",
                "واي فاي", "شحن", "بطاريه", "كاميرا", "صوره", "صور", "فيديو", "فيلم", "مسلسل",
                "موسيقى", "اغنيه", "اغاني", "صوت", "سماعه", "لعبه", "العاب", "ببجي", "بلايستيشن",
                "phone", "call", "message", "app", "code", "coding", "laptop", "computer", "internet",
                "photo", "pic", "camera", "video", "movie", "music", "song", "game", "gaming"
            ),
            emojis = listOf("📱", "💻", "🎵", "📸", "🎬", "🎮", "📞", "⚡")
        ),
        // Money, Shopping & Business
        SemanticGroup(
            keywords = listOf(
                "فلوس", "مال", "مصاري", "راتب", "دينار", "دولار", "سعر", "غالي", "رخيص", "شراء",
                "اشتريت", "سوق", "تسوق", "مول", "محل", "توصيل", "طلب", "بنك", "دفع", "ارباح", "ثراء",
                "money", "cash", "salary", "price", "buy", "shop", "shopping", "mall", "order", "rich", "bank", "pay"
            ),
            emojis = listOf("💰", "💵", "🛍️", "🛒", "💳", "🤑")
        ),
        // Travel, Cars, Home & Places
        SemanticGroup(
            keywords = listOf(
                "سفر", "مسافر", "طياره", "طائره", "مطار", "رحله", "سياره", "سياقه", "طريق", "شارع",
                "ازدحام", "وصلت", "واصل", "راجع", "رايح", "طالع", "بيت", "منزل", "دار", "فندق", "مدينه",
                "travel", "trip", "flight", "plane", "airport", "car", "drive", "road", "home", "house", "hotel", "city"
            ),
            emojis = listOf("🚗", "✈️", "🏠", "🗺️", "🧳", "🛣️")
        ),
        // Iraq & Arabic Cities/Pride
        SemanticGroup(
            keywords = listOf(
                "عراق", "عراقي", "عراقيه", "بغداد", "بصره", "اربيل", "نجف", "كربلاء", "موصل",
                "سليمانيه", "انبار", "حله", "بابل", "كركوك", "ديالى", "كوت", "سماوه", "ناصريه", "عماره",
                "iraq", "iraqi", "baghdad", "basra", "erbil", "mosul"
            ),
            emojis = listOf("🇮🇶", "❤️", "✨", "🦅", "🌴")
        ),
        // Sports, Fitness & Strength
        SemanticGroup(
            keywords = listOf(
                "كره", "طوبه", "مباراه", "لعبه", "هدف", "كول", "ملعب", "نادي", "منتخب", "ريال", "برشلونه",
                "رياضه", "تمرين", "جيم", "نادي", "عضلات", "قوه", "قوي", "ركض", "سباحه", "ملاكمه",
                "football", "soccer", "goal", "match", "team", "sport", "sports", "gym", "workout", "fitness", "strong", "run"
            ),
            emojis = listOf("⚽", "💪", "🏆", "🔥", "🏋️", "🏃")
        ),
        // Time, Waiting, Urgency & Reminders
        SemanticGroup(
            keywords = listOf(
                "وقت", "ساعه", "دقيقه", "دقائق", "ثانيه", "انتظر", "انتظار", "منتظر", "بسرعه", "سرعه",
                "مستعجل", "عاجل", "مهم", "ضروري", "تذكير", "موعد", "قريبا", "هسه", "الان", "بعدين", "بكره", "غدا",
                "time", "hour", "minute", "wait", "waiting", "fast", "quick", "hurry", "urgent", "important", "soon", "tomorrow", "now"
            ),
            emojis = listOf("⏰", "⏳", "⚡", "📌", "🔔", "🏃")
        ),
        // Family, Friends & People
        SemanticGroup(
            keywords = listOf(
                "امي", "ماما", "يمه", "والدتي", "ابي", "بابا", "يابه", "والدي", "اهلي", "عائلتي", "اسرتي",
                "اخي", "اخوي", "اخويه", "اختي", "خيتي", "صديق", "صديقي", "صديقتي", "صاحبي", "ربعي", "شباب",
                "طفل", "اطفال", "بيبي", "نونو", "عريس", "عروس",
                "mom", "mother", "mama", "dad", "father", "papa", "family", "brother", "bro", "sister", "sis", "friend", "friends", "bestie", "baby"
            ),
            emojis = listOf("❤️", "🫂", "👨‍👩‍👧‍👦", "🫶", "🥰", "🤝", "👶")
        ),
        // Animals & Pets
        SemanticGroup(
            keywords = listOf(
                "قطه", "قط", "بزونه", "بزون", "كلب", "اسد", "ذيب", "ذئب", "نمر", "صقر", "نسر", "طير",
                "عصفور", "حصان", "فرس", "فراشه", "نحله", "سمكه", "دب", "ارنب", "بطه",
                "cat", "kitten", "dog", "puppy", "lion", "wolf", "tiger", "eagle", "bird", "horse", "butterfly", "bear", "rabbit"
            ),
            emojis = listOf("🐱", "🦁", "🦅", "🐶", "🦋", "🐎", "🐺")
        ),
        // Secret, Quiet, Idea & Thinking Spark
        SemanticGroup(
            keywords = listOf(
                "فكره", "افكار", "ذكي", "ذكاء", "عبقري", "حل", "نصيحه", "معلومه", "سر", "اسرار", "هدوء",
                "idea", "smart", "genius", "tip", "solution", "secret", "quiet", "shh"
            ),
            emojis = listOf("💡", "🧠", "✨", "🤫", "🎯")
        )
    )

    // Multi-word Arabic / Iraqi / English phrase rules (checked against trailing sentence context)
    private val phraseRules: List<PhraseRule> = listOf(
        PhraseRule("صباح الخير", listOf("☀️", "🌹", "🌅", "✨")),
        PhraseRule("صباح النور", listOf("☀️", "✨", "🌹")),
        PhraseRule("صباح الورد", listOf("🌹", "☀️", "🌸")),
        PhraseRule("مساء الخير", listOf("🌙", "🌹", "✨")),
        PhraseRule("مساء النور", listOf("🌙", "✨", "🌹")),
        PhraseRule("مساء الورد", listOf("🌹", "🌙", "✨")),
        PhraseRule("تصبح على خير", listOf("🌙", "😴", "✨", "🌟")),
        PhraseRule("تصبحون على خير", listOf("🌙", "😴", "✨")),
        PhraseRule("عيد ميلاد", listOf("🎂", "🎉", "🥳", "🎈")),
        PhraseRule("كل عام", listOf("🎉", "🥳", "🎂", "🌹")),
        PhraseRule("الف مبروك", listOf("🎉", "🥳", "👏", "🎊")),
        PhraseRule("ان شاء الله", listOf("🤲", "✨", "🤍")),
        PhraseRule("ما شاء الله", listOf("✨", "🤍", "😍", "🤲")),
        PhraseRule("الحمد لله", listOf("🤲", "🤍", "✨")),
        PhraseRule("يعطيك العافيه", listOf("🌹", "🙏", "💪", "✨")),
        PhraseRule("عاشت ايدك", listOf("👏", "🌹", "❤️", "🔥")),
        PhraseRule("عاشت ايدج", listOf("👏", "🌹", "❤️", "🔥")),
        PhraseRule("على راسي", listOf("🫡", "❤️", "🌹")),
        PhraseRule("يا هلا", listOf("👋", "🌹", "😊", "✨")),
        PhraseRule("فدوه لقلبك", listOf("🥰", "❤️", "🫶", "🥹")),
        PhraseRule("الله يرحمه", listOf("🤲", "🤍", "🕊️")),
        PhraseRule("جمعه مباركه", listOf("🕌", "🤲", "✨", "🌹")),
        PhraseRule("رمضان كريم", listOf("🌙", "🕌", "✨", "🤲")),
        PhraseRule("عيد مبارك", listOf("🎉", "🌙", "✨", "🌹")),
        PhraseRule("good morning", listOf("☀️", "🌅", "☕", "😊")),
        PhraseRule("good night", listOf("🌙", "😴", "✨", "🌟")),
        PhraseRule("happy birthday", listOf("🎂", "🎉", "🥳", "🎈")),
        PhraseRule("thank you", listOf("🙏", "❤️", "🌹", "😊")),
        PhraseRule("love you", listOf("❤️", "🥰", "🫶", "😍")),
        PhraseRule("miss you", listOf("🥺", "❤️", "🫂", "💕")),
        PhraseRule("well done", listOf("👏", "🔥", "🎉", "💯"))
    )

    // Safe universal positive/expressive emojis eligible for usage-based fallback on neutral words
    private val safeExpressiveFallbacks: List<String> = listOf(
        "😊", "✨", "❤️", "👍", "🌹", "🔥", "🫶", "🥰", "🙌", "👌",
        "💯", "🤍", "🙏", "🤲", "😉", "😎", "🌟", "👏", "🤗", "😄"
    )
    private val safeExpressiveBaseSet: Set<String> = safeExpressiveFallbacks
        .map { EmojiSkinToneHelper.baseEmojiFor(it) }
        .toSet()

    // Exact keyword -> list of (emoji, baseRankBonus) pre-indexed from semanticGroups
    private val semanticExactIndex: Map<String, List<Pair<String, Double>>> by lazy {
        val map = HashMap<String, MutableList<Pair<String, Double>>>(512)
        for (group in semanticGroups) {
            for (rawKw in group.keywords) {
                val norm = ArabicNormalizer.normalize(rawKw)
                if (norm.isEmpty()) continue
                val bucket = map.getOrPut(norm) { ArrayList(group.emojis.size) }
                group.emojis.forEachIndexed { idx, emoji ->
                    val base = EmojiSkinToneHelper.baseEmojiFor(emoji)
                    bucket.add(base to (88.0 - idx * 3.5))
                }
            }
        }
        map
    }

    // All normalized single-word semantic keys for prefix/stem fallback matching
    private val semanticSingleKeys: List<String> by lazy {
        semanticExactIndex.keys.filter { it.length >= 3 && !it.contains(' ') }
    }

    // Secondary bilingual keyword index automatically built from all 400+ EmojiCatalog entries
    private val catalogKeywordIndex: Map<String, List<String>> by lazy {
        val map = HashMap<String, MutableList<String>>(1024)
        for (entries in EmojiCatalog.byCategory.values) {
            for (entry in entries) {
                val base = EmojiSkinToneHelper.baseEmojiFor(entry.symbol)
                val tokens = entry.keywords.split(' ')
                for (rawTok in tokens) {
                    val norm = ArabicNormalizer.normalize(rawTok)
                    if (norm.length < 2) continue
                    val list = map.getOrPut(norm) { ArrayList(4) }
                    if (base !in list && list.size < 6) {
                        list.add(base)
                    }
                }
            }
        }
        map
    }

    /**
     * Generates up to [maxPairs] (default 2) smart `<word> <emoji>` suggestions for the
     * currently typed word (or top next word if context strongly warrants it).
     */
    fun suggestWordWithEmojis(
        currentWord: String,
        previousWord: String = "",
        recentContext: String = "",
        localSuggestions: List<SuggestionItem> = emptyList(),
        recentEmojis: List<String> = emptyList(),
        emojiUsageCounts: Map<String, Int> = emptyMap(),
        wordEmojiUsage: Map<String, List<String>> = emptyMap(),
        emojiSkinTones: Map<String, String> = emptyMap(),
        hiddenNormalized: Set<String> = emptySet(),
        maxPairs: Int = 2
    ): List<SuggestionItem> {
        if (maxPairs <= 0) return emptyList()

        val trimmedCurrent = currentWord.trim()
        val hasCurrentWord = trimmedCurrent.isNotEmpty()

        // Skip numbers, punctuation-only tokens, URLs, emails, or single-letter fragments
        if (hasCurrentWord) {
            if (trimmedCurrent.length < 2) return emptyList()
            if (trimmedCurrent.none { it.isLetter() }) return emptyList()
            if (trimmedCurrent.contains('@') || trimmedCurrent.contains('.') || trimmedCurrent.contains('/')) {
                return emptyList()
            }
        }

        val targetWord = resolveTargetWord(
            trimmedCurrent = trimmedCurrent,
            localSuggestions = localSuggestions,
            wordEmojiUsage = wordEmojiUsage
        ) ?: return emptyList()

        val normTarget = ArabicNormalizer.normalize(targetWord)
        if (normTarget.length < 2) return emptyList()

        // Collect scored base emojis from all intelligence layers
        val scores = LinkedHashMap<String, Double>()
        fun addScore(rawEmoji: String, delta: Double) {
            if (rawEmoji.isBlank()) return
            val base = EmojiSkinToneHelper.baseEmojiFor(rawEmoji)
            if (base.isBlank()) return
            val existing = scores[base]
            // Keep max semantic signal + small synergy bonus when multiple layers agree
            scores[base] = if (existing == null) delta else maxOf(existing, delta) + min(existing, delta) * 0.18
        }

        // Layer 1: Personal per-word learned emoji history (highest priority)
        val learnedForTarget = wordEmojiUsage[normTarget].orEmpty()
        learnedForTarget.forEachIndexed { idx, emoji ->
            addScore(emoji, 130.0 - idx * 14.0)
        }
        // Also check stripped stems in wordEmojiUsage (e.g. "الصباح" -> "صباح")
        if (learnedForTarget.isEmpty()) {
            for (stem in generateStems(normTarget)) {
                val learnedStem = wordEmojiUsage[stem]
                if (!learnedStem.isNullOrEmpty()) {
                    learnedStem.forEachIndexed { idx, emoji ->
                        addScore(emoji, 112.0 - idx * 12.0)
                    }
                    break
                }
            }
        }

        // Layer 2: Multi-word phrase context match (e.g., "صباح الخير", "عيد ميلاد", "الف مبروك")
        val fullPhraseText = buildPhraseWindow(recentContext, previousWord, targetWord)
        for (rule in phraseRules) {
            if (fullPhraseText.contains(rule.phraseNormalized)) {
                rule.emojis.forEachIndexed { idx, emoji ->
                    addScore(emoji, 96.0 - idx * 3.5)
                }
            }
        }

        // Layer 3: Curated Arabic/Iraqi/English semantic concept index + morphological stems
        scoreWordFromSemanticIndex(normTarget, multiplier = 1.0, addScore = ::addScore)

        // Layer 4: Full EmojiCatalog bilingual keyword index (400+ emojis)
        scoreWordFromCatalogIndex(normTarget, multiplier = 1.0, addScore = ::addScore)

        val hadDirectMatch = scores.isNotEmpty()

        // Layer 5: Previous-word / sentence mood transfer (when target word had no direct semantic match)
        if (!hadDirectMatch) {
            val contextWords = extractRecentContextWords(recentContext, previousWord, normTarget)
            contextWords.forEachIndexed { idx, ctxNorm ->
                val decay = if (idx == 0) 0.56 else 0.42
                wordEmojiUsage[ctxNorm]?.take(2)?.forEachIndexed { eIdx, emoji ->
                    addScore(emoji, (64.0 - eIdx * 8.0) * decay)
                }
                scoreWordFromSemanticIndex(ctxNorm, multiplier = decay, addScore = ::addScore)
                if (scores.isEmpty()) {
                    scoreWordFromCatalogIndex(ctxNorm, multiplier = decay, addScore = ::addScore)
                }
            }
        }

        // If user is NOT actively typing a word (just pressed Space), only emit pairs when we have
        // a genuine semantic/learned/phrase match (avoid noisy fallback emojis on empty word)
        if (!hasCurrentWord && scores.isEmpty()) {
            return emptyList()
        }

        // Layer 6: Personal usage boost (frequency + recency) applied to all semantically matched candidates
        val normalizedRecentBases = recentEmojis.map { EmojiSkinToneHelper.baseEmojiFor(it) }
        val normalizedCounts = HashMap<String, Int>(emojiUsageCounts.size * 2)
        emojiUsageCounts.forEach { (k, v) ->
            if (v > 0) {
                val base = EmojiSkinToneHelper.baseEmojiFor(k)
                normalizedCounts[base] = (normalizedCounts[base] ?: 0) + v
            }
        }

        if (scores.isNotEmpty()) {
            val keysSnapshot = scores.keys.toList()
            for (base in keysSnapshot) {
                var boost = 0.0
                val count = normalizedCounts[base] ?: 0
                if (count > 0) {
                    boost += min(count * 4.5, 36.0)
                }
                val recentIdx = normalizedRecentBases.indexOf(base)
                if (recentIdx in 0..24) {
                    boost += (25 - recentIdx) * 1.15
                }
                if (boost > 0.0) {
                    scores[base] = (scores[base] ?: 0.0) + boost
                }
            }
        }

        // Layer 7: Usage-based smart expressive fallback for active typed words (< 2 matches so far)
        // Ensures the first 2 suggestions for words the user types always have smart, safe,
        // usage-personalized emojis (never negative/awkward symbols).
        if (hasCurrentWord && scores.size < maxPairs) {
            val fallbackPool = buildUsageRankedSafeFallbacks(
                normalizedCounts = normalizedCounts,
                normalizedRecentBases = normalizedRecentBases
            )
            fallbackPool.forEachIndexed { idx, base ->
                if (!scores.containsKey(base)) {
                    scores[base] = 18.0 - idx * 0.6
                }
            }
        }

        if (scores.isEmpty()) return emptyList()

        // Sort descending by final score, resolve skin tone, filter hidden, and emit up to maxPairs
        val rankedBases = scores.entries
            .sortedByDescending { it.value }
            .map { it.key }

        val output = ArrayList<SuggestionItem>(maxPairs)
        val emittedBases = HashSet<String>(maxPairs * 2)
        for (base in rankedBases) {
            if (output.size >= maxPairs) break
            if (!emittedBases.add(base)) continue
            val resolvedEmoji = EmojiSkinToneHelper.resolvePreferredEmoji(base, emojiSkinTones)
            val combinedText = "$targetWord $resolvedEmoji"
            val normCombined = ArabicNormalizer.normalize(combinedText)
            if (hiddenNormalized.contains(normCombined) || hiddenNormalized.contains(normTarget)) continue
            output.add(
                SuggestionItem(
                    text = combinedText,
                    source = SuggestionSource.EMOJI_WORD,
                    isCorrection = false,
                    badgeLabel = "",
                    baseWord = targetWord,
                    associatedEmoji = resolvedEmoji
                )
            )
        }
        return output
    }

    /**
     * Merges up to 2 [SuggestionSource.EMOJI_WORD] items at the very front of the suggestion strip
     * (right after any exact [SuggestionSource.SHORTCUT]), keeping all other local & AI suggestions
     * immediately accessible afterward without losing plain-word suggestions.
     */
    fun mergeEmojiPairsAtFront(
        emojiWordSuggestions: List<SuggestionItem>,
        otherSuggestions: List<SuggestionItem>,
        maxTotal: Int = 16
    ): List<SuggestionItem> {
        if (emojiWordSuggestions.isEmpty()) return otherSuggestions
        val result = ArrayList<SuggestionItem>(maxTotal)
        val seen = HashSet<String>(maxTotal * 2)

        fun addIfNew(item: SuggestionItem) {
            if (result.size >= maxTotal) return
            val key = if (item.source == SuggestionSource.EMOJI_WORD) {
                "ew|${ArabicNormalizer.normalize(item.baseWord)}|${EmojiSkinToneHelper.baseEmojiFor(item.associatedEmoji)}"
            } else {
                "txt|${ArabicNormalizer.normalize(item.text)}"
            }
            if (seen.add(key)) {
                result.add(item)
            }
        }

        // 1. Exact user-defined text shortcuts stay at index 0 when triggered
        otherSuggestions.filter { it.source == SuggestionSource.SHORTCUT }.forEach(::addIfNew)
        // 2. First 2 smart <word> <emoji> suggestions right at the front!
        emojiWordSuggestions.take(2).forEach(::addIfNew)
        // 3. Remaining suggestions (AI, learned, Iraqi, lexicon)
        otherSuggestions.filterNot {
            it.source == SuggestionSource.SHORTCUT || it.source == SuggestionSource.EMOJI_WORD
        }.forEach(::addIfNew)

        return result
    }

    private fun resolveTargetWord(
        trimmedCurrent: String,
        localSuggestions: List<SuggestionItem>,
        wordEmojiUsage: Map<String, List<String>>
    ): String? {
        val nonShortcutLocals = localSuggestions.filter {
            it.source != SuggestionSource.SHORTCUT && it.source != SuggestionSource.EMOJI_WORD
        }
        if (trimmedCurrent.isEmpty()) {
            // After space: only pair the top predicted next word if it is a single clean word
            val topNext = nonShortcutLocals.firstOrNull()?.text?.trim().orEmpty()
            return if (topNext.length >= 2 && !topNext.contains(' ') && topNext.any { it.isLetter() }) {
                topNext
            } else {
                null
            }
        }

        val normCurrent = ArabicNormalizer.normalize(trimmedCurrent)
        // If user's exact typed word already matches learned history, semantic group, or catalog -> ALWAYS keep their exact word!
        if (hasDirectWordMatch(normCurrent, wordEmojiUsage)) {
            return trimmedCurrent
        }

        // If the top local suggestion is an active spelling correction, pair the corrected word so tapping fixes + adds emoji
        val topLocal = nonShortcutLocals.firstOrNull()
        if (topLocal != null && topLocal.isCorrection && !topLocal.text.contains(' ')) {
            return topLocal.text.trim()
        }

        // If currentWord is an incomplete prefix (not itself an exact known word) and top completion has a strong emoji match,
        // pair the completed word (e.g. "مبرو" -> "مبروك 🎉")
        if (topLocal != null && !topLocal.text.contains(' ')) {
            val normTop = ArabicNormalizer.normalize(topLocal.text)
            val isExactKnown = nonShortcutLocals.any { ArabicNormalizer.normalize(it.text) == normCurrent }
            if (!isExactKnown &&
                normCurrent.length in 2..5 &&
                normTop.length > normCurrent.length &&
                normTop.startsWith(normCurrent) &&
                hasDirectWordMatch(normTop, wordEmojiUsage)
            ) {
                return topLocal.text.trim()
            }
        }

        return trimmedCurrent
    }

    private fun hasDirectWordMatch(
        normWord: String,
        wordEmojiUsage: Map<String, List<String>>
    ): Boolean {
        if (normWord.length < 2) return false
        if (!wordEmojiUsage[normWord].isNullOrEmpty()) return true
        if (semanticExactIndex.containsKey(normWord)) return true
        if (catalogKeywordIndex.containsKey(normWord)) return true
        for (stem in generateStems(normWord)) {
            if (!wordEmojiUsage[stem].isNullOrEmpty()) return true
            if (semanticExactIndex.containsKey(stem)) return true
            if (catalogKeywordIndex.containsKey(stem)) return true
        }
        return false
    }

    private fun scoreWordFromSemanticIndex(
        normWord: String,
        multiplier: Double,
        addScore: (String, Double) -> Unit
    ) {
        if (normWord.length < 2) return

        // 1. Exact keyword match
        val exact = semanticExactIndex[normWord]
        if (exact != null) {
            exact.forEach { (emoji, baseScore) -> addScore(emoji, baseScore * multiplier) }
            return
        }

        // 2. Morphological stem match (Arabic prefixes/suffixes & English inflections)
        val stems = generateStems(normWord)
        for (stem in stems) {
            val stemHit = semanticExactIndex[stem]
            if (stemHit != null) {
                stemHit.forEach { (emoji, baseScore) -> addScore(emoji, baseScore * 0.88 * multiplier) }
                return
            }
        }

        // 3. Controlled prefix match for 3+ char partial words (e.g. "مبرو" -> "مبروك", "صبا" -> "صباح")
        if (normWord.length >= 3) {
            var matchedKeys = 0
            for (key in semanticSingleKeys) {
                if (key.startsWith(normWord) && key.length - normWord.length <= 4) {
                    semanticExactIndex[key]?.take(3)?.forEach { (emoji, baseScore) ->
                        addScore(emoji, baseScore * 0.72 * multiplier)
                    }
                    matchedKeys++
                    if (matchedKeys >= 2) break
                }
            }
        }
    }

    private fun scoreWordFromCatalogIndex(
        normWord: String,
        multiplier: Double,
        addScore: (String, Double) -> Unit
    ) {
        if (normWord.length < 2) return
        val exact = catalogKeywordIndex[normWord]
        if (exact != null) {
            exact.forEachIndexed { idx, emoji ->
                addScore(emoji, (64.0 - idx * 4.0) * multiplier)
            }
            return
        }
        for (stem in generateStems(normWord)) {
            val stemHit = catalogKeywordIndex[stem]
            if (stemHit != null) {
                stemHit.forEachIndexed { idx, emoji ->
                    addScore(emoji, (52.0 - idx * 4.0) * multiplier)
                }
                return
            }
        }
    }

    private fun generateStems(normWord: String): List<String> {
        if (normWord.length < 3) return emptyList()
        val stems = LinkedHashSet<String>(8)
        val isArabic = normWord.any { it in '\u0600'..'\u06FF' }
        if (isArabic) {
            val arabicPrefixes = listOf("وال", "بال", "كال", "فال", "لل", "ال", "و", "ب", "ف", "ك", "ل")
            val arabicSuffixes = listOf("كم", "هم", "نا", "ها", "تي", "تك", "ته", "ون", "ين", "ات", "ان", "ي", "ك", "ه", "ج")

            var strippedPrefix = normWord
            for (p in arabicPrefixes) {
                if (normWord.startsWith(p) && normWord.length - p.length >= 2) {
                    val candidate = normWord.removePrefix(p)
                    stems.add(candidate)
                    if (strippedPrefix == normWord && p.length >= 2) {
                        strippedPrefix = candidate
                    }
                }
            }
            val basesForSuffix = listOf(normWord, strippedPrefix).distinct()
            for (base in basesForSuffix) {
                for (s in arabicSuffixes) {
                    if (base.endsWith(s) && base.length - s.length >= 2) {
                        val cut = base.removeSuffix(s)
                        stems.add(cut)
                        // Also try feminine taa-marbuta normalized as 'ه' (e.g. "قهوتي" -> "قهو" + "ه" = "قهوه")
                        if (s == "تي" || s == "تك" || s == "ته" || s == "ي" || s == "ك") {
                            stems.add(cut + "ه")
                        }
                    }
                }
            }
            // Collapse repeated expressive Arabic letters (e.g., "هلوووو" -> "هلو", "احبككك" -> "احبك")
            val collapsed = normWord.replace(Regex("(.)\\1{2,}"), "$1")
            if (collapsed != normWord && collapsed.length >= 2) {
                stems.add(collapsed)
            }
        } else {
            val englishSuffixes = listOf("ing", "ies", "ied", "est", "ful", "ness", "ly", "es", "ed", "er", "s")
            for (s in englishSuffixes) {
                if (normWord.endsWith(s) && normWord.length - s.length >= 3) {
                    val cut = normWord.removeSuffix(s)
                    stems.add(cut)
                    if (s == "ies" || s == "ied") stems.add(cut + "y")
                    if (s == "ing" || s == "ed") stems.add(cut + "e")
                }
            }
            val collapsed = normWord.replace(Regex("(.)\\1{2,}"), "$1")
            if (collapsed != normWord && collapsed.length >= 2) {
                stems.add(collapsed)
            }
        }
        stems.remove(normWord)
        return stems.toList()
    }

    private fun buildPhraseWindow(recentContext: String, previousWord: String, targetWord: String): String {
        val raw = if (recentContext.isNotBlank()) {
            val tail = recentContext.takeLast(64).trim()
            if (tail.endsWith(targetWord, ignoreCase = true)) tail else "$tail $targetWord"
        } else if (previousWord.isNotBlank()) {
            "$previousWord $targetWord"
        } else {
            targetWord
        }
        return ArabicNormalizer.normalize(raw).replace(Regex("\\s+"), " ")
    }

    private fun extractRecentContextWords(
        recentContext: String,
        previousWord: String,
        normTarget: String
    ): List<String> {
        val out = LinkedHashSet<String>(4)
        val normPrev = ArabicNormalizer.normalize(previousWord)
        if (normPrev.length >= 2 && normPrev != normTarget) {
            out.add(normPrev)
        }
        if (recentContext.isNotBlank()) {
            val tokens = recentContext.takeLast(80)
                .split(Regex("[\\s،,.!?؟؛:()\"']+"))
                .map { ArabicNormalizer.normalize(it) }
                .filter { it.length >= 2 && it != normTarget }
                .asReversed()
            for (tok in tokens) {
                out.add(tok)
                if (out.size >= 3) break
            }
        }
        return out.toList()
    }

    private fun buildUsageRankedSafeFallbacks(
        normalizedCounts: Map<String, Int>,
        normalizedRecentBases: List<String>
    ): List<String> {
        val scored = LinkedHashMap<String, Double>()
        safeExpressiveFallbacks.forEachIndexed { idx, raw ->
            val base = EmojiSkinToneHelper.baseEmojiFor(raw)
            var score = 20.0 - idx * 0.5
            val count = normalizedCounts[base] ?: 0
            if (count > 0) score += min(count * 6.0, 48.0)
            val recentIdx = normalizedRecentBases.indexOf(base)
            if (recentIdx in 0..24) score += (25 - recentIdx) * 1.4
            scored[base] = score
        }
        // Also prioritize any user-frequently-used emoji that belongs to safeExpressiveBaseSet
        normalizedRecentBases.forEachIndexed { idx, base ->
            if (base in safeExpressiveBaseSet && !scored.containsKey(base)) {
                scored[base] = 28.0 - idx * 0.5 + min((normalizedCounts[base] ?: 0) * 6.0, 48.0)
            }
        }
        return scored.entries.sortedByDescending { it.value }.map { it.key }
    }
}
