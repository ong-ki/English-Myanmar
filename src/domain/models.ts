export interface SlangItem {
  term: string;
  register: 'Casual' | 'Conversational' | 'Slang' | 'Gen-Z' | 'Idiom';
  context: string;
  burmeseNote: string;
}

export interface ExampleSentence {
  english: string;
  burmese: string;
  slangHighlight?: string;
}

export interface DictionaryEntry {
  id: number;
  burmeseWord: string;
  romanization: string;
  englishWord: string;
  partOfSpeech: 'Verb' | 'Adjective' | 'Expression' | 'Adverb';
  meaning: string;
  usageNote: string;
  localSlang: SlangItem[];
  exampleSentences: ExampleSentence[];
  audioUrl: string | null;
}

export type PartOfSpeechFilter = 'All' | DictionaryEntry['partOfSpeech'];
