<script setup lang="ts">
import { computed, ref } from 'vue'
import { IS_DEMO_MODE } from '../api/client'
import { DEMO_TEXT_PRESETS } from '../api/mockClient'
import { MAX_FILE_SIZE_BYTES, MAX_TEXT_LENGTH } from '../types/api'

type InputMode = 'excel' | 'text'

const props = defineProps<{
  busy: boolean
}>()

const emit = defineEmits<{
  submitExcel: [file: File]
  submitText: [text: string]
  modeChange: [mode: InputMode]
}>()

const mode = ref<InputMode>('excel')
const selectedFile = ref<File | null>(null)
const fileError = ref<string | null>(null)
const isDragging = ref(false)
const fileInputRef = ref<HTMLInputElement | null>(null)
const tabExcelRef = ref<HTMLButtonElement | null>(null)
const tabTextRef = ref<HTMLButtonElement | null>(null)

const pastedText = ref('')
const textError = ref<string | null>(null)

const trimmedLength = computed(() => pastedText.value.trim().length)
const isTextTooLong = computed(() => trimmedLength.value > MAX_TEXT_LENGTH)

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

function validateFile(file: File): string | null {
  const lower = file.name.toLowerCase()
  if (!lower.endsWith('.xls') && !lower.endsWith('.xlsx')) {
    return 'Unsupported file format. Please choose an .xls or .xlsx spreadsheet.'
  }
  if (file.size === 0) {
    return 'This file is empty. Please choose a non-empty .xls or .xlsx file.'
  }
  if (file.size > MAX_FILE_SIZE_BYTES) {
    return 'This file exceeds the 10 MB limit. Please upload a smaller spreadsheet.'
  }
  return null
}

function selectFile(file: File | null) {
  fileError.value = null
  if (!file) {
    selectedFile.value = null
    return
  }
  const err = validateFile(file)
  if (err) {
    selectedFile.value = null
    fileError.value = err
    return
  }
  selectedFile.value = file
}

function onFileChange(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0] ?? null
  selectFile(file)
  target.value = ''
}

function onDrop(event: DragEvent) {
  isDragging.value = false
  const file = event.dataTransfer?.files?.[0] ?? null
  if (file) {
    selectFile(file)
  }
}

function clearFile() {
  selectedFile.value = null
  fileError.value = null
  if (fileInputRef.value) {
    fileInputRef.value.value = ''
  }
}

function triggerFilePicker() {
  fileInputRef.value?.click()
}

function handleSubmitExcel() {
  fileError.value = null
  if (!selectedFile.value) {
    fileError.value = 'Please choose an .xls or .xlsx spreadsheet first.'
    return
  }
  const err = validateFile(selectedFile.value)
  if (err) {
    fileError.value = err
    return
  }
  emit('submitExcel', selectedFile.value)
}

function handleSubmitText() {
  textError.value = null
  const trimmed = pastedText.value.trim()
  const len = trimmed.length
  if (len === 0) {
    textError.value = 'Please paste a job description or requirement text before analyzing.'
    return
  }
  if (len > MAX_TEXT_LENGTH) {
    textError.value = `Text is ${len.toLocaleString()} characters. Please keep it within ${MAX_TEXT_LENGTH.toLocaleString()} characters.`
    return
  }
  emit('submitText', trimmed)
}

function setMode(nextMode: InputMode, focusTab = false) {
  if (nextMode !== mode.value) {
    mode.value = nextMode
    emit('modeChange', nextMode)
  }
  if (focusTab) {
    if (nextMode === 'excel') {
      tabExcelRef.value?.focus()
    } else {
      tabTextRef.value?.focus()
    }
  }
}

function onTabKeydown(event: KeyboardEvent) {
  if (event.key === 'ArrowRight' || event.key === 'ArrowLeft') {
    event.preventDefault()
    setMode(mode.value === 'excel' ? 'text' : 'excel', true)
  } else if (event.key === 'Home') {
    event.preventDefault()
    setMode('excel', true)
  } else if (event.key === 'End') {
    event.preventDefault()
    setMode('text', true)
  }
}

function loadDemoExcel(filename: string) {
  if (!IS_DEMO_MODE) return
  const synthetic = new File(
    ['Simulated spreadsheet payload for demo mode'],
    filename,
    {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    },
  )
  selectFile(synthetic)
  emit('submitExcel', synthetic)
}

function fillDemoText(preset: keyof typeof DEMO_TEXT_PRESETS) {
  if (!IS_DEMO_MODE) return
  pastedText.value = DEMO_TEXT_PRESETS[preset]
  textError.value = null
}
</script>

<template>
  <section class="panel" aria-labelledby="step-input-heading">
    <div class="panel-header">
      <span class="step-pill">Step 1</span>
      <h2 id="step-input-heading" class="panel-title">Provide job posting(s)</h2>
    </div>
    <p class="panel-subtitle">
      Upload an Excel job table or paste job requirement text. CanIApply extracts
      mandatory requirements and links each check to the original wording.
    </p>

    <div
      class="mode-tabs"
      role="tablist"
      aria-label="Choose job input method"
      @keydown="onTabKeydown"
    >
      <button
        id="tab-excel"
        ref="tabExcelRef"
        type="button"
        role="tab"
        class="mode-tab"
        :class="{ active: mode === 'excel' }"
        :aria-selected="mode === 'excel'"
        :tabindex="mode === 'excel' ? 0 : -1"
        aria-controls="panel-excel"
        @click="setMode('excel')"
      >
        <span aria-hidden="true">▤</span>
        Upload Excel (.xls / .xlsx)
      </button>
      <button
        id="tab-text"
        ref="tabTextRef"
        type="button"
        role="tab"
        class="mode-tab"
        :class="{ active: mode === 'text' }"
        :aria-selected="mode === 'text'"
        :tabindex="mode === 'text' ? 0 : -1"
        aria-controls="panel-text"
        @click="setMode('text')"
      >
        <span aria-hidden="true">¶</span>
        Paste job text
      </button>
    </div>

    <!-- Excel Upload Tab -->
    <div
      v-show="mode === 'excel'"
      id="panel-excel"
      role="tabpanel"
      aria-labelledby="tab-excel"
      class="tab-body"
    >
      <label for="excel-file-input" class="field-label">
        Job spreadsheet (.xls or .xlsx, max 10 MB)
      </label>

      <div
        class="dropzone"
        :class="{ dragging: isDragging, 'has-file': !!selectedFile, 'has-error': !!fileError }"
        @dragover.prevent="isDragging = true"
        @dragleave.prevent="isDragging = false"
        @drop.prevent="onDrop"
      >
        <input
          id="excel-file-input"
          ref="fileInputRef"
          type="file"
          tabindex="-1"
          accept=".xls,.xlsx,application/vnd.ms-excel,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
          class="sr-only-input"
          aria-describedby="excel-file-hint"
          @change="onFileChange"
        />

        <div v-if="!selectedFile" class="dropzone-empty">
          <p class="dropzone-title">Drag and drop an Excel file here</p>
          <p id="excel-file-hint" class="field-hint">
            Supports <code>.xls</code> and <code>.xlsx</code> files up to 10 MB.
          </p>
          <button
            type="button"
            class="btn btn-secondary"
            @click="triggerFilePicker"
          >
            Choose file
          </button>
        </div>

        <div v-else class="selected-file">
          <div class="selected-file-meta">
            <span class="file-name">{{ selectedFile.name }}</span>
            <span class="file-size">{{ formatBytes(selectedFile.size) }}</span>
          </div>
          <div class="selected-file-actions">
            <button
              type="button"
              class="btn btn-secondary btn-sm"
              @click="triggerFilePicker"
            >
              Replace
            </button>
            <button
              type="button"
              class="btn btn-ghost btn-sm"
              @click="clearFile"
            >
              Remove
            </button>
          </div>
        </div>
      </div>

      <p v-if="fileError" class="field-error" role="alert">
        <span aria-hidden="true">⚠</span> {{ fileError }}
      </p>

      <div v-if="IS_DEMO_MODE" class="demo-shortcuts" aria-label="Demo Excel scenarios">
        <span class="demo-shortcuts-label">Demo Excel scenarios:</span>
        <button
          type="button"
          class="chip-btn"
          @click="loadDemoExcel('demo-graduate-roles.xlsx')"
        >
          Sample roles (EN + 中文)
        </button>
        <button
          type="button"
          class="chip-btn"
          @click="loadDemoExcel('demo-empty.xlsx')"
        >
          Empty result
        </button>
        <button
          type="button"
          class="chip-btn"
          @click="loadDemoExcel('demo-fail.xlsx')"
        >
          Failure timeout
        </button>
      </div>

      <div class="panel-actions">
        <button
          type="button"
          class="btn btn-primary"
          :disabled="!selectedFile"
          @click="handleSubmitExcel"
        >
          {{ props.busy ? 'Restart analysis with this file' : 'Analyze spreadsheet' }}
        </button>
      </div>
    </div>

    <!-- Paste Text Tab -->
    <div
      v-show="mode === 'text'"
      id="panel-text"
      role="tabpanel"
      aria-labelledby="tab-text"
      class="tab-body"
    >
      <div class="label-row">
        <label for="job-text-input" class="field-label">
          Job posting or requirements text
        </label>
        <span
          class="char-count"
          :class="{ 'is-over': isTextTooLong }"
          aria-live="polite"
        >
          {{ trimmedLength.toLocaleString() }} / {{ MAX_TEXT_LENGTH.toLocaleString() }} characters
        </span>
      </div>

      <textarea
        id="job-text-input"
        v-model="pastedText"
        rows="7"
        class="textarea-input"
        :class="{ 'input-error': !!textError || isTextTooLong }"
        placeholder="Paste the job description, qualifications, or eligibility section here (English or Chinese)…"
        aria-describedby="job-text-hint"
        @input="textError = null"
      />
      <p id="job-text-hint" class="field-hint">
        1 to {{ MAX_TEXT_LENGTH.toLocaleString() }} characters (after trimming whitespace).
      </p>

      <p v-if="textError" class="field-error" role="alert">
        <span aria-hidden="true">⚠</span> {{ textError }}
      </p>

      <div v-if="IS_DEMO_MODE" class="demo-shortcuts" aria-label="Demo text presets">
        <span class="demo-shortcuts-label">Demo text presets:</span>
        <button
          type="button"
          class="chip-btn"
          @click="fillDemoText('mixed')"
        >
          Mixed roles (EN + 中文)
        </button>
        <button
          type="button"
          class="chip-btn"
          @click="fillDemoText('empty')"
        >
          Empty result
        </button>
        <button
          type="button"
          class="chip-btn"
          @click="fillDemoText('fail')"
        >
          Failure timeout
        </button>
      </div>

      <div class="panel-actions">
        <button
          type="button"
          class="btn btn-primary"
          @click="handleSubmitText"
        >
          {{ props.busy ? 'Restart analysis with this text' : 'Analyze text' }}
        </button>
        <button
          v-if="pastedText.length > 0"
          type="button"
          class="btn btn-ghost"
          @click="pastedText = ''; textError = null"
        >
          Clear text
        </button>
      </div>
    </div>

    <p class="ai-inline-note">
      <span aria-hidden="true">ℹ</span>
      Pasted text and spreadsheet content are sent to Alibaba Cloud's Qwen AI model for extraction. Results are held temporarily in backend memory (up to about 1 hour after completion, or cleared on restart) and are not written to a database. Do not paste sensitive personal information.
    </p>
  </section>
</template>
