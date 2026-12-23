import { describe, expect, it } from "vitest";
import { makeReleasePlan, verifyApkBadging } from "../scripts/release-plan.mjs";

const source = (version: string, code: number) => `android {\n versionName "${version}"\n versionCode ${code}\n}\n`;
const history = [
  { tag: "android-widget-v0.1.9", source: source("1.0", 1) },
  { tag: "v1.1.0", source: source("1.1.0", 3) },
  // A published tag need not match its legacy APK metadata.
  { tag: "v1.2.0", source: source("1.1.0", 3) },
];
const plan = { version: "1.2.1", code: 4, tag: "v1.2.1", apk: "car-service-tracker-v1.2.1.apk" };

describe("automated Android release planning", () => {
  it("derives the tag and APK names from the exact Gradle version", () => {
    expect(makeReleasePlan(source("1.2.1", 4), history)).toEqual(plan);
  });
  it("rejects the previously reserved mismatched tag rather than overwriting it", () => {
    expect(() => makeReleasePlan(source("1.2.0", 4), history)).toThrow("already reserved");
  });
  it("rejects a name-only bump with no monotonic version code", () => {
    expect(() => makeReleasePlan(source("1.2.1", 3), history)).toThrow("versionCode");
  });
  it("rejects an unreserved downgrade and versions not understood by the updater", () => {
    expect(() => makeReleasePlan(source("1.1.1", 4), history)).toThrow("newer");
    expect(() => makeReleasePlan(source("1.3", 4), history)).toThrow();
    expect(() => makeReleasePlan(source("1234567.0.0", 4), history)).toThrow("supported range");
  });
  it("checks version codes from older Android-specific tags as well", () => {
    expect(() => makeReleasePlan(source("1.2.1", 4), [...history, { tag: "android-widget-v0.2.0", source: source("1.0", 9) }])).toThrow("versionCode");
  });
});

describe("APK identity gate", () => {
  const valid = "package: name='com.afshar.carservicetracker' versionCode='4' versionName='1.2.1' compileSdkVersion='36'";
  it("accepts exactly matching package and version metadata", () => {
    expect(() => verifyApkBadging(valid, plan)).not.toThrow();
  });
  it.each([
    valid.replace("1.2.1", "1.1.0"),
    valid.replace("versionCode='4'", "versionCode='3'"),
    valid.replace("com.afshar.carservicetracker", "com.other.app"),
    "",
  ])("rejects wrong or missing package metadata", badging => expect(() => verifyApkBadging(badging, plan)).toThrow("does not match"));
});
