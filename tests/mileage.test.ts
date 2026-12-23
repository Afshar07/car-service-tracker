import { describe, expect, it } from "vitest";
import type { IMileageReading, IServiceSettings } from "~/types/car";
import {
  backtestLatestMileage,
  calculateAverageDailyKm,
  calculateDrivingRate,
  calculateMileageForecast,
  calculateNextServiceMileage,
  calculateServiceStatus,
  calculateServiceSummary,
  estimateCurrentMileage,
  validateMileage,
} from "~/utils/mileage";

function createReading(mileageKm: number, recordedAt: string): IMileageReading {
  return { id: `${mileageKm}-${recordedAt}`, mileageKm, recordedAt };
}

const settings: IServiceSettings = {
  id: "service",
  lastServiceMileageKm: 170_000,
  serviceIntervalKm: 10_000,
};

describe("validateMileage", () => {
  it("accepts an increasing integer reading", () => {
    expect(validateMileage(170_307, 170_000)).toEqual({ valid: true, errors: [], warnings: [] });
  });

  it("rejects readings below the previous mileage", () => {
    expect(validateMileage(169_999, 170_000)).toMatchObject({ valid: false, errors: ["lower-than-previous"] });
  });

  it.each([[-1, "negative"], [4.5, "not-integer"], [10_000_000, "too-large"]])(
    "rejects invalid mileage %s",
    (mileage, code) => {
      expect(validateMileage(mileage)).toMatchObject({ valid: false, errors: [code] });
    },
  );

  it("warns about duplicates without blocking them", () => {
    expect(validateMileage(170_000, 170_000)).toEqual({ valid: true, errors: [], warnings: ["duplicate"] });
  });

  it("warns about unusually large increases without blocking them", () => {
    expect(validateMileage(180_000, 170_000)).toEqual({ valid: true, errors: [], warnings: ["large-increase"] });
  });
});

describe("service calculations", () => {
  it("calculates the next service mileage", () => {
    expect(calculateNextServiceMileage(settings)).toBe(180_000);
  });

  it.each([
    [2_000, "on-track"],
    [1_000, "due-soon"],
    [0, "overdue"],
    [-200, "overdue"],
  ])("maps %s remaining km to %s", (remaining, status) => {
    expect(calculateServiceStatus(remaining, 10_000)).toBe(status);
  });

  it("uses ten percent when the interval is below 10,000 km", () => {
    expect(calculateServiceStatus(501, 5_000)).toBe("on-track");
    expect(calculateServiceStatus(500, 5_000)).toBe("due-soon");
  });
});

describe("driving-rate estimate", () => {
  it("calculates average daily mileage independent of input order", () => {
    const readings = [
      createReading(170_700, "2026-01-08T00:00:00.000Z"),
      createReading(170_000, "2026-01-01T00:00:00.000Z"),
    ];
    expect(calculateAverageDailyKm(readings)).toBe(100);
  });

  it("requires readings spanning at least seven days", () => {
    const readings = [
      createReading(170_500, "2026-01-06T00:00:00.000Z"),
      createReading(170_000, "2026-01-01T00:00:00.000Z"),
    ];
    expect(calculateAverageDailyKm(readings)).toBeUndefined();
  });

  it("does not estimate from zero movement", () => {
    const readings = [
      createReading(170_000, "2026-01-08T00:00:00.000Z"),
      createReading(170_000, "2026-01-01T00:00:00.000Z"),
    ];
    expect(calculateAverageDailyKm(readings)).toBeUndefined();
  });

  it("estimates the service date from remaining mileage", () => {
    const readings = [
      createReading(171_000, "2026-01-11T00:00:00.000Z"),
      createReading(170_000, "2026-01-01T00:00:00.000Z"),
    ];
    const summary = calculateServiceSummary(171_000, settings, readings, new Date("2026-01-11T00:00:00.000Z"));
    expect(summary.averageDailyKm).toBe(100);
    expect(summary.estimatedServiceDate?.toISOString()).toBe("2026-04-11T00:00:00.000Z");
  });

  it("returns not configured without current mileage or settings", () => {
    expect(calculateServiceSummary(undefined, settings, [])).toEqual({ status: "not-configured" });
    expect(calculateServiceSummary(170_000, undefined, [])).toEqual({ status: "not-configured" });
  });
});


describe("current mileage estimate", () => {
  it("adds about 2,000 km for one average month", () => {
    const reading = createReading(170_370, "2026-08-11T00:00:00.000Z");
    const averageMonthLater = new Date("2026-09-10T10:29:06.000Z");

    expect(estimateCurrentMileage(reading, averageMonthLater)).toBe(172_370);
  });

  it("does not subtract mileage when the reading date is in the future", () => {
    const reading = createReading(170_370, "2026-09-12T00:00:00.000Z");

    expect(estimateCurrentMileage(reading, new Date("2026-09-11T00:00:00.000Z"))).toBe(170_370);
  });

  it("returns undefined without a valid latest reading", () => {
    expect(estimateCurrentMileage(undefined)).toBeUndefined();
    expect(estimateCurrentMileage(createReading(170_370, "invalid"))).toBeUndefined();
  });
});

describe("adaptive mileage forecast", () => {
  const start = new Date("2026-01-01T00:00:00Z");
  const day = 86_400_000;
  const at = (days: number) => new Date(start.getTime() + days * day);
  const sample = (days: number, km: number) => createReading(km, at(days).toISOString());
  const history = [sample(0, 100_000), sample(20, 101_000), sample(60, 102_200)];
  const service = { id: "service" as const, lastServiceMileageKm: 100_000, serviceIntervalKm: 4_000 };

  it("uses distance divided by elapsed time with sparse readings, independent of order", () => {
    const rate = calculateDrivingRate([...history].reverse(), at(65));
    expect(rate.source).toBe("history");
    expect(rate.dailyKm).toBeCloseTo(2200 / 60);
    expect(rate.monthlyKm).toBeCloseTo(1116.02, 1);
    expect(rate.spanDays).toBe(60);
  });

  it("uses the same rate for current mileage and an anchored service date", () => {
    const first = calculateMileageForecast(history, service, at(65));
    const later = calculateMileageForecast(history, service, at(70));
    expect(first.estimatedCurrentMileageKm).toBe(102383);
    expect(first.summary.remainingKm).toBe(1617);
    expect(first.summary.averageDailyKm).toBe(first.drivingRate.dailyKm);
    expect(first.summary.estimatedServiceDate?.getTime()).toBeCloseTo(at(60 + 1800 / first.drivingRate.dailyKm).getTime(), 0);
    expect(later.estimatedCurrentMileageKm).toBe(102567);
    expect(later.summary.estimatedServiceDate).toEqual(first.summary.estimatedServiceDate);
  });

  it("keeps a default estimate but does not extrapolate a service date with insufficient history", () => {
    const forecast = calculateMileageForecast([sample(0, 100_000), sample(3, 100_100)], service, at(4));
    expect(forecast.drivingRate.source).toBe("default");
    expect(forecast.drivingRate.monthlyKm).toBe(2000);
    expect(forecast.summary.estimatedServiceDate).toBeUndefined();
  });

  it("learns zero driving without predicting an infinite service date", () => {
    const forecast = calculateMileageForecast([sample(0, 100_000), sample(10, 100_000)], service, at(30));
    expect(forecast.drivingRate).toMatchObject({ source: "history", dailyKm: 0 });
    expect(forecast.estimatedCurrentMileageKm).toBe(100_000);
    expect(forecast.summary.estimatedServiceDate).toBeUndefined();
  });

  it("adapts toward more recent driving as intervals accumulate", () => {
    const readings = [sample(0, 100_000), sample(30, 103_000), sample(60, 106_000),
      sample(90, 106_300), sample(120, 106_600), sample(150, 106_900), sample(180, 107_200)];
    const rate = calculateDrivingRate(readings, at(180));
    expect(rate.dailyKm).toBeGreaterThan(10);
    expect(rate.dailyKm).toBeLessThan(7200 / 180);
  });

  it("ignores future readings, does not overweight same-time duplicates, and falls back on invalid sequences", () => {
    const rate = calculateDrivingRate(history, at(65));
    expect(calculateDrivingRate([...history, sample(60, 102_200), sample(80, 999_999)], at(65)).dailyKm).toBe(rate.dailyKm);
    expect(calculateDrivingRate([...history, sample(61, 100_000)], at(65)).source).toBe("default");
    expect(calculateDrivingRate([...history, sample(60, 102_201)], at(65)).source).toBe("default");
  });

  it("recomputes after editing/deleting readings and respects the last service marker", () => {
    const serviced = { ...history[1]!, servicePerformed: true };
    const forecast = calculateMileageForecast([history[0]!, serviced, history[2]!], service, at(65));
    expect(forecast.summary.nextServiceMileageKm).toBe(105_000);
    expect(calculateMileageForecast([history[0]!], service, at(65)).drivingRate.source).toBe("default");
  });

  it("can evaluate past predictions without seeing the held-out reading", () => {
    const predicted = calculateMileageForecast(history.slice(0, 2), service, at(60)).estimatedCurrentMileageKm!;
    const baseline = estimateCurrentMileage(history[1], at(60))!;
    const observed = history[2]!.mileageKm;
    expect(Math.abs(predicted - observed)).toBeLessThan(Math.abs(baseline - observed));
    expect(backtestLatestMileage(history, at(65))).toBe(predicted - observed);
    expect(backtestLatestMileage(history.slice(0, 2), at(65))).toBeUndefined();
  });
});
