import { execFileSync } from "node:child_process";
import { readFileSync, writeFileSync } from "node:fs";
import { createInterface } from "node:readline/promises";
import { fileURLToPath, pathToFileURL } from "node:url";

const gradlePath = "capacitor/android/app/build.gradle";
const root = fileURLToPath(new URL("../", import.meta.url));
const maxVersionCode = 2100000000;

export function parseVersion(value, allowTwoParts = false) {
  const pattern = allowTwoParts
    ? /^(0|[1-9]\d*)\.(0|[1-9]\d*)(?:\.(0|[1-9]\d*))?$/
    : /^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$/;
  const match = pattern.exec(value);
  if (!match) throw new Error(`Invalid stable version: ${value}. Use X.Y.Z.`);
  const parts = match.slice(1).map((part) => Number(part ?? 0));
  if (!parts.every(Number.isSafeInteger)) throw new Error("Version components exceed safe integer limits.");
  return parts;
}

export function bumpVersion(current, choice = "patch", custom) {
  const parts = parseVersion(current, true);
  let next;
  if (choice === "custom") {
    next = parseVersion(custom ?? "");
  } else {
    const index = ["major", "minor", "patch"].indexOf(choice);
    if (index < 0) throw new Error("Choose patch, minor, major, or custom.");
    next = parts.map((part, position) => position < index ? part : position === index ? part + 1 : 0);
  }
  const firstDifference = next.findIndex((part, index) => part !== parts[index]);
  if (!next.every(Number.isSafeInteger) || firstDifference < 0 || next[firstDifference] < parts[firstDifference]) {
    throw new Error("The new version must be greater than the current version.");
  }
  return next.join(".");
}

export function readAndroidVersion(source) {
  const codes = [...source.matchAll(/^(\s*versionCode\s+)(\d+)(\s*(?:\/\/[^\r\n]*)?)$/gm)];
  const names = [...source.matchAll(/^(\s*versionName\s+)(["'])([^"'\r\n]+)\2(\s*(?:\/\/[^\r\n]*)?)$/gm)];
  /** Count declarations too, so unsupported expressions cannot hide ambiguity. */
  if (codes.length !== 1 || names.length !== 1
    || [...source.matchAll(/^\s*versionCode\b/gm)].length !== 1
    || [...source.matchAll(/^\s*versionName\b/gm)].length !== 1) {
    throw new Error("Expected exactly one literal versionCode and versionName in build.gradle.");
  }
  const code = Number(codes[0][2]);
  if (!Number.isSafeInteger(code) || code < 1 || code >= maxVersionCode) {
    throw new Error(`versionCode cannot be incremented within 1..${maxVersionCode}.`);
  }
  return { version: parseVersion(names[0][3], true).join("."), code };
}

export function updateAndroidVersion(source, version) {
  const current = readAndroidVersion(source);
  if (current.code >= maxVersionCode) throw new Error("versionCode cannot be incremented.");
  bumpVersion(current.version, "custom", version);
  return source
    .replace(/^(\s*versionCode\s+)\d+/m, `$1${current.code + 1}`)
    .replace(/^(\s*versionName\s+)(["'])[^"'\r\n]+\2/m, `$1$2${version}$2`);
}

/** Return the newest stable public tag or source version. */
export function newestVersion(current, tags = []) {
  let latest = parseVersion(current, true);
  for (const tag of tags) {
    if (!/^v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$/.test(tag)) continue;
    const candidate = parseVersion(tag.slice(1));
    const difference = candidate.findIndex((part, index) => part !== latest[index]);
    if (difference >= 0 && candidate[difference] > latest[difference]) latest = candidate;
  }
  return latest.join(".");
}

function originRepository(origin) {
  const match = /^(?:https:\/\/github\.com\/|git@github\.com:|ssh:\/\/git@github\.com\/)([\w.-]+)\/([\w.-]+?)(?:\.git)?\/?$/.exec(origin);
  if (!match) throw new Error("origin must be a GitHub SSH or HTTPS repository URL.");
  return `${match[1]}/${match[2]}`;
}

/** Optional local convenience; GitHub Actions owns building, signing, tagging and publishing. */
export async function runRelease({
  args = process.argv.slice(2),
  interactive = Boolean(process.stdin.isTTY && process.stdout.isTTY),
  run = (command, commandArgs) => execFileSync(command, commandArgs, {
    cwd: root, encoding: "utf8", stdio: ["ignore", "pipe", "pipe"],
  }).trim(),
  read = () => readFileSync(new URL(`../${gradlePath}`, import.meta.url), "utf8"),
  write = (source) => writeFileSync(new URL(`../${gradlePath}`, import.meta.url), source),
  prompt,
  log = console.log,
} = {}) {
  if (args.length === 1 && ["--help", "-h"].includes(args[0])) {
    log("Usage: pnpm release\nChoose a stable version on clean, synchronized main. Push a version-bump commit only; GitHub Actions tests, builds, signs, verifies, tags and publishes the APK.");
    return;
  }
  if (args.length) throw new Error("Unknown arguments. Use --help.");
  if (!interactive) throw new Error("Release requires an interactive terminal. Use --help.");
  let readline;
  const ask = prompt ?? ((question) => {
    readline ??= createInterface({ input: process.stdin, output: process.stdout });
    return readline.question(question);
  });
  const git = (...commandArgs) => run("git", commandArgs);
  const checkTree = () => {
    if (git("branch", "--show-current") !== "main") throw new Error("Release must run on main.");
    if (git("status", "--porcelain", "--untracked-files=all")) throw new Error("Working tree must be clean.");
    git("fetch", "origin", "main", "--tags");
    const head = git("rev-parse", "HEAD");
    if (head !== git("rev-parse", "refs/remotes/origin/main")) throw new Error("main is not exactly synchronized with origin/main.");
    return head;
  };
  const checkOrigin = () => {
    const origin = git("remote", "get-url", "origin");
    const repo = originRepository(origin);
    const pushOrigins = git("remote", "get-url", "--push", "--all", "origin").split(/\r?\n/);
    if (pushOrigins.length !== 1 || originRepository(pushOrigins[0]).toLowerCase() !== repo.toLowerCase()) {
      throw new Error("origin push URL must point only to the same GitHub repository.");
    }
    return origin;
  };
  const listTags = () => git("ls-remote", "--tags", "--refs", "origin").split(/\r?\n/)
    .map(line => line.split(/\s+/)[1]?.replace("refs/tags/", "")).filter(Boolean);
  let bumped = false;
  try {
    const head = checkTree();
    const origin = checkOrigin();
    const source = read();
    const current = readAndroidVersion(source);
    const latest = newestVersion(current.version, listTags());
    const choice = (await ask(`Current v${current.version} (code ${current.code}); newest reserved version v${latest}. Bump patch [default], minor, major, custom, or cancel? `)).trim().toLowerCase();
    if (["cancel", "no", "n"].includes(choice)) { log("Cancelled. No files changed."); return; }
    const version = bumpVersion(latest, choice || "patch", choice === "custom" ? (await ask("New stable version (X.Y.Z): ")).trim() : undefined);
    const updated = updateAndroidVersion(source, version);
    const tag = `v${version}`;
    log(`Plan: ${current.version} → ${version}; versionCode ${current.code} → ${current.code + 1}. Push only the version change. CI publishes ${tag} after verification.`);
    if ((await ask(`Type "release ${tag}" to proceed (anything else cancels): `)).trim() !== `release ${tag}`) {
      log("Cancelled. No files changed."); return;
    }
    if (checkTree() !== head || checkOrigin() !== origin || read() !== source
      || newestVersion(current.version, listTags()) !== latest) throw new Error("Release inputs changed while confirming. Start again.");
    write(updated);
    bumped = true;
    git("add", "--", gradlePath);
    git("commit", "--only", "-m", `chore: release ${tag}`, "--", gradlePath);
    const releaseHead = git("rev-parse", "HEAD");
    git("push", "origin", `${releaseHead}:main`);
    log(`Queued ${tag} in GitHub Actions. Check the signed APK workflow; no local tag or release was created.`);
  } catch (error) {
    if (bumped) log("Release stopped: version change preserved. Recovery: inspect git status, local/remote main and Actions. Do not bump again until you understand whether the commit was pushed.");
    throw error;
  } finally { readline?.close(); }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  runRelease().catch((error) => { console.error(`Release failed: ${error.message}`); process.exitCode = 1; });
}
