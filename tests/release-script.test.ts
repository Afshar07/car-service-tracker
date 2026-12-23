import { describe, expect, it, vi } from "vitest";
import { bumpVersion, parseVersion, readAndroidVersion, runRelease, updateAndroidVersion } from "../scripts/release.mjs";

const source = 'android {\n    defaultConfig {\n        versionCode 7\n        versionName "1.2"\n        applicationId "unchanged"\n    }\n}\n';
const path = "capacitor/android/app/build.gradle";

function harness(answers = ["", "release v1.2.1"], override?: (command: string, args: string[], count: number) => string | undefined) {
  let contents = source;
  let committed = false;
  const calls: string[][] = [];
  const run = vi.fn((command: string, args: string[]) => {
    calls.push([command, ...args]);
    const replacement = override?.(command, args, calls.filter(call => call.join(" ") === [command, ...args].join(" ")).length);
    if (replacement !== undefined) return replacement;
    const key = [command, ...args].join(" ");
    if (key === "git branch --show-current") return "main";
    if (key === "git status --porcelain --untracked-files=all") return "";
    if (key === "git rev-parse HEAD") return committed ? "bump-sha" : "initial-sha";
    if (key === "git rev-parse refs/remotes/origin/main") return "initial-sha";
    if (key.startsWith("git remote get-url")) return "git@github.com:owner/repo.git";
    if (key.startsWith("git commit")) committed = true;
    return "";
  });
  const write = vi.fn((value: string) => { contents = value; });
  const log = vi.fn();
  const prompt = vi.fn(async () => answers.shift() ?? "cancel");
  return { calls, write, log, run, prompt, contents: () => contents,
    options: { args: [], interactive: true, run, read: () => contents, write, log, prompt } };
}

describe("stable Android versions", () => {
  it("normalizes existing two-part versions", () => {
    expect(parseVersion("1.2", true)).toEqual([1, 2, 0]);
    expect(readAndroidVersion(source)).toEqual({ version: "1.2.0", code: 7 });
  });

  it.each([["patch", "1.2.1"], ["minor", "1.3.0"], ["major", "2.0.0"]])("bumps %s", (choice, expected) => {
    expect(bumpVersion("1.2", choice)).toBe(expected);
  });

  it("accepts a greater custom stable version", () => {
    expect(bumpVersion("1.2.0", "custom", "3.0.1")).toBe("3.0.1");
  });

  it.each(["1.2", "v1.2.1", "1.2.1-beta", "01.2.1", "1.2.0", "1.1.99", "9007199254740992.0.0"])("rejects invalid or nonincreasing custom %s", (version) => {
    expect(() => bumpVersion("1.2.0", "custom", version)).toThrow();
  });

  it("changes exactly the two literals, preserving comments and CRLF", () => {
    const input = source.replace("versionCode 7", "versionCode 7 // code").replace('versionName "1.2"', "versionName '1.2' // name").replaceAll("\n", "\r\n");
    expect(updateAndroidVersion(input, "1.3.0")).toBe(input.replace("versionCode 7", "versionCode 8").replace("'1.2'", "'1.3.0'"));
  });

  it.each([
    source.replace("versionCode 7", "versionCode 2100000000"),
    source.replace("versionCode 7", "versionCode 0"),
    source.replace("versionCode 7", "versionCode computed"),
    source + "versionName '2.0.0'\n",
    source + "versionCode computed\n",
    source.replace('versionName "1.2"', ""),
  ])("refuses absent, ambiguous, unsupported or exhausted fields", (input) => {
    expect(() => readAndroidVersion(input)).toThrow();
  });

  it("allows the last valid versionCode increment", () => {
    expect(updateAndroidVersion(source.replace("versionCode 7", "versionCode 2099999999"), "1.2.1")).toContain("versionCode 2100000000");
  });
});

describe("optional interactive release trigger", () => {
  it.each([{ answers: ["cancel"] }, { answers: ["", "no"] }, { answers: ["", "yes"] }])("cancels without modifications for $answers", async ({ answers }) => {
    const h = harness([...answers]);
    await runRelease(h.options);
    expect(h.write).not.toHaveBeenCalled();
    expect(h.calls.some(call => ["add", "commit", "push"].includes(call[1]!))).toBe(false);
  });

  it("refuses noninteractive execution but allows help without commands", async () => {
    const h = harness();
    await expect(runRelease({ ...h.options, interactive: false })).rejects.toThrow("interactive");
    await runRelease({ ...h.options, interactive: false, args: ["--help"] });
    expect(h.run).not.toHaveBeenCalled();
  });

  it.each([
    ["git branch --show-current", "feature", "main"],
    ["git status --porcelain --untracked-files=all", "?? notes.txt", "clean"],
    ["git rev-parse refs/remotes/origin/main", "different", "synchronized"],
    ["git remote get-url --push --all origin", "https://github.com/other/repo.git", "push URL"],
  ])("rejects unsafe preflight %s", async (key, output, message) => {
    const h = harness(undefined, (command, args) => [command, ...args].join(" ") === key ? output : undefined);
    await expect(runRelease(h.options)).rejects.toThrow(message);
    expect(h.write).not.toHaveBeenCalled();
  });

  it("does not publish, tag, or need an authenticated gh session", async () => {
    const h = harness();
    await runRelease(h.options);
    expect(h.contents()).toBe(source.replace("versionCode 7", "versionCode 8").replace('"1.2"', '"1.2.1"'));
    expect(h.calls).toContainEqual(["git", "commit", "--only", "-m", "chore: release v1.2.1", "--", path]);
    expect(h.calls).toContainEqual(["git", "push", "origin", "bump-sha:main"]);
    expect(h.calls.some(call => call[0] === "gh" || call[1] === "tag")).toBe(false);
  });

  it("chooses a version above a reserved higher release tag even if Gradle still has an older version", async () => {
    const h = harness(["", "release v1.3.1"], (command, args) =>
      command === "git" && args[0] === "ls-remote" ? "sha\trefs/tags/v1.3.0" : undefined);
    await runRelease(h.options);
    expect(h.contents()).toContain('versionName "1.3.1"');
  });

  it("fails closed if Git cannot read remote tags", async () => {
    const h = harness(undefined, (command, args) => { if (command === "git" && args[0] === "ls-remote") throw new Error("offline"); });
    await expect(runRelease(h.options)).rejects.toThrow("offline");
    expect(h.write).not.toHaveBeenCalled();
  });

  it("rechecks a concurrent tag or branch change after confirmation", async () => {
    const h = harness(undefined, (command, args, count) =>
      command === "git" && args[0] === "ls-remote" && count === 2 ? "sha\trefs/tags/v1.2.1" : undefined);
    await expect(runRelease(h.options)).rejects.toThrow("changed");
    expect(h.write).not.toHaveBeenCalled();
  });

  it.each(["add", "commit", "push"])("preserves work after %s fails", async operation => {
    const h = harness(undefined, (command, args) => { if (command === "git" && args[0] === operation) throw new Error("failed"); });
    await expect(runRelease(h.options)).rejects.toThrow("failed");
    expect(h.write).toHaveBeenCalledOnce();
    expect(h.log.mock.calls.flat().join("\n")).toContain("Recovery:");
    expect(h.calls.some(call => ["reset", "clean", "revert"].includes(call[1]!))).toBe(false);
  });
});
