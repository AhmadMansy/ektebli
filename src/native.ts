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
}

export interface Note extends NoteMeta {
  text: string;
  subtitles: boolean;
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
  | "commands";

export type ArabicOrder =
  "ektebli" | "windows" | "asus" | "tablet" | "wide" | "android" | "invented";
/** Label, width, and 0: writes its label, 1: does something else, 2: empty space. */
export type LayoutKey = [string, number, 0 | 1 | 2];

export interface KeyboardOptions {
  switches: Record<KeyboardSwitch, boolean>;
  /** Short text -> what it becomes. */
  shortcuts: Record<string, string>;
  /** The order of the Arabic letters. */
  arabic: ArabicOrder;
  arabicLayouts: { id: ArabicOrder; rows: LayoutKey[][] }[];
  /** How long copied texts are kept. */
  keep: "hour" | "day" | "always";
  /** Words never to suggest. */
  hidden: string[];
  theme: "classic" | "auto" | "light" | "dark" | "black";
}

export interface Events {
  /** Loudness 0..1 while recording. */
  level: { level: number };
  live: { id: string; commit: string; partial: string };
  recorded: { id: string; empty: boolean; error?: string };
  job: { id: string; state: NoteState; append?: string; progress: number };
  /** A file came from another app's share sheet; no id: it could not be opened. */
  shared: { id?: string };
  setup: Record<string, never>;
}

/** android/app/src/main/java/com/sanabelapps/ektebli/EktebliPlugin.kt */
export interface EktebliPlugin {
  list(o: { query: string }): Promise<{ notes: NoteMeta[] }>;
  get(o: { id: string }): Promise<Note>;
  save(o: { id?: string; title?: string; text?: string }): Promise<{ id: string }>;
  remove(o: { id: string }): Promise<void>;
  share(o: { id: string; format: "text" | "txt" | "srt" }): Promise<void>;
  record(o: { lang: string }): Promise<void>;
  stopRecording(): Promise<void>;
  allowMic(): Promise<void>;
  pick(o: { lang: string }): Promise<{ ids: string[]; failed: number }>;
  cancel(o: { id: string }): Promise<void>;
  status(): Promise<Status>;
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
