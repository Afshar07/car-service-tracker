import { afterEach, describe, expect, it, vi } from "vitest";
import { checkAppUpdate, downloadAppUpdate, getAppUpdateProgress, installAppUpdate, isAppUpdateAvailable } from "~/utils/app-update.client";
import { summarizeReleaseNotes } from "~/utils/release-notes";

afterEach(() => vi.unstubAllGlobals());

describe("Android update bridge", () => {
  it("does not offer or call the native updater in a browser", async () => {
    vi.stubGlobal("window", {});
    expect(isAppUpdateAvailable()).toBe(false);
    await expect(checkAppUpdate()).rejects.toThrow("unavailable");
  });
  it("uses only the fixed native update methods, not arbitrary download URLs", async () => {
    const nativePromise = vi.fn().mockResolvedValue({});
    vi.stubGlobal("window", { Capacitor: { isNativePlatform: () => true, isPluginAvailable: (name: string) => name === "AppUpdate", nativePromise } });
    expect(isAppUpdateAvailable()).toBe(true);
    await checkAppUpdate();
    await downloadAppUpdate();
    await getAppUpdateProgress();
    await installAppUpdate();
    expect(nativePromise.mock.calls).toEqual(["check", "download", "getProgress", "install"].map(method => ["AppUpdate", method, {}]));
  });
});

describe("release notes", () => {
  it("extracts a compact, plain-text list from release markdown", () => {
    expect(summarizeReleaseNotes("# v2.0\n- **Adaptive estimates**\n- Improved [widget](https://example.com)\n\n**Full Changelog**: https://example.com")).toEqual(["Adaptive estimates", "Improved widget"]);
  });
  it("limits the number and length of displayed notes", () => {
    const notes = summarizeReleaseNotes(Array.from({ length: 10 }, (_, i) => "- " + i + "a".repeat(300)).join("\n"));
    expect(notes).toHaveLength(6);
    expect(notes[0]!.length).toBeLessThanOrEqual(200);
  });
});
