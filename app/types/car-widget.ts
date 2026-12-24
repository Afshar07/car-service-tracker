import type { TServiceStatus } from "~/types/car";

export type TCarWidgetVariant = "overview" | "compact";

export interface ICarWidgetState {
  estimatedMileageKm?: number;
  remainingKm?: number;
  remainingFraction?: number;
  estimatedServiceDateLabel?: string;
  status: TServiceStatus;
  updatedAt: string;
}

export interface ICarWidgetPinResult {
  supported: boolean;
  requested: boolean;
}

export interface ICarWidgetStatus {
  isAdded: boolean;
  widgetCount: number;
  overviewCount?: number;
  compactCount?: number;
}

export interface ICapacitorWidgetBridge {
  isNativePlatform?: () => boolean;
  isPluginAvailable?: (pluginName: string) => boolean;
  nativePromise?: <TResult>(
    pluginName: string,
    methodName: string,
    options: object,
  ) => Promise<TResult>;
}
