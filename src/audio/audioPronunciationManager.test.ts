import test from 'node:test';
import assert from 'node:assert/strict';
import {
  extractSingleWordCandidate,
  selectPreferredAudioUrl,
} from './freeDictionaryResolver';
import {
  AudioPlaybackState,
  AudioPronunciationManager,
} from './audioPronunciationManager';
import { VoiceProvider } from './voiceProvider';

test('extractSingleWordCandidate handles single words, slash headwords, and ignores sentences', () => {
  assert.equal(extractSingleWordCandidate('flex'), 'flex');
  assert.equal(extractSingleWordCandidate('Chill'), 'chill');
  assert.equal(extractSingleWordCandidate('Bored / Lazy', true), 'bored');
  assert.equal(extractSingleWordCandidate('All good / Convenient', true), 'convenient');
  assert.equal(extractSingleWordCandidate('bummed out', false), null);
  assert.equal(
    extractSingleWordCandidate("I've been bored out of my mind waiting for rain.", false),
    null
  );
});

test('selectPreferredAudioUrl prioritizes US over UK over generic native MP3s', () => {
  const payload = [
    {
      word: 'chill',
      phonetics: [
        { text: '/tʃɪl/', audio: '' },
        { text: '/tʃɪl/', audio: '//api.dictionaryapi.dev/media/pronunciations/en/chill-uk.mp3' },
        { text: '/tʃɪl/', audio: 'https://api.dictionaryapi.dev/media/pronunciations/en/chill-us.mp3' },
      ],
    },
  ];

  const resolved = selectPreferredAudioUrl(payload, 'chill');
  assert.ok(resolved);
  assert.equal(resolved.accent, 'US');
  assert.equal(
    resolved.audioUrl,
    'https://api.dictionaryapi.dev/media/pronunciations/en/chill-us.mp3'
  );

  const ukOnly = selectPreferredAudioUrl(
    [
      {
        word: 'awesome',
        phonetics: [
          { audio: '//api.dictionaryapi.dev/media/pronunciations/en/awesome-uk.mp3' },
        ],
      },
    ],
    'awesome'
  );
  assert.equal(ukOnly?.accent, 'UK');
  assert.equal(
    ukOnly?.audioUrl,
    'https://api.dictionaryapi.dev/media/pronunciations/en/awesome-uk.mp3'
  );
});

test('AudioPronunciationManager fetches human MP3 once and serves from local cache on repeat plays', async () => {
  let apiHits = 0;
  let mp3Downloads = 0;

  const mockFetch = (async (input: RequestInfo | URL) => {
    const url = String(input);
    if (url.includes('api.dictionaryapi.dev/api/v2/entries/en/flex')) {
      apiHits += 1;
      return new Response(
        JSON.stringify([
          {
            word: 'flex',
            phonetics: [
              { audio: 'https://media.example.com/flex-us.mp3' },
            ],
          },
        ]),
        { status: 200, headers: { 'Content-Type': 'application/json' } }
      );
    }
    if (url === 'https://media.example.com/flex-us.mp3') {
      mp3Downloads += 1;
      return new Response(new Uint8Array([1, 2, 3, 4]), {
        status: 200,
        headers: { 'Content-Type': 'audio/mpeg' },
      });
    }
    return new Response(null, { status: 404 });
  }) as typeof fetch;

  const states: AudioPlaybackState[] = [];
  const manager = new AudioPronunciationManager({
    fetchImpl: mockFetch,
    playUrl: async () => {},
    speakOffline: async () => {},
    isOnline: () => true,
  });

  manager.subscribe((s) => states.push(s));

  // First play: fetches API + downloads MP3
  await manager.play({ key: 'slang-flex', text: 'flex', kind: 'slang' });
  assert.equal(apiHits, 1);
  assert.equal(mp3Downloads, 1);
  assert.ok(states.some((s) => s.status === 'loading'));
  assert.ok(states.some((s) => s.status === 'playing' && s.source === 'human-mp3'));

  // Second play (even offline!): hits local cache immediately with 0 extra network calls
  await manager.play({ key: 'slang-flex', text: 'flex', kind: 'slang' });
  assert.equal(apiHits, 1);
  assert.equal(mp3Downloads, 1);
  assert.ok(states.some((s) => s.status === 'playing' && s.source === 'cached-mp3'));
});

test('AudioPronunciationManager routes sentences through VoiceProvider and falls back gracefully offline', async () => {
  let providerCalled = 0;
  let offlineCalled = 0;

  const mockProvider: VoiceProvider = {
    id: 'mock-neural',
    displayName: 'Google Neural2',
    isConfigured: () => true,
    synthesize: async () => {
      providerCalled += 1;
      return {
        audioUrl: 'https://neural.example.com/sentence.mp3',
        providerName: 'Google Neural2',
      };
    },
  };

  let online = true;
  const states: AudioPlaybackState[] = [];
  const manager = new AudioPronunciationManager({
    voiceProvider: mockProvider,
    playUrl: async () => {},
    speakOffline: async () => {
      offlineCalled += 1;
    },
    isOnline: () => online,
  });
  manager.subscribe((s) => states.push(s));

  // Online sentence -> uses Neural VoiceProvider
  await manager.play({
    key: 'sentence-1',
    text: 'Your new jacket is fire.',
    kind: 'sentence',
  });
  assert.equal(providerCalled, 1);
  assert.equal(offlineCalled, 0);
  assert.ok(states.some((s) => s.source === 'neural-tts'));

  // Completely offline -> graceful lightweight fallback with subtle indicator
  online = false;
  await manager.play({
    key: 'sentence-2',
    text: 'I am completely swamped this week.',
    kind: 'sentence',
  });
  assert.equal(offlineCalled, 1);
  assert.ok(
    states.some(
      (s) => s.source === 'offline-fallback' && s.sourceLabel === 'Offline voice fallback'
    )
  );
});
