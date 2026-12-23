export interface IAppUpdateResult {
  status: "current" | "pending" | "available";
  installedVersion: string;
  version?: string;
  notes?: string;
  size?: number;
}

export interface IAppUpdateProgress {
  bytes: number;
  total: number;
}

export interface IAppUpdateInstallResult {
  status: "permission" | "installer";
}
