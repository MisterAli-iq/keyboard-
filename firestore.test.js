const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_mrkeyboard";
const BOB_UID = "bob_mrkeyboard";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validSettingsPayload(uid, ts) {
  return {
    userId: uid,
    activeLanguage: "ar",
    themeMode: "dark",
    keyboardThemeId: "midnight_gold",
    backgroundPreset: "default",
    backgroundBlur: 0,
    backgroundDarkness: 0.35,
    keyOpacity: 0.88,
    keyboardHeightDp: 258,
    keySizeScale: 1.0,
    keyTextScale: 1.0,
    bottomBarHeightDp: 46,
    vibrationEnabled: true,
    soundEnabled: false,
    soundProfile: "soft_click",
    soundVolume: 0.65,
    distinctSpaceDeleteSound: true,
    autoCorrectEnabled: true,
    predictionsEnabled: true,
    iraqiDialectEnabled: true,
    handwritingMode: "pad",
    recentEmojis: ["😊", "❤️", "😂", "🇮🇶"],
    createdAt: ts,
    updatedAt: ts,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated user cannot read or write settings or clipboard", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("settings").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("clipboard").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("settings").doc("keyboard").set(validSettingsPayload(ALICE_UID, ts))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("learned_words").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("learned_words").doc("lw_abc123").set({
      userId: ALICE_UID,
      word: "شلونك",
      normalizedWord: "شلونك",
      language: "ar",
      frequency: 3,
      lastUsedMs: Date.now(),
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("clipboard").doc("clip_1").set({
      userId: ALICE_UID,
      text: "شلونك",
      pinned: false,
      timestampMs: Date.now(),
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Owner can create, update, and list cloud keyboard settings while ghost/invalid writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Valid create matching Kotlin CloudKeyboardSettings
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("keyboard").set(
      validSettingsPayload(ALICE_UID, created)
    )
  );

  // List succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").get()
  );

  // Partial update preserving createdAt succeeds (including all new feature toggles & keyTextScale up to 1.60)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("keyboard").update({
      keyboardThemeId: "amoled_pitch",
      keyboardHeightDp: 280,
      keyTextScale: 1.60,
      spacebarCursorSwipeEnabled: true,
      backspaceSwipeDeleteEnabled: true,
      oneHandedModeEnabled: true,
      oneHandedSide: "left",
      floatingKeyboardEnabled: false,
      floatingOffsetXFraction: 0.35,
      floatingOffsetYDp: 24,
      glideTypingEnabled: true,
      fancyFontStyle: "ornate",
      incognitoModeEnabled: true,
      dynamicColorEnabled: true,
      toolbarOrder: "handwriting,translate,incognito,fancy_font,voice,resize,date_time,clipboard,one_handed",
      toolbarVisibleTools: "handwriting,translate,incognito,date_time",
      hiddenSuggestions: ["كلمة", "word"],
      userBigramsEncoded: "شلونك\tزين:4\nهلو\tحبيبي:2",
      aiSuggestionsEnabled: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid fancyFontStyle enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("keyboard").update({
      fancyFontStyle: "invalid_style",
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Reject mutating createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("keyboard").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("keyboard").update({
      keyboardHeightDp: 290,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject wrong settingId or ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("other").set(
      validSettingsPayload(ALICE_UID, created)
    )
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("keyboard").update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, update, list, and delete clipboard history while @DocumentId id injection fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const clipRef = aliceDb.collection("users").doc(ALICE_UID).collection("clipboard").doc("clip_abc123");

  await assertSucceeds(
    clipRef.set({
      userId: ALICE_UID,
      text: "هلو شلونك يمعود",
      pinned: true,
      timestampMs: Date.now() - 5000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("clipboard").get()
  );

  await assertSucceeds(
    clipRef.update({
      pinned: false,
      timestampMs: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject redundant @DocumentId `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("clipboard").doc("clip_bad").set({
      id: "clip_bad",
      userId: ALICE_UID,
      text: "Invalid id field",
      pinned: false,
      timestampMs: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(clipRef.delete());
});

test("Owner can create, update, list, and delete cloud learned words while invalid/immutable writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const wordRef = aliceDb.collection("users").doc(ALICE_UID).collection("learned_words").doc("lw_0123456789abcdef0123456789abcdef");

  await assertSucceeds(
    wordRef.set({
      userId: ALICE_UID,
      word: "حبيبي",
      normalizedWord: "حبيبي",
      language: "ar",
      frequency: 5,
      lastUsedMs: Date.now() - 5000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("learned_words").get()
  );

  // Valid partial update of mutable fields
  await assertSucceeds(
    wordRef.update({
      word: "حبيبي",
      frequency: 8,
      lastUsedMs: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating immutable normalizedWord or language or createdAt
  await assertFails(
    wordRef.update({
      normalizedWord: "غير",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    wordRef.update({
      language: "en",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    wordRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid language or frequency out of bounds
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("learned_words").doc("lw_bad_lang").set({
      userId: ALICE_UID,
      word: "bonjour",
      normalizedWord: "bonjour",
      language: "fr",
      frequency: 1,
      lastUsedMs: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("learned_words").doc("lw_bad_freq").set({
      userId: ALICE_UID,
      word: "test",
      normalizedWord: "test",
      language: "en",
      frequency: 0,
      lastUsedMs: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject @DocumentId `id` injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("learned_words").doc("lw_bad_id").set({
      id: "lw_bad_id",
      userId: ALICE_UID,
      word: "hello",
      normalizedWord: "hello",
      language: "en",
      frequency: 2,
      lastUsedMs: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(wordRef.delete());
});

test("Cross-user isolation blocks Bob from reading, listing, or modifying Alice data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const ts = new Date(Date.now() - 10000);
    await db.collection("users").doc(ALICE_UID).collection("settings").doc("keyboard").set(validSettingsPayload(ALICE_UID, ts));
    await db.collection("users").doc(ALICE_UID).collection("clipboard").doc("clip_1").set({
      userId: ALICE_UID,
      text: "سري",
      pinned: true,
      timestampMs: Date.now(),
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("users").doc(ALICE_UID).collection("learned_words").doc("lw_1").set({
      userId: ALICE_UID,
      word: "شلونك",
      normalizedWord: "شلونك",
      language: "ar",
      frequency: 7,
      lastUsedMs: Date.now(),
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("keyboard").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("clipboard").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("clipboard").doc("clip_1").delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("learned_words").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("learned_words").doc("lw_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("learned_words").doc("lw_1").delete());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("learned_words").doc("lw_bob").set({
      userId: BOB_UID,
      word: "hack",
      normalizedWord: "hack",
      language: "en",
      frequency: 1,
      lastUsedMs: Date.now(),
      createdAt: new Date(Date.now() - 2000),
      updatedAt: new Date(Date.now() - 2000),
    })
  );
});
