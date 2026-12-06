const test = require('node:test');
const fs = require('node:fs');
const { createRequire } = require('node:module');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');

const rulesTestingRequire = createRequire(require.resolve('@firebase/rules-unit-testing'));
const firebase = rulesTestingRequire('firebase/compat/app');
rulesTestingRequire('firebase/compat/firestore');

const PROJECT_ID = 'gen-lang-client-0384009791';
const DATABASE_ID = 'ai-studio-android-blankcan-7c3d8161-be0a-4c37-ba0e-3287c39888b2';
const RULES = fs.readFileSync('firestore.rules', 'utf8');
const serverTimestamp = () => firebase.firestore.FieldValue.serverTimestamp();
const Timestamp = firebase.firestore.Timestamp;

let testEnv;

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      databaseId: DATABASE_ID,
      rules: RULES,
    },
  });
});

test.after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

test.beforeEach(async () => {
  await testEnv.clearFirestore();
});

test('unauthenticated requests are denied', async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(unauthDb.doc('users/alice/provider_settings/config').get());
  await assertFails(
    unauthDb.doc('users/alice/provider_settings/config').set({
      preferredProvider: 'ANILIST',
      activeProvider: 'ANILIST',
      autoFallbackEnabled: true,
      preferredLanguage: 'en',
      readerMode: 'webtoon',
      dataSaver: true,
      malUseOfficialAuth: false,
      kitsuUsername: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
});

test('cross-user reads and writes are denied', async () => {
  const aliceDb = testEnv.authenticatedContext('alice').firestore(DATABASE_ID);
  const bobDb = testEnv.authenticatedContext('bob').firestore(DATABASE_ID);

  await assertSucceeds(
    aliceDb.doc('users/alice/provider_settings/config').set({
      preferredProvider: 'ANILIST',
      activeProvider: 'MAL',
      autoFallbackEnabled: true,
      preferredLanguage: 'en',
      readerMode: 'webtoon',
      dataSaver: true,
      malUseOfficialAuth: false,
      kitsuUsername: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  await assertFails(bobDb.doc('users/alice/provider_settings/config').get());
  await assertFails(bobDb.doc('users/alice/provider_settings/config').delete());
});

test('provider settings schema rejects unknown providers and forged fields', async () => {
  const aliceDb = testEnv.authenticatedContext('alice').firestore(DATABASE_ID);

  await assertFails(
    aliceDb.doc('users/alice/provider_settings/config').set({
      preferredProvider: 'FAKE_API',
      activeProvider: 'ANILIST',
      autoFallbackEnabled: true,
      preferredLanguage: 'en',
      readerMode: 'webtoon',
      dataSaver: true,
      malUseOfficialAuth: false,
      kitsuUsername: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  await assertFails(
    aliceDb.doc('users/alice/provider_settings/wrong_doc').set({
      preferredProvider: 'ANILIST',
      activeProvider: 'ANILIST',
      autoFallbackEnabled: true,
      preferredLanguage: 'en',
      readerMode: 'webtoon',
      dataSaver: true,
      malUseOfficialAuth: false,
      kitsuUsername: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  await assertFails(
    aliceDb.doc('users/alice/provider_settings/config').set({
      preferredProvider: 'ANILIST',
      activeProvider: 'KITSU',
      autoFallbackEnabled: true,
      preferredLanguage: 'en',
      readerMode: 'webtoon',
      dataSaver: true,
      malUseOfficialAuth: false,
      kitsuUsername: '',
      adminOverride: true,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
});

test('library bookmarks and provider-independent reading history succeed for owner and enforce createdAt immutability', async () => {
  const aliceDb = testEnv.authenticatedContext('alice').firestore(DATABASE_ID);
  const historyRef = aliceDb.doc('users/alice/history/solo_leveling');

  await assertSucceeds(
    aliceDb.doc('users/alice/library/solo_leveling').set({
      canonicalKey: 'solo_leveling',
      title: 'Solo Leveling',
      cover: 'https://example.com/cover.jpg',
      banner: 'https://example.com/banner.jpg',
      kind: 'MANHWA',
      format: 'MANGA',
      status: 'Completed',
      readingStatus: 'reading',
      chaptersTotal: 200,
      averageScore: 87,
      aniListId: 105398,
      malId: 121496,
      kitsuId: '41720',
      savedAt: 1700000000000,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  await assertSucceeds(
    historyRef.set({
      canonicalKey: 'solo_leveling',
      title: 'Solo Leveling',
      cover: 'https://example.com/cover.jpg',
      chapterId: 'ch-45',
      chapterNumber: '45',
      chapterLabel: 'Ch. 45',
      sourceId: 'weebcentral',
      pageIndex: 12,
      totalPages: 42,
      aniListId: 105398,
      malId: 121496,
      kitsuId: '41720',
      updatedAtMs: 1700000005000,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  await assertFails(
    historyRef.update({
      createdAt: Timestamp.fromMillis(1600000000000),
      updatedAt: serverTimestamp(),
      pageIndex: 15,
    })
  );

  await assertSucceeds(
    historyRef.update({
      pageIndex: 15,
      updatedAtMs: 1700000009000,
      updatedAt: serverTimestamp(),
    })
  );
});
