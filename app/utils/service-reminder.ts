import type { IMileageForecast, IServiceSettings } from "~/types/car";

export interface IServiceReminderPlan {
  cycle: string;
  soonAt: number;
  dueAt: number;
}

/** Forecast alarms are estimates, not actual odometer readings. */
export function createServiceReminderPlan(
  forecast: IMileageForecast,
  settings: IServiceSettings | undefined,
  now: Date,
): IServiceReminderPlan | null {
  const { remainingKm, status } = forecast.summary;
  if (!settings || remainingKm === undefined || !Number.isFinite(remainingKm) ||
      status === "not-configured" || !Number.isFinite(now.getTime())) return null;
  const rate = forecast.drivingRate.dailyKm;
  const timeAt = (distance: number): number => {
    if (distance <= 0) return now.getTime();
    if (!(rate > 0) || !Number.isFinite(rate)) return 0;
    const millis = now.getTime() + distance / rate * 86_400_000;
    return Number.isSafeInteger(Math.round(millis)) ? Math.round(millis) : 0;
  };
  return {
    cycle: `${settings.lastServiceMileageKm}:${settings.serviceIntervalKm}`,
    soonAt: status === "overdue" ? 0 : timeAt(remainingKm - Math.min(1_000, settings.serviceIntervalKm * 0.1)),
    dueAt: timeAt(remainingKm),
  };
}
