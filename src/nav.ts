import { native, type Status } from "./native";

/** The phone's state, read again before each screen. */
let now: Status;
export const status = () => now;
export async function readStatus() {
  now = await native.status();
  return now;
}

/** Undoes what the current screen set up (listeners, unsaved text). */
let leave: (() => void | Promise<void>)[] = [];
export const onLeave = (f: () => void | Promise<void>) => void leave.push(f);
export async function leaveScreen() {
  const all = leave;
  leave = [];
  await Promise.all(all.map((f) => f()));
}

// The screens behind this one. Our own list, not the browser's: "back" must never land on a finished recording,
// and a screen opened from a notification still has a way up.
const trail: string[] = [];
let swap = false;
export const here = () => location.hash.replace(/^#/, "") || "/";
const parent = (p: string) => {
  const [, page, sub] = p.split("/");
  if (sub && page !== "note") return `/${page}`;
  return page === "keyboard" ? "/settings" : "/";
};

export function go(to: string) {
  location.hash = to;
}
/** Goes to a screen in place of this one. */
export function replace(to: string) {
  if (here() === to) return void dispatchEvent(new Event("hashchange"));
  swap = true;
  location.replace(`#${to}`);
}
/** Keeps the trail right, whichever way the address changed. True when that was a step back. */
export function arrived(): boolean {
  const p = here();
  const back = trail.at(-2) === p;
  if (back) trail.pop();
  else if (swap) trail.splice(-1, 1, p);
  else if (trail.at(-1) !== p) trail.push(p);
  swap = false;
  return back;
}
/** One screen back; false on the first one. */
export function up(): boolean {
  if (here() === "/") return false;
  if (trail.length > 1) replace(trail.at(-2) as string);
  else replace(parent(here()));
  return true;
}

/** Subscribes until the screen is left. */
export const listen: typeof native.addListener = (event, f) => {
  const handle = native.addListener(event, f);
  onLeave(async () => (await handle).remove());
  return handle;
};

export function whenVisible(f: () => void) {
  const on = () => {
    if (!document.hidden) f();
  };
  document.addEventListener("visibilitychange", on);
  onLeave(() => document.removeEventListener("visibilitychange", on));
}
