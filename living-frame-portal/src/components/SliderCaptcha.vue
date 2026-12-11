<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'

interface CaptchaData {
  captchaId: string
  width: number
  height: number
  background: string
  piece: string
  pieceY: number
  pieceWidth: number
  pieceHeight: number
}

interface VerifyPayload {
  captchaId: string
  x: number
}

type SliderStatus = 'idle' | 'dragging' | 'checking' | 'success' | 'fail'

const props = defineProps<{
  captcha: CaptchaData
  verify: (payload: VerifyPayload) => Promise<boolean>
  disabled?: boolean
}>()

const emit = defineEmits<{
  (e: 'success', payload: { x: number }): void
  (e: 'refresh'): void
}>()

const state = reactive({ offset: 0, status: 'idle' as SliderStatus, message: '' })
const dragging = ref(false)
const dragStartX = ref(0)
const pixelsPerUnit = ref(1)

const maxOffset = computed(() => {
  const pieceWidth = props.captcha.pieceWidth || props.captcha.width
  return Math.max(0, props.captcha.width - pieceWidth)
})

watch(
  () => props.captcha.captchaId,
  () => {
    state.offset = 0
    state.status = 'idle'
    state.message = ''
  },
  { immediate: true },
)

// 滑块按百分比定位，容器变窄时整体等比缩放，拖动换算时按实际宽度还原为原始坐标。
function startDrag(event: PointerEvent) {
  if (props.disabled || state.status === 'success' || state.status === 'checking') {
    return
  }
  const target = event.currentTarget as HTMLElement
  const track = target.closest('.slider-track') as HTMLElement | null
  const trackWidth = track?.clientWidth ?? props.captcha.width
  pixelsPerUnit.value = trackWidth > 0 ? trackWidth / props.captcha.width : 1
  target.setPointerCapture(event.pointerId)
  dragging.value = true
  dragStartX.value = event.clientX - state.offset * pixelsPerUnit.value
  state.status = 'dragging'
  state.message = ''
}

function onDrag(event: PointerEvent) {
  if (!dragging.value) {
    return
  }
  const offset = (event.clientX - dragStartX.value) / pixelsPerUnit.value
  state.offset = Math.min(Math.max(offset, 0), maxOffset.value)
}

async function endDrag() {
  if (!dragging.value) {
    return
  }
  dragging.value = false
  const x = Math.round(state.offset)
  state.status = 'checking'
  state.message = '正在校验…'
  let passed = false
  try {
    passed = await props.verify({ captchaId: props.captcha.captchaId, x })
  } catch {
    state.status = 'fail'
    state.message = '验证已失效，正在换一张…'
    state.offset = 0
    emit('refresh')
    return
  }
  if (passed) {
    state.status = 'success'
    state.message = '验证通过'
    emit('success', { x })
    return
  }
  state.status = 'fail'
  state.message = '没对准，再试一次'
  state.offset = 0
  window.setTimeout(() => {
    if (state.status === 'fail') {
      state.status = 'idle'
      state.message = ''
    }
  }, 1500)
}
</script>

<template>
  <div class="slider-captcha">
    <p class="slider-lead">向右拖动滑块，把拼图块放进缺口</p>

    <div class="slider-item" :class="{ 'is-dragging': state.status === 'dragging' }">
      <div class="slider-stage">
        <img class="slider-bg" :src="captcha.background" alt="" draggable="false" />
        <img
          class="slider-piece"
          :src="captcha.piece"
          :style="{
            left: `${(state.offset / captcha.width) * 100}%`,
            top: `${(captcha.pieceY / captcha.height) * 100}%`,
            width: `${(captcha.pieceWidth / captcha.width) * 100}%`,
            height: `${(captcha.pieceHeight / captcha.height) * 100}%`,
          }"
          alt=""
          draggable="false"
        />
      </div>

      <div class="slider-track" :class="`is-${state.status}`">
        <div class="slider-fill" :style="{ width: `${(state.offset / captcha.width) * 100}%` }"></div>
        <span class="slider-tip">{{ state.message || '按住滑块向右拖动' }}</span>
        <div
          class="slider-handle"
          :style="{ left: `${(state.offset / captcha.width) * 100}%` }"
          @pointerdown="startDrag"
          @pointermove="onDrag"
          @pointerup="endDrag"
          @pointercancel="endDrag"
        >
          <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
            <path d="M5 12h12M13 6l6 6-6 6" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
        </div>
      </div>
    </div>

    <div class="slider-foot">
      <button type="button" class="slider-refresh" :disabled="disabled" @click="emit('refresh')">换一张</button>
    </div>
  </div>
</template>

<style scoped>
.slider-captcha {
  display: grid;
  gap: 14px;
  width: 100%;
}

.slider-lead {
  margin: 0;
  color: #6b7590;
  font-size: 13px;
  line-height: 1.6;
  text-align: center;
}

.slider-item {
  width: 100%;
  max-width: 300px;
  margin: 0 auto;
}

.slider-stage {
  position: relative;
  width: 100%;
  aspect-ratio: 2 / 1;
  overflow: hidden;
  border-radius: 14px;
  background: #eef1f7;
  user-select: none;
}

.slider-bg,
.slider-piece {
  position: absolute;
  pointer-events: none;
  user-select: none;
}

.slider-bg {
  inset: 0;
  width: 100%;
  height: 100%;
}

.slider-piece {
  filter: drop-shadow(0 3px 6px rgba(15, 23, 42, 0.3));
  transition: left 0.25s ease;
}

.slider-item.is-dragging .slider-piece {
  transition: none;
}

.slider-track {
  position: relative;
  height: 46px;
  margin-top: 12px;
  overflow: hidden;
  border: 1px solid #e6e9f2;
  border-radius: 23px;
  background: #f8f9fc;
  user-select: none;
}

.slider-fill {
  position: absolute;
  inset: 0 auto 0 0;
  background: rgba(124, 92, 255, 0.14);
}

.slider-tip {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  color: #9aa3b5;
  font-size: 13px;
  pointer-events: none;
}

.slider-handle {
  position: absolute;
  top: 3px;
  bottom: 3px;
  display: grid;
  place-items: center;
  width: 52px;
  color: #ffffff;
  background: linear-gradient(135deg, #4f6bfb, #7c5cff);
  border-radius: 20px;
  cursor: grab;
  touch-action: none;
  transition: left 0.25s ease;
}

.slider-handle:active,
.slider-item.is-dragging .slider-handle {
  cursor: grabbing;
  filter: brightness(0.95);
  transition: none;
}

.slider-track.is-success {
  border-color: #b7eb8f;
  background: #f6ffed;
}

.slider-track.is-success .slider-fill {
  background: rgba(82, 196, 26, 0.16);
}

.slider-track.is-success .slider-handle {
  background: #52c41a;
}

.slider-track.is-success .slider-tip {
  color: #389e0d;
}

.slider-track.is-fail {
  border-color: #ffccc7;
  background: #fff2f0;
}

.slider-track.is-fail .slider-tip {
  color: #cf1322;
}

.slider-track.is-checking .slider-handle {
  opacity: 0.7;
}

.slider-foot {
  display: flex;
  justify-content: center;
}

.slider-refresh {
  padding: 7px 20px;
  border: 1px solid #e6e9f2;
  border-radius: 999px;
  color: #5d6678;
  background: #ffffff;
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.15s ease, color 0.15s ease;
}

.slider-refresh:hover:not(:disabled) {
  border-color: #c9d3ff;
  color: #4f6bfb;
}

.slider-refresh:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
</style>
