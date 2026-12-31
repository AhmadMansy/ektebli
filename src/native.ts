import { Capacitor, type PluginListenerHandle, registerPlugin } from "@capacitor/core";
import { createDemo } from "./demo";

export type NoteState = "QUEUED" | "WORKING" | "DONE" | "STOPPED" | "ERROR";

export interface NoteMeta {
  id: string;
  kind: "voice" | "file" | "text";
  title: string;
  lang: string;
  state: NoteState;
  created: number;
  seconds: number;
  error?: "no-audio" | "no-speech" | "unreadable";
  preview?: string;
  pinned: boolean;
  tags: string[];
}

export interface Note extends NoteMeta {
  text: string;
  subtitles: boolean;
  /** There is a recording to listen to. */
  sound: boolean;
  /** Bytes it takes in our storage; 0 for a file that stays where it was. */
  soundSize: number;
}

export interface Status {
  mic: boolean;
  keyboard: boolean;
  active: boolean;
  recording?: string;
  lang: string;
  langs: string[];
  version: string;
}

/** Names as in Prefs.SWITCHES (App.kt). */
export type KeyboardSwitch =
  | "suggest"
  | "correct"
  | "glide"
  | "learn"
  | "clips"
  | "numberRow"
  | "eastern"
  | "capitals"
  | "period"
  | "preview"
  | "vibrate"
  | "sound"
  | "cursor"
  | "mixed"
  | "commands"
  | "keys"
  | "thumb"
  | "fillers"
  | "audio"
  | "split";

/** Buttons of the bar above the keys; as in Prefs.TOOLS. */
export type Tool =
  | "emoji"
  | "numpad"
  | "control"
  | "clips"
  | "voice"
  | "phrases"
  | "text"
  | "size"
  | "language"
  | "float"
  | "undo"
  | "menu";

export interface Phrases {
  name: string;
  items: string[];
}

export type ArabicOrder =
  | "ektebli"
  | "windows"
  | "asus"
  | "android"
  | "iphone"
  | "wide"
  | "phonetic"
  | "azerty"
  | "alphabet"
  | "tablet"
  | "keypad"
  | "invented";
/** Label, width, and 0: writes its label, 1: does something else, 2: empty space. */
export type LayoutKey = [string, number, 0 | 1 | 2];

export interface KeyboardOptions {
  switches: Record<KeyboardSwitch, boolean>;
  /** Short text -> what it becomes. */
  shortcuts: Record<string, string>;
  /** The order of the Arabic letters. */
  arabic: ArabicOrder;
  arabicLayouts: { id: ArabicOrder; rows: LayoutKey[][] }[];
  /** Twelve keys for the Latin letters. */
  keypad: boolean;
  /** How long copied texts are kept. */
  keep: "hour" | "day" | "always";
  /** Words never to suggest. */
  hidden: string[];
  theme: "classic" | "auto" | "light" | "dark" | "black" | "blend" | "own" | "photo";
  /** For the "own" theme: the board and the accent, as #rrggbb. */
  colors: string[];
  /** A picture was chosen for the "photo" theme. */
  photo: boolean;
  /** In order; "menu" is always last. */
  tools: Tool[];
  allTools: Tool[];
  mostTools: number;
  phrases: Phrases[];
  /** Names and terms speech recognition should get right. */
  names: string[];
}

export type ShareFormat = "text" | "txt" | "docx" | "pdf" | "srt" | "vtt" | "sound";

export interface Events {
  /** Loudness 0..1 while recording. */
  level: { level: number };
  live: { id: string; commit: string; partial: string };
  recorded: { id: string; empty: boolean; kept?: boolean; error?: string };
  /** Android gives the sound to another app while we record. */
  muted: { muted: boolean };
  playing: { id: string; playing: boolean; at: number; length: number };
  job: { id: string; state: NoteState; append?: string; progress: number };
  /** A file came from another app's share sheet; no id: it could not be opened. */
  shared: { id?: string };
  setup: Record<string, never>;
}

/** android/app/src/main/java/com/sanabelapps/ektebli/EktebliPlugin.kt */
export interface EktebliPlugin {
  list(o: { query: string; tag?: string }): Promise<{ notes: NoteMeta[]; tags: string[] }>;
  get(o: { id: string }): Promise<Note>;
  save(o: {
    id?: string;
    title?: string;
    text?: string;
    pinned?: boolean;
    tags?: string[];
  }): Promise<{ id: string }>;
  /** Can be undone with restore for a minute. */
  remove(o: { id: string }): Promise<void>;
  restore(o: { id: string }): Promise<void>;
  /** Start, end (seconds) and text of each piece. */
  pieces(o: { id: string }): Promise<{ pieces: [number, number, string][] }>;
  play(o: { id: string; at?: number }): Promise<void>;
  pause(o: { stop?: boolean }): Promise<void>;
  dropSound(o: { id: string }): Promise<void>;
  /** done: false when no file was chosen. */
  /** missing: notes whose sound could not be read, so it is not in the backup. */
  backup(): Promise<{ done: boolean; missing?: number }>;
  restoreBackup(): Promise<{ done: boolean; notes?: number }>;
  pickPhoto(): Promise<{ done: boolean }>;
  spellSettings(): Promise<void>;
  share(o: { id: string; format: ShareFormat }): Promise<void>;
  /** With an id: goes on with that note. */
  record(o: { lang: string; id?: string }): Promise<void>;
  stopRecording(): Promise<void>;
  allowMic(): Promise<void>;
  pick(o: { lang: string }): Promise<{ ids: string[]; failed: number }>;
  cancel(o: { id: string }): Promise<void>;
  status(): Promise<Status>;
  /** The app's theme, for what Android draws around the page. */
  look(o: { theme: string }): Promise<void>;
  setLanguages(o: { langs?: string[]; lang?: string }): Promise<void>;
  keyboardOptions(): Promise<KeyboardOptions>;
  setKeyboardOptions(
    o: Partial<Omit<KeyboardOptions, "switches">> & {
      switches?: Partial<KeyboardOptions["switches"]>;
    },
  ): Promise<void>;
  forgetWords(): Promise<void>;
  keyboardSettings(): Promise<void>;
  appSettings(): Promise<void>;
  chooseKeyboard(): Promise<void>;
  addListener<K extends keyof Events>(
    event: K,
    f: (e: Events[K]) => void,
  ): Promise<PluginListenerHandle>;
}

export const native: EktebliPlugin = Capacitor.isNativePlatform()
  ? registerPlugin<EktebliPlugin>("Ektebli")
  : createDemo();
