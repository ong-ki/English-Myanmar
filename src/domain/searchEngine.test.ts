import test from 'node:test';
import assert from 'node:assert/strict';
import seedData from '../data/dictionarySeed.json';
import { DictionaryEntry } from './models';
import {
  addRecentSearch,
  filterAndRankEntries,
  findSimilarEntries,
  getLiveSuggestions,
  levenshteinDistance,
  normalizeQuery,
  pickDifferentEntryId,
  scoreEntryMatch,
} from './searchEngine';

const entries = seedData as DictionaryEntry[];

test('seed dataset contains exactly 20 rich valid dictionary entries', () => {
  assert.equal(entries.length, 20);
  const ids = new Set<number>();
  const burmeseWords = new Set<string>();

  for (const entry of entries) {
    assert.ok(entry.id > 0, 'id must be positive');
    assert.ok(!ids.has(entry.id), `duplicate id ${entry.id}`);
    ids.add(entry.id);

    assert.ok(entry.burmeseWord.trim().length > 0, 'burmeseWord must not be empty');
    burmeseWords.add(entry.burmeseWord);
    assert.ok(entry.englishWord.trim().length > 0, 'englishWord must not be empty');
    assert.ok(entry.meaning.trim().length > 10, 'meaning must be descriptive');
    assert.ok(entry.usageNote.trim().length > 10, 'usageNote must be descriptive');
    assert.ok(entry.localSlang.length >= 2, `entry ${entry.id} should have at least 2 slang items`);
    assert.ok(entry.exampleSentences.length >= 2, `entry ${entry.id} should have at least 2 example sentences`);
  }

  assert.equal(burmeseWords.size, 20);
  // Required sample words from user request
  for (const requiredWord of ['ပျင်းတယ်', 'အဆင်ပြေတယ်', 'စိတ်ညစ်တယ်', 'မိုက်တယ်', 'ကြွားတယ်']) {
    assert.ok(burmeseWords.has(requiredWord), `missing required word ${requiredWord}`);
  }
});

test('search finds Burmese headwords and ranks exact matches highest', () => {
  const results = filterAndRankEntries(entries, {
    query: 'မိုက်တယ်',
    partOfSpeech: 'All',
  });

  assert.ok(results.length >= 1);
  assert.equal(results[0].burmeseWord, 'မိုက်တယ်');
  assert.equal(scoreEntryMatch(results[0], normalizeQuery('မိုက်တယ်')), 100);
});

test('search matches authentic English slang terms like flex, chill, vibe, and bummed out', () => {
  const flexResults = filterAndRankEntries(entries, { query: 'flex', partOfSpeech: 'All' });
  assert.equal(flexResults[0]?.burmeseWord, 'ကြွားတယ်');

  const bummedResults = filterAndRankEntries(entries, { query: 'bummed out', partOfSpeech: 'All' });
  assert.equal(bummedResults[0]?.burmeseWord, 'စိတ်ညစ်တယ်');

  const chillResults = filterAndRankEntries(entries, { query: 'chill', partOfSpeech: 'All' });
  assert.ok(chillResults.some((item) => item.burmeseWord === 'အဆင်ပြေတယ်'));

  const vibeResults = filterAndRankEntries(entries, { query: 'vibe', partOfSpeech: 'All' });
  assert.ok(vibeResults.some((item) => item.burmeseWord === 'မိုက်တယ်'));
});

test('part-of-speech and saved filters work cleanly together', () => {
  const verbs = filterAndRankEntries(entries, { query: '', partOfSpeech: 'Verb' });
  assert.ok(verbs.length > 0);
  assert.ok(verbs.every((entry) => entry.partOfSpeech === 'Verb'));

  const savedOnly = filterAndRankEntries(entries, {
    query: '',
    partOfSpeech: 'All',
    savedOnly: true,
    savedIds: new Set([1, 4]),
  });
  assert.deepEqual(
    savedOnly.map((e) => e.id),
    [1, 4]
  );
});

test('pickDifferentEntryId never repeats the currently selected entry', () => {
  const nextId = pickDifferentEntryId(entries, 1, () => 0);
  assert.notEqual(nextId, 1);
  assert.equal(nextId, 2);
});

test('getLiveSuggestions returns top matching Burmese entries as the user types', () => {
  assert.deepEqual(getLiveSuggestions(entries, '   '), []);

  const burmeseSuggestions = getLiveSuggestions(entries, 'စိတ်', 5);
  assert.ok(burmeseSuggestions.length >= 3);
  assert.ok(burmeseSuggestions.slice(0, 3).every((e) => e.burmeseWord.startsWith('စိတ်')));

  const limited = getLiveSuggestions(entries, 'တယ်', 3);
  assert.equal(limited.length, 3);
});

test('addRecentSearch deduplicates, moves latest to front, and caps list size', () => {
  const step1 = addRecentSearch([], 'မိုက်တယ်', 3);
  assert.deepEqual(step1, ['မိုက်တယ်']);

  const step2 = addRecentSearch(step1, 'flex', 3);
  const step3 = addRecentSearch(step2, 'ပျင်းတယ်', 3);
  const step4 = addRecentSearch(step3, 'FLEX', 3);
  assert.deepEqual(step4, ['FLEX', 'ပျင်းတယ်', 'မိုက်တယ်']);

  const step5 = addRecentSearch(step4, 'ချေတယ်', 3);
  assert.equal(step5.length, 3);
  assert.deepEqual(step5, ['ချေတယ်', 'FLEX', 'ပျင်းတယ်']);
});

test('levenshteinDistance and findSimilarEntries suggest close words for typos and fallback gracefully', () => {
  assert.equal(levenshteinDistance('flex', 'flexx'), 1);
  assert.equal(levenshteinDistance('chill', 'chll'), 1);

  const typoFlex = findSimilarEntries(entries, 'flexx', 3);
  assert.equal(typoFlex.isFuzzyMatch, true);
  assert.equal(typoFlex.entries[0]?.burmeseWord, 'ကြွားတယ်');

  const typoBurmese = findSimilarEntries(entries, 'မိုက်တယ', 3);
  assert.equal(typoBurmese.isFuzzyMatch, true);
  assert.equal(typoBurmese.entries[0]?.burmeseWord, 'မိုက်တယ်');

  const unrelated = findSimilarEntries(entries, 'zzzzqqqq', 4);
  assert.equal(unrelated.isFuzzyMatch, false);
  assert.equal(unrelated.entries.length, 4);
});


