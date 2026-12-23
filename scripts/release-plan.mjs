import { execFileSync } from "node:child_process";
import { readFileSync, appendFileSync } from "node:fs";
import { pathToFileURL } from "node:url";
import { parseVersion, readAndroidVersion, newestVersion } from "./release.mjs";
import { readAppVersion } from "./app-version.mjs";

const gradlePath = "capacitor/android/app/build.gradle";
const historicalAndroidTag = /^(?:android-widget-)?v(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)(?:\.(?:0|[1-9]\d*))?$/;

export function makeReleasePlan(source, historical = []) {
  const version = readAppVersion(source);
  parseVersion(version);
  if (version.split(".").some(part => part.length > 6)) throw new Error("Version components exceed the updater's supported range.");
  const { code } = readAndroidVersion(source);
  const tag = `v${version}`;
  if (historical.some(entry => entry.tag === tag)) throw new Error(`Release tag ${tag} is already reserved.`);
  const previous = newestVersion("0.0.0", historical.map(entry => entry.tag));
  if (newestVersion(previous, [tag]) !== version || version === previous) {
    throw new Error(`Version ${version} must be newer than ${previous}.`);
  }
  for (const entry of historical.filter(entry => historicalAndroidTag.test(entry.tag))) {
    const prior = readAndroidVersion(entry.source);
    if (code <= prior.code) throw new Error(`versionCode ${code} must exceed ${prior.code} from ${entry.tag}.`);
  }
  return { version, code, tag, apk: `car-service-tracker-${tag}.apk` };
}

export function verifyApkBadging(badging, plan) {
  const packageLine = badging.split(/\r?\n/).find(line => line.startsWith("package:"));
  const packageName = packageLine?.match(/\bname='([^']+)'/)?.[1];
  const version = packageLine?.match(/\bversionName='([^']+)'/)?.[1];
  const code = packageLine?.match(/\bversionCode='([^']+)'/)?.[1];
  if (packageName !== "com.afshar.carservicetracker" || version !== plan.version || code !== String(plan.code)) {
    throw new Error("Signed APK package identity, versionName or versionCode does not match the release plan.");
  }
}

function main() {
  const git = (...args) => execFileSync("git", args, { encoding: "utf8" }).trim();
  const source = readFileSync(gradlePath, "utf8");
  if (process.argv[2] === "--verify-apk") {
    const version = readAppVersion(source);
    const { code } = readAndroidVersion(source);
    const badging = execFileSync(process.argv[3], ["dump", "badging", process.argv[4]], { encoding: "utf8" });
    verifyApkBadging(badging, { version, code });
    console.log("Verified APK identity and version metadata.");
    return;
  }
  const candidateTag = `v${readAppVersion(source)}`;
  const tags = git("tag", "--list").split(/\r?\n/).filter(tag => historicalAndroidTag.test(tag));
  // A failed publish may have reserved this exact tag. Retry only from that exact commit.
  const historical = tags.filter(tag => {
    if (tag !== candidateTag) return true;
    if (git("rev-parse", `refs/tags/${tag}^{commit}`) !== git("rev-parse", "HEAD")) {
      throw new Error(`Release tag ${tag} belongs to another commit.`);
    }
    return false;
  }).map(tag => ({ tag, source: git("show", `${tag}:${gradlePath}`) }));
  const plan = makeReleasePlan(source, historical);
  const output = Object.entries(plan).map(([name,value]) => `${name}=${value}`).join("\n") + "\n";
  if (process.env.GITHUB_OUTPUT) appendFileSync(process.env.GITHUB_OUTPUT, output);
  console.log(output);
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main();
