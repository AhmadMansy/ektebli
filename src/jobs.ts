import { duration } from "./format";
import { t } from "./i18n";
import { native } from "./native";

/** How far each file is, for every screen that shows one. */
const jobs = new Map<string, { since: number; from: number; at: number }>();

export function watchJobs() {
  void native.addListener("job", ({ id, state, progress }) => {
    if (state !== "WORKING") return void jobs.delete(id);
    const j = jobs.get(id);
    if (j) j.at = progress;
    else jobs.set(id, { since: Date.now(), from: progress, at: progress });
  });
}
export const progress = (id: string) => jobs.get(id)?.at;

/** "40%, about 2:10 left"; no guess before there is something to guess from. */
export function progressText(id: string): string {
  const j = jobs.get(id);
  if (!j) return t("working");
  const spent = (Date.now() - j.since) / 1000;
  const percent = `${Math.round(j.at * 100)}%`;
  if (spent < 4 || j.at - j.from < 0.01) return `${t("working")} ${percent}`;
  const rest = (spent * (1 - j.at)) / (j.at - j.from);
  return `${percent}${t("left").replace("{}", duration(rest))}`;
}
