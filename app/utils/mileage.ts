import type {
  IDrivingRate,
  IMileageForecast,
  IMileageReading,
  IMileageValidationResult,
  IServiceSettings,
  IServiceSummary,
  TServiceStatus,
} from "~/types/car";

const MAX_MILEAGE_KM = 9_999_999;
const LARGE_INCREASE_KM = 10_000;
const MIN_ESTIMATE_SPAN_DAYS = 7;
const MILLISECONDS_PER_DAY = 86_400_000;
const AVERAGE_DAYS_PER_MONTH = 365.2425 / 12;
export const DEFAULT_MONTHLY_DRIVING_KM = 2_000;
const RECENCY_HALF_LIFE_DAYS = 90;

function usableReadings(readings: IMileageReading[], now: Date): IMileageReading[] {
  return readings.filter(reading =>
    Number.isInteger(reading.mileageKm)
    && reading.mileageKm >= 0
    && reading.mileageKm <= MAX_MILEAGE_KM
    && Number.isFinite(Date.parse(reading.recordedAt))
    && Date.parse(reading.recordedAt) <= now.getTime(),
  ).sort((a, b) => Date.parse(a.recordedAt) - Date.parse(b.recordedAt));
}

/** Learn a distance-per-day rate, weighting intervals by exposure, not reading frequency. */
export function calculateDrivingRate(readings: IMileageReading[], now = new Date()): IDrivingRate {
  const sorted = usableReadings(readings, now);
  const first = sorted[0];
  const last = sorted.at(-1);
  const spanDays = first && last
    ? (Date.parse(last.recordedAt) - Date.parse(first.recordedAt)) / MILLISECONDS_PER_DAY
    : 0;
  const fallback: IDrivingRate = {
    source: "default",
    dailyKm: DEFAULT_MONTHLY_DRIVING_KM / AVERAGE_DAYS_PER_MONTH,
    monthlyKm: DEFAULT_MONTHLY_DRIVING_KM,
    readingCount: sorted.length,
    spanDays,
  };
  if (!first || !last || spanDays < MIN_ESTIMATE_SPAN_DAYS) return fallback;

  const intervals: { days: number; km: number; age: number }[] = [];
  for (let i = 1; i < sorted.length; i++) {
    const previous = sorted[i - 1]!;
    const current = sorted[i]!;
    const start = Date.parse(previous.recordedAt);
    const end = Date.parse(current.recordedAt);
    const days = (end - start) / MILLISECONDS_PER_DAY;
    const km = current.mileageKm - previous.mileageKm;
    // Equal timestamps with conflicting readings, or decreasing history, cannot teach a rate.
    if (km < 0 || (days === 0 && km !== 0)) return fallback;
    if (days === 0) continue;
    const age = (Date.parse(last.recordedAt) - end) / MILLISECONDS_PER_DAY + days / 2;
    intervals.push({ days, km, age });
  }
  // With only two intervals, use the whole history. Gradually introduce recency
  // as independent observations accumulate; blend distance and time consistently.
  const recency = Math.min(1, Math.max(0, (intervals.length - 2) / 4));
  let distance = 0;
  let exposure = 0;
  for (const interval of intervals) {
    const weight = (1 - recency) + recency * Math.pow(0.5, interval.age / RECENCY_HALF_LIFE_DAYS);
    distance += weight * interval.km;
    exposure += weight * interval.days;
  }
  if (!(exposure > 0)) return fallback;
  const dailyKm = distance / exposure;
  return { ...fallback, source: "history", dailyKm, monthlyKm: dailyKm * AVERAGE_DAYS_PER_MONTH };
}

export function validateMileage(
  mileageKm: number,
  previousMileageKm?: number,
): IMileageValidationResult {
  const errors: IMileageValidationResult["errors"] = [];
  const warnings: IMileageValidationResult["warnings"] = [];

  if (!Number.isFinite(mileageKm)) errors.push("required");
  else if (!Number.isInteger(mileageKm)) errors.push("not-integer");
  else if (mileageKm < 0) errors.push("negative");
  else if (mileageKm > MAX_MILEAGE_KM) errors.push("too-large");

  if (errors.length === 0 && previousMileageKm !== undefined) {
    if (mileageKm < previousMileageKm) errors.push("lower-than-previous");
    else if (mileageKm === previousMileageKm) warnings.push("duplicate");
    else if (mileageKm - previousMileageKm >= LARGE_INCREASE_KM) warnings.push("large-increase");
  }

  return { valid: errors.length === 0, errors, warnings };
}

export function calculateNextServiceMileage(settings: IServiceSettings): number {
  return settings.lastServiceMileageKm + settings.serviceIntervalKm;
}

export function calculateServiceStatus(
  remainingKm: number,
  serviceIntervalKm: number,
): TServiceStatus {
  if (remainingKm <= 0) return "overdue";
  const dueSoonKm = Math.min(1_000, serviceIntervalKm * 0.1);
  return remainingKm <= dueSoonKm ? "due-soon" : "on-track";
}

export function resolveEffectiveServiceSettings(
  readings: IMileageReading[],
  settings: IServiceSettings | undefined,
): IServiceSettings | undefined {
  const latestServiceReading = readings.find(reading => reading.servicePerformed);
  if (!latestServiceReading) return settings;

  return {
    id: "service",
    lastServiceMileageKm: latestServiceReading.mileageKm,
    serviceIntervalKm: settings?.serviceIntervalKm ?? 10_000,
  };
}

export function calculateAverageDailyKm(readings: IMileageReading[]): number | undefined {
  if (readings.length < 2) return undefined;
  const sorted = [...readings].sort(
    (first, second) => new Date(first.recordedAt).getTime() - new Date(second.recordedAt).getTime(),
  );
  const first = sorted[0];
  const last = sorted.at(-1);
  if (!first || !last) return undefined;

  const elapsedDays =
    (new Date(last.recordedAt).getTime() - new Date(first.recordedAt).getTime())
    / MILLISECONDS_PER_DAY;
  const travelledKm = last.mileageKm - first.mileageKm;

  if (elapsedDays < MIN_ESTIMATE_SPAN_DAYS || travelledKm <= 0) return undefined;
  return travelledKm / elapsedDays;
}

export function estimateCurrentMileage(
  latestReading: IMileageReading | undefined,
  now = new Date(),
  monthlyDrivingKm = DEFAULT_MONTHLY_DRIVING_KM,
): number | undefined {
  if (!latestReading || monthlyDrivingKm < 0 || !Number.isFinite(monthlyDrivingKm)) return undefined;

  const recordedAt = new Date(latestReading.recordedAt).getTime();
  const currentTime = now.getTime();
  if (!Number.isFinite(recordedAt) || !Number.isFinite(currentTime)) return undefined;

  const elapsedDays = Math.max(0, (currentTime - recordedAt) / MILLISECONDS_PER_DAY);
  const estimatedTravelKm = elapsedDays * monthlyDrivingKm / AVERAGE_DAYS_PER_MONTH;
  return Math.round(latestReading.mileageKm + estimatedTravelKm);
}

export function calculateServiceSummary(
  currentMileageKm: number | undefined,
  settings: IServiceSettings | undefined,
  readings: IMileageReading[],
  now = new Date(),
): IServiceSummary {
  if (currentMileageKm === undefined || !settings) return { status: "not-configured" };

  const nextServiceMileageKm = calculateNextServiceMileage(settings);
  const remainingKm = nextServiceMileageKm - currentMileageKm;
  const rate = calculateDrivingRate(readings, now);
  const averageDailyKm = rate.source === "history" ? rate.dailyKm : undefined;
  const daysUntilService = averageDailyKm && remainingKm > 0 ? remainingKm / averageDailyKm : undefined;

  return {
    nextServiceMileageKm,
    remainingKm,
    status: calculateServiceStatus(remainingKm, settings.serviceIntervalKm),
    averageDailyKm,
    estimatedServiceDate: daysUntilService
      ? new Date(now.getTime() + daysUntilService * MILLISECONDS_PER_DAY)
      : undefined,
  };
}

/** Shared dashboard/widget forecast. The service date is anchored to the last actual reading. */
export function calculateMileageForecast(
  readings: IMileageReading[],
  settings: IServiceSettings | undefined,
  now = new Date(),
): IMileageForecast {
  const drivingRate = calculateDrivingRate(readings, now);
  const sorted = usableReadings(readings, now);
  const latest = sorted.at(-1);
  const estimatedCurrentMileageKm = estimateCurrentMileage(latest, now, drivingRate.monthlyKm);
  const effective = resolveEffectiveServiceSettings(sorted.reverse(), settings);
  if (estimatedCurrentMileageKm === undefined || !effective || !latest) {
    return { estimatedCurrentMileageKm, drivingRate, summary: { status: "not-configured" } };
  }
  const nextServiceMileageKm = calculateNextServiceMileage(effective);
  const remainingKm = nextServiceMileageKm - estimatedCurrentMileageKm;
  const distanceFromReading = nextServiceMileageKm - latest.mileageKm;
  const serviceDate = drivingRate.source === "history"
    && drivingRate.dailyKm > 0 && remainingKm > 0
    ? new Date(Date.parse(latest.recordedAt)
        + distanceFromReading / drivingRate.dailyKm * MILLISECONDS_PER_DAY)
    : undefined;
  const estimatedServiceDate = serviceDate && Number.isFinite(serviceDate.getTime())
    ? serviceDate : undefined;
  return {
    estimatedCurrentMileageKm,
    drivingRate,
    summary: {
      nextServiceMileageKm,
      remainingKm,
      status: calculateServiceStatus(remainingKm, effective.serviceIntervalKm),
      averageDailyKm: drivingRate.source === "history" ? drivingRate.dailyKm : undefined,
      estimatedServiceDate,
    },
  };
}

/** Reconstruct the prediction for the latest reading from strictly earlier history. */
export function backtestLatestMileage(readings: IMileageReading[], now = new Date()): number | undefined {
  const sorted = usableReadings(readings, now);
  const latest = sorted.at(-1);
  if (!latest) return undefined;
  const cutoff = new Date(latest.recordedAt);
  const earlier = sorted.filter(reading => Date.parse(reading.recordedAt) < cutoff.getTime());
  const rate = calculateDrivingRate(earlier, cutoff);
  if (rate.source !== "history") return undefined;
  const predicted = estimateCurrentMileage(earlier.at(-1), cutoff, rate.monthlyKm);
  return predicted === undefined ? undefined : predicted - latest.mileageKm;
}
