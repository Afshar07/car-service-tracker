import type { ICapacitorWidgetBridge } from "~/types/car-widget";
import type { IServiceReminderPlan } from "~/utils/service-reminder";

export interface IServiceReminderStatus { enabled: boolean; permitted: boolean }
function getBridge(): ICapacitorWidgetBridge | undefined {
  if (!import.meta.client) return;
  const bridge = (window as unknown as { Capacitor?: ICapacitorWidgetBridge }).Capacitor;
  if (bridge?.isNativePlatform?.() && bridge.isPluginAvailable?.("ServiceReminder") && bridge.nativePromise) return bridge;
}
export function isServiceReminderAvailable(): boolean { return !!getBridge() }
export async function getServiceReminderStatus(): Promise<IServiceReminderStatus> {
  const bridge = getBridge();
  return await bridge?.nativePromise?.<IServiceReminderStatus>("ServiceReminder", "getStatus", {}) ?? { enabled: false, permitted: false };
}
export async function setServiceReminderEnabled(enabled: boolean): Promise<IServiceReminderStatus> {
  const bridge = getBridge();
  return await bridge?.nativePromise?.<IServiceReminderStatus>("ServiceReminder", "setEnabled", { enabled }) ?? { enabled: false, permitted: false };
}
export async function syncServiceReminder(plan: IServiceReminderPlan | null): Promise<void> {
  try {
    await getBridge()?.nativePromise?.("ServiceReminder", "sync", plan ?? {});
  } catch (error) {
    console.warn("Could not update service reminders.", error);
  }
}
