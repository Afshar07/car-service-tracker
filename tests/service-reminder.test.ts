import { describe, it, expect } from "vitest";
import { createServiceReminderPlan } from "../app/utils/service-reminder";
import type { IMileageForecast, IServiceSettings } from "../app/types/car";
const now = new Date("2026-12-25T10:00:00Z");
const settings: IServiceSettings = { id: "service", lastServiceMileageKm: 10000, serviceIntervalKm: 10000 };
const make = (remainingKm: number, status: IMileageForecast["summary"]["status"], dailyKm = 100): IMileageForecast => ({
  summary: { remainingKm, status },
  drivingRate: { source: "history", dailyKm, monthlyKm: dailyKm * 30, readingCount: 3, spanDays: 30 },
});
describe("service reminders", () => {
  it("uses the service threshold and forecast rate", () => {
    const plan = createServiceReminderPlan(make(2000, "on-track"), settings, now)!;
    expect(plan.soonAt).toBe(now.getTime() + 10 * 86400000);
    expect(plan.dueAt).toBe(now.getTime() + 20 * 86400000);
  });
  it("reminds now for near and overdue service", () => {
    expect(createServiceReminderPlan(make(250, "due-soon"), settings, now)?.soonAt).toBe(now.getTime());
    expect(createServiceReminderPlan(make(-20, "overdue"), settings, now)).toEqual({cycle: "10000:10000", soonAt: 0, dueAt: now.getTime()});
  });
  it("does not invent a date when stationary or unconfigured", () => {
    expect(createServiceReminderPlan(make(2000, "on-track", 0), settings, now)?.dueAt).toBe(0);
    expect(createServiceReminderPlan(make(2000, "not-configured"), settings, now)).toBeNull();
    expect(createServiceReminderPlan(make(2000, "on-track"), undefined, now)).toBeNull();
  });
  it("changes cycle identity after service", () => {
    expect(createServiceReminderPlan(make(9000, "on-track"), {...settings, lastServiceMileageKm: 20000}, now)?.cycle).toBe("20000:10000");
  });
});
