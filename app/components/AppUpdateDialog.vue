<script setup lang="ts">
import type { IAppUpdateProgress, IAppUpdateResult } from "~/types/app-update";
import { checkAppUpdate, downloadAppUpdate, getAppUpdateProgress, installAppUpdate } from "~/utils/app-update.client";
import { summarizeReleaseNotes } from "~/utils/release-notes";

const props = defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: [] }>();
const result = ref<IAppUpdateResult>();
const phase = ref<"checking" | "result" | "downloading" | "ready" | "error">("checking");
const progress = ref<IAppUpdateProgress>({ bytes: 0, total: 0 });
const errorMessage = ref("");
const installMessage = ref("");
const installing = ref(false);
const busy = computed(() => phase.value === "checking" || phase.value === "downloading" || installing.value);
const percentage = computed(() => progress.value.total > 0
  ? Math.min(100, Math.floor(100 * progress.value.bytes / progress.value.total)) : 0);
const notes = computed(() => summarizeReleaseNotes(result.value?.notes ?? ""));
let poll: ReturnType<typeof setInterval> | undefined;
function stopPolling(): void {
  if (poll !== undefined) clearInterval(poll);
  poll = undefined;
}
function formatSize(bytes: number): string { return (bytes / (1024 * 1024)).toFixed(1) + " MB"; }
function errorText(error: unknown): string { return error instanceof Error ? error.message : String(error); }

async function check(): Promise<void> {
  phase.value = "checking";
  result.value = undefined;
  errorMessage.value = "";
  installMessage.value = "";
  try {
    result.value = await checkAppUpdate();
    phase.value = "result";
  } catch (error) {
    errorMessage.value = errorText(error);
    phase.value = "error";
  }
}

async function download(): Promise<void> {
  phase.value = "downloading";
  errorMessage.value = "";
  progress.value = { bytes: 0, total: result.value?.size ?? 0 };
  poll = setInterval(async () => {
    try { if (phase.value === "downloading") progress.value = await getAppUpdateProgress(); }
    catch { /* The download promise reports failures. */ }
  }, 250);
  try {
    await downloadAppUpdate();
    phase.value = "ready";
  } catch (error) {
    errorMessage.value = errorText(error);
    phase.value = "result";
  } finally { stopPolling(); }
}
async function install(): Promise<void> {
  installing.value = true;
  errorMessage.value = "";
  try {
    const response = await installAppUpdate();
    installMessage.value = response.status === "permission"
      ? "Allow updates from Car Service Tracker in Android settings, return here, then tap Install update again."
      : "Finish installing in Android's installer. Your existing mileage history is kept.";
  } catch (error) { errorMessage.value = errorText(error); }
  finally { installing.value = false; }
}

watch(() => props.open, open => {
  if (open && phase.value !== "ready") void check();
});
onBeforeUnmount(stopPolling);
</script>

<template>
  <AppDialog :open="open" label="App updates" :busy="busy" @close="emit('close')">
    <header class="panel-header">
      <div><p class="eyebrow">Car Service</p><h2>App updates</h2></div>
      <button class="icon-button" type="button" aria-label="Close updates" :disabled="busy" @click="emit('close')">×</button>
    </header>
    <div v-if="phase === 'checking'" class="update-card" role="status">
      <strong>Checking for the latest version…</strong>
      <progress class="update-progress" aria-label="Checking for updates" />
      <p class="helper">Looking for a signed Android release.</p>
    </div>
    <template v-else-if="result?.status === 'available'">
      <div class="update-card">
        <p class="eyebrow">{{ phase === 'ready' ? 'Ready to install' : 'New version available' }}</p>
        <div class="update-version"><strong>v{{ result.version }}</strong><span>From v{{ result.installedVersion }}</span></div>
        <p class="helper">{{ result.size ? formatSize(result.size) + ' · ' : '' }}Your mileage history stays on this device.</p>
      </div>
      <section v-if="notes.length" class="update-notes" aria-label="What's new">
        <h3>What's new</h3>
        <ul><li v-for="(note, index) in notes" :key="index">{{ note }}</li></ul>
      </section>
      <div v-if="phase === 'downloading'" class="update-card">
        <div class="update-version"><strong>{{ percentage === 100 ? 'Verifying…' : 'Downloading…' }}</strong><span>{{ percentage }}%</span></div>
        <progress class="update-progress" :value="percentage" max="100" aria-label="Download progress" />
        <p class="helper">{{ formatSize(progress.bytes) }} of {{ formatSize(progress.total) }}</p>
      </div>
      <button v-else-if="phase === 'ready'" class="button button--primary button--full" type="button" :disabled="installing" @click="install">Install update</button>
      <button v-else class="button button--primary button--full" type="button" @click="download">{{ errorMessage ? 'Retry download' : 'Download update' }}</button>
      <p v-if="installMessage" class="helper" role="status">{{ installMessage }}</p>
      <a class="helper" href="https://github.com/Afshar07/car-service-tracker/releases" target="_blank" rel="noopener noreferrer">Full release notes ↗</a>
    </template>
    <div v-else-if="phase === 'result' && result?.status === 'current'" class="update-card" role="status">
      <p class="eyebrow">All caught up</p><strong>You're on the latest version.</strong><p class="helper">Installed v{{ result.installedVersion }}</p>
    </div>
    <div v-else-if="result?.status === 'pending'" class="update-card">
      <strong>Version {{ result.version }} is being prepared.</strong>
      <p class="helper">The signed APK is not published yet.</p>
      <button class="button button--secondary button--full" type="button" @click="check">Check again</button>
    </div>
    <p v-if="errorMessage" class="error-message" role="alert">{{ errorMessage }}</p>
    <button v-if="phase === 'error'" class="button button--secondary button--full" type="button" @click="check">Try again</button>
  </AppDialog>
</template>
