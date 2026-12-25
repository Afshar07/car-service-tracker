<script setup lang="ts">
import { getServiceReminderStatus, isServiceReminderAvailable, setServiceReminderEnabled } from "~/utils/service-reminder.client";
const props = defineProps<{ open: boolean; valid: boolean }>();
const available = ref(false);
const enabled = ref(false);
const permitted = ref(false);
const reminderBusy = ref(false);
const reminderError = ref("");
async function refreshReminders() {
  available.value = isServiceReminderAvailable();
  if (!available.value) return;
  try {
    const status = await getServiceReminderStatus();
    enabled.value = status.enabled;
    permitted.value = status.permitted;
  } catch { reminderError.value = "Could not read notification settings."; }
}
watch(() => props.open, open => { if (open) void refreshReminders(); }, { immediate: true });
async function toggleReminder() {
  reminderBusy.value = true;
  reminderError.value = "";
  try {
    const status = await setServiceReminderEnabled(!enabled.value);
    enabled.value = status.enabled;
    permitted.value = status.permitted;
    if (!status.permitted && !enabled.value) reminderError.value = "Allow Car Service notifications in Android settings.";
  } catch { reminderError.value = "Could not change notifications. Try again."; }
  finally { reminderBusy.value = false; }
}
const lastService = defineModel<string>("lastService", { required: true });
const interval = defineModel<string>("interval", { required: true });
const emit = defineEmits<{ close: []; save: [] }>();
</script>
<template>
  <AppDialog :open="open" label="Service settings" @close="emit('close')">
      <form class="settings" @submit.prevent="emit('save')">
        <header class="panel-header">
          <div><p class="eyebrow">Service schedule</p><h2>Set your countdown</h2></div>
          <button class="icon-button" type="button" aria-label="Close" @click="emit('close')">×</button>
        </header>
        <label class="form-field">
          <span>Last service mileage</span>
          <div><input v-model="lastService" inputmode="numeric" pattern="[0-9]*" required><b>km</b></div>
          <small>The odometer reading when the car was last serviced.</small>
        </label>
        <label class="form-field">
          <span>Service every</span>
          <div><input v-model="interval" inputmode="numeric" pattern="[0-9]*" required><b>km</b></div>
          <small>Your mechanic or manufacturer’s recommended interval.</small>
        </label>
        <div v-if="available" class="form-field">
          <span>Service reminders</span>
          <small>Get a notification when service is estimated to be near or due. Forecasts update with your mileage log.</small>
          <button type="button" class="button button--secondary button--full" role="switch" :aria-checked="enabled" :disabled="reminderBusy" @click="toggleReminder">{{ enabled ? "Turn off reminders" : "Enable reminders" }}</button>
          <small v-if="enabled && !permitted">Notifications are blocked in Android settings.</small>
          <small v-if="reminderError" role="status">{{ reminderError }}</small>
        </div>
        <button class="button button--primary button--full" type="submit" :disabled="!valid">Save service settings</button>
      </form>
  </AppDialog>
</template>
