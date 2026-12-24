<script setup lang="ts">
import type { IMileageReading, IServiceSettings } from "~/types/car";
import type { TCarWidgetVariant } from "~/types/car-widget";
import {
  backtestLatestMileage,
  calculateMileageForecast,
  resolveEffectiveServiceSettings,
} from "~/utils/mileage";
import {
  getCarWidgetStatus,
  isNativeWidgetAvailable,
  requestCarWidgetPin,
} from "~/utils/car-widget.client";

import { isAppUpdateAvailable } from "~/utils/app-update.client";
import { createMileageBackup } from "~/utils/mileage-backup";
import { exportMileageJson } from "~/utils/mileage-backup.client";

const {
  readings,
  serviceSettings,
  currentMileageKm,
  loaded,
  backupWarning,
  refreshWidget,
  importHistory,
  load,
  addReading,
  updateReading,
  removeReading,
  updateServiceSettings,
} = useCarData();

const transferBusy = ref(false);
const transferMessage = ref("");
const transferError = ref("");
const loadError = ref("");
const appVersion = useAppConfig().version;
const showMenu = ref(false);
const showBackup = ref(false);
const canUpdate = ref(false);
const showUpdates = ref(false);

async function exportHistory(): Promise<void> {
  transferBusy.value = true;
  transferMessage.value = "";
  transferError.value = "";
  try {
    await exportMileageJson(JSON.stringify(createMileageBackup(readings.value, serviceSettings.value), null, 2));
    transferMessage.value = "Mileage history exported. Keep the JSON file to restore it later.";
  }
  catch {
    transferError.value = "Could not export mileage history. Please try again.";
  }
  finally {
    transferBusy.value = false;
  }
}

async function importFile(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) return;
  transferMessage.value = "";
  transferError.value = "";
  transferBusy.value = true;
  try {
    if (file.size > 10 * 1024 * 1024) throw new Error("Choose a JSON backup smaller than 10 MB.");
    const count = await importHistory(await file.text());
    forecastTime.value = new Date();
    transferMessage.value = `Imported ${count} ${count === 1 ? "reading" : "readings"}. Existing readings and service settings were kept.`;
  }
  catch (error) {
    transferError.value = error instanceof Error ? error.message : "Could not import mileage history.";
  }
  finally {
    transferBusy.value = false;
    input.value = "";
  }
}

const showCapture = ref(false);
const showSettings = ref(false);
const showEditing = ref(false);
const saving = ref(false);
const editingReading = ref<IMileageReading>();
const lastServiceMileageInput = ref("");
const serviceIntervalInput = ref("10000");
const widgetAvailable = ref(false);
const overviewAdded = ref(false);
const compactAdded = ref(false);
const widgetPinMessage = ref("");

const forecastTime = ref(new Date());
let forecastTimer: ReturnType<typeof setInterval> | undefined;
const forecast = computed(() =>
  calculateMileageForecast(readings.value, serviceSettings.value, forecastTime.value),
);
const estimatedCurrentMileageKm = computed(() => forecast.value.estimatedCurrentMileageKm);
const drivingRate = computed(() => forecast.value.drivingRate);
const previousForecastError = computed(() => backtestLatestMileage(readings.value, forecastTime.value));
const isMileageEstimated = computed(() =>
  currentMileageKm.value !== undefined
  && estimatedCurrentMileageKm.value !== undefined
  && estimatedCurrentMileageKm.value > currentMileageKm.value,
);

const effectiveServiceSettings = computed<IServiceSettings | undefined>(() =>
  resolveEffectiveServiceSettings(readings.value, serviceSettings.value),
);

const summary = computed(() => forecast.value.summary);

const statusLabel = computed(() => ({
  "on-track": "On track",
  "due-soon": "Due soon",
  overdue: "Service overdue",
  "not-configured": "Set up service",
}[summary.value.status]));

const settingsValid = computed(() => {
  const lastService = Number(lastServiceMileageInput.value);
  const interval = Number(serviceIntervalInput.value);
  return Number.isInteger(lastService) && lastService >= 0 && Number.isInteger(interval) && interval > 0;
});

function formatNumber(value: number | undefined): string {
  return value === undefined ? "—" : new Intl.NumberFormat("en-US").format(Math.abs(Math.round(value)));
}

function formatDate(value: string | Date): string {
  return new Intl.DateTimeFormat("en", { day: "numeric", month: "short", year: "numeric" }).format(new Date(value));
}

function formatJalaliDate(value: string | Date): string {
  const parts = new Intl.DateTimeFormat("fa-IR", {
    calendar: "persian",
    numberingSystem: "latn",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(new Date(value));
  const datePart = (type: Intl.DateTimeFormatPartTypes) =>
    parts.find(part => part.type === type)?.value ?? "";
  return `${datePart("year")}/${datePart("month")}/${datePart("day")}`;
}

function openSettings(): void {
  lastServiceMileageInput.value = effectiveServiceSettings.value?.lastServiceMileageKm.toString()
    ?? currentMileageKm.value?.toString()
    ?? "";
  serviceIntervalInput.value = serviceSettings.value?.serviceIntervalKm.toString() ?? "10000";
  showSettings.value = true;
}

async function refreshWidgetStatus(): Promise<void> {
  if (!isNativeWidgetAvailable()) {
    widgetAvailable.value = false;
    return;
  }

  const status = await getCarWidgetStatus();
  widgetAvailable.value = true;
  overviewAdded.value = (status.overviewCount ?? status.widgetCount) > 0;
  compactAdded.value = (status.compactCount ?? 0) > 0;
}

function handleVisibilityChange(): void {
  if (document.visibilityState === "visible") {
    forecastTime.value = new Date();
    void refreshWidget();
    void refreshWidgetStatus();
  }
}

async function addWidget(variant: TCarWidgetVariant): Promise<void> {
  widgetPinMessage.value = "";
  const result = await requestCarWidgetPin(variant);
  widgetPinMessage.value = result.requested
    ? "Choose where to place the widget on your home screen."
    : "Your launcher does not support adding widgets from inside the app. Add it from the home-screen widget picker.";
}

async function saveReading(reading: IMileageReading): Promise<void> {
  saving.value = true;
  await addReading(reading);
  forecastTime.value = new Date();
  saving.value = false;
  showCapture.value = false;
  if (!serviceSettings.value) openSettings();
}

async function saveEditedReading(reading: IMileageReading): Promise<void> {
  saving.value = true;
  await updateReading(reading);
  forecastTime.value = new Date();
  saving.value = false;
  showEditing.value = false;
}

async function saveSettings(): Promise<void> {
  if (!settingsValid.value) return;
  const settings: IServiceSettings = {
    id: "service",
    lastServiceMileageKm: Number(lastServiceMileageInput.value),
    serviceIntervalKm: Number(serviceIntervalInput.value),
  };
  await updateServiceSettings(settings);
  showSettings.value = false;
}

const { pendingDelete, deleting, deleteError, requestDelete, cancelDelete, confirmDelete } = useReadingDeletion(removeReading);
const menuDestination = ref<"service" | "backup" | "updates">();
function selectMenu(destination: "service" | "backup" | "updates"): void {
  showMenu.value = false;
  menuDestination.value = destination;
}
function finishMenuNavigation(): void {
  if (menuDestination.value === "service") openSettings();
  else if (menuDestination.value === "backup") showBackup.value = true;
  else if (menuDestination.value === "updates") showUpdates.value = true;
  menuDestination.value = undefined;
}

onMounted(async () => {
  canUpdate.value = isAppUpdateAvailable();
  try {
    await load();
  }
  catch {
    loadError.value = "Could not load your saved history. Close and reopen the app to try again. Your automatic backup has been kept.";
    return;
  }
  forecastTime.value = new Date();
  forecastTimer = setInterval(() => { forecastTime.value = new Date(); }, 60_000);
  await refreshWidgetStatus();
  document.addEventListener("visibilitychange", handleVisibilityChange);
});

onBeforeUnmount(() => {
  if (forecastTimer !== undefined) clearInterval(forecastTimer);
  document.removeEventListener("visibilitychange", handleVisibilityChange);
});
</script>

<template>
  <main class="app-shell">
    <header class="topbar">
      <a class="brand" href="/" aria-label="Car Service home">
        <span class="brand__mark">CS</span>
        <span>Car Service</span>
      </a>
      <button class="icon-button" type="button" aria-label="Open menu" :aria-expanded="showMenu" aria-haspopup="dialog" @click="showMenu = true">☰</button>
    </header>

    <p v-if="loadError" class="error-message" role="alert">{{ loadError }}</p>
    <div v-else-if="!loaded" class="loading-page">Loading your car data…</div>

    <template v-else>
      <section class="hero-card" :data-status="summary.status">
        <div class="hero-card__top">
          <span class="status-pill">{{ statusLabel }}</span>
          <span v-if="summary.nextServiceMileageKm" class="muted">Next at {{ formatNumber(summary.nextServiceMileageKm) }} km</span>
        </div>

        <div v-if="estimatedCurrentMileageKm !== undefined" class="current-mileage">
          <span>{{ isMileageEstimated ? "Estimated current mileage" : "Current mileage" }}</span>
          <strong>{{ formatNumber(estimatedCurrentMileageKm) }}</strong>
          <b>km</b>
          <small class="current-mileage__basis">
            {{ drivingRate.source === "history" ? "Learned from your history" : "Default until you have a week of history" }} ·
            {{ formatNumber(drivingRate.monthlyKm) }} km/month
            <template v-if="isMileageEstimated"> · Last confirmed at {{ formatNumber(currentMileageKm) }} km</template>
          </small>
          <small v-if="previousForecastError !== undefined" class="current-mileage__basis">
            Last reading backtest: {{ previousForecastError === 0 ? "exact" : formatNumber(previousForecastError) + " km " + (previousForecastError > 0 ? "high" : "low") }}
          </small>
        </div>
        <div v-else class="empty-hero">
          <p class="eyebrow">Start here</p>
          <h1>Never lose track of your mileage again.</h1>
          <p>Photograph your dashboard, confirm the number, and we’ll keep the service countdown.</p>
        </div>

        <div v-if="summary.remainingKm !== undefined" class="service-countdown">
          <div>
            <span>{{ summary.remainingKm <= 0 ? "Overdue by" : "Until service" }}</span>
            <strong>{{ formatNumber(summary.remainingKm) }} km</strong>
          </div>
          <div v-if="summary.estimatedServiceDate">
            <span>Estimated date</span>
            <strong>{{ formatDate(summary.estimatedServiceDate) }}</strong>
          </div>
        </div>

        <button class="button button--accent button--full" type="button" @click="showCapture = true">
          <span class="button__icon">＋</span> Add mileage
        </button>
      </section>

      <section v-if="widgetAvailable && (!overviewAdded || !compactAdded)" class="setup-card widget-card">
        <div>
          <strong>Home-screen widgets</strong>
          <p>Pick a glanceable service dial or the full mileage overview.</p>
          <p v-if="widgetPinMessage" class="widget-card__message">{{ widgetPinMessage }}</p>
          <div class="widget-card__choices">
            <button v-if="!compactAdded" class="button button--secondary" type="button" @click="addWidget('compact')">Service dial · 2 × 2</button>
            <button v-if="!overviewAdded" class="button button--secondary" type="button" @click="addWidget('overview')">Overview · 4 × 2</button>
          </div>
        </div>
      </section>

      <section v-if="!serviceSettings && currentMileageKm !== undefined" class="setup-card">
        <div>
          <strong>Set your service interval</strong>
          <p>Tell us when the car was last serviced to start the countdown.</p>
        </div>
        <button class="button button--secondary" type="button" @click="openSettings">Set up</button>
      </section>

      <section class="history-section">
        <div class="section-heading">
          <div>
            <p class="eyebrow">Logbook</p>
            <h2>Mileage history</h2>
          </div>
          <span>{{ readings.length }} {{ readings.length === 1 ? "reading" : "readings" }}</span>
        </div>

        <div v-if="readings.length" class="history-list">
          <article v-for="(reading, index) in readings" :key="reading.id" class="history-item">
            <span class="history-item__dot" />
            <div>
              <strong>
                {{ formatNumber(reading.mileageKm) }} km
                <span v-if="reading.servicePerformed" class="service-badge">Serviced</span>
              </strong>
              <span>{{ formatDate(reading.recordedAt) }}</span>
              <span class="history-item__jalali" dir="ltr">{{ formatJalaliDate(reading.recordedAt) }}</span>
              <small v-if="index < readings.length - 1">
                +{{ formatNumber(reading.mileageKm - readings[index + 1]!.mileageKm) }} km
              </small>
            </div>
            <div class="history-item__actions">
              <button class="icon-button icon-button--quiet" type="button" aria-label="Edit reading" @click="editingReading = reading; showEditing = true">✎</button>
              <button class="icon-button icon-button--quiet" type="button" aria-label="Delete reading" @click="requestDelete(reading)">×</button>
            </div>
          </article>
        </div>
        <div v-else class="empty-list">
          <span>◎</span>
          <strong>No readings yet</strong>
          <p>Your confirmed mileage readings will appear here.</p>
        </div>
      </section>
    </template>

    <AppDialog :open="showCapture" label="Add mileage" :busy="saving" @close="showCapture = false">
        <MileageCapture :previous-mileage-km="currentMileageKm" @save="saveReading" @cancel="showCapture = false" />
        <p v-if="saving" class="helper">Saving…</p>
    </AppDialog>

    <AppDialog :open="showEditing" label="Edit mileage" :busy="saving" @close="showEditing = false" @closed="editingReading = undefined">
        <MileageEditForm v-if="editingReading"
          :reading="editingReading"
          :readings="readings"
          @save="saveEditedReading"
          @cancel="showEditing = false"
        />
        <p v-if="saving" class="helper">Saving…</p>
    </AppDialog>

    <ServiceSettingsDialog :open="showSettings" v-model:last-service="lastServiceMileageInput" v-model:interval="serviceIntervalInput" :valid="settingsValid" @close="showSettings = false" @save="saveSettings" />
    <AppMenu :open="showMenu" :version="appVersion" :ready="loaded" :can-update="canUpdate" @close="showMenu = false" @select="selectMenu" @closed="finishMenuNavigation" />
    <AppUpdateDialog :open="showUpdates" @close="showUpdates = false" />
    <DataBackupDialog :open="showBackup" :busy="transferBusy" :message="transferMessage" :error="transferError" :warning="backupWarning" @close="showBackup = false" @export="exportHistory" @import="importFile" />
    <ConfirmDialog :open="!!pendingDelete" :message="pendingDelete ? `Delete the ${formatNumber(pendingDelete.mileageKm)} km reading?` : ''" :busy="deleting" :error="deleteError" @cancel="cancelDelete" @confirm="confirmDelete" />
  </main>
</template>
