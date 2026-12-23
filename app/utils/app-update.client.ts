import type { IAppUpdateInstallResult, IAppUpdateProgress, IAppUpdateResult } from "~/types/app-update";
import type { ICapacitorWidgetBridge } from "~/types/car-widget";

const PLUGIN = "AppUpdate";
function bridge(): ICapacitorWidgetBridge | undefined {
  if (typeof window === "undefined") return undefined;
  const capacitor = (window as unknown as { Capacitor?: ICapacitorWidgetBridge }).Capacitor;
  return capacitor?.isNativePlatform?.() && capacitor.isPluginAvailable?.(PLUGIN) && capacitor.nativePromise
    ? capacitor : undefined;
}

export function isAppUpdateAvailable(): boolean { return bridge() !== undefined; }

async function invoke<T>(method: string): Promise<T> {
  const native = bridge();
  if (!native?.nativePromise) throw new Error("Android app updates are unavailable.");
  return native.nativePromise<T>(PLUGIN, method, {});
}

export const checkAppUpdate = () => invoke<IAppUpdateResult>("check");
export const getAppUpdateProgress = () => invoke<IAppUpdateProgress>("getProgress");
export const downloadAppUpdate = () => invoke<void>("download");
export const installAppUpdate = () => invoke<IAppUpdateInstallResult>("install");
