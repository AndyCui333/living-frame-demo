<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { portalApi } from '../api'
import { chatState } from '../chatState'

const conversations = ref<any[]>([])
const input = ref('')
const loading = ref(false)
const sending = ref(false)
/** 已发出但还在等待服务端回复的消息，先本地展示为已发送。 */
const pending = ref<{ content: string; ticketId: string | null; at: string } | null>(null)
const closing = ref(false)
const messagesEl = ref<HTMLElement | null>(null)
const dismissed = ref<string[]>([])
const rating = ref(0)
const ratingText = ref('')
const ratingSending = ref(false)
const markedCount: Record<string, number> = {}
let polling: number | null = null

const isOpen = computed(() => chatState.open)
/** 未结束的会话最多一个，由后端复用。 */
const active = computed(() => conversations.value.find((item) => item.ticket.status !== 'ARCHIVED') ?? null)
const queueText = computed(() => {
  const ticket = active.value?.ticket
  if (!ticket || ticket.status !== 'PENDING') return ''
  return ticket.queueAhead
    ? `正在排队，前面还有 ${ticket.queueAhead} 人，客服空出名额后自动为你接入。`
    : '正在排队，客服空出名额后自动为你接入。'
})
const ratingTarget = computed(() => {
  const pending = conversations.value.filter(
    (item) => item.ticket.status === 'ARCHIVED'
      && item.ticket.rating == null
      && !dismissed.value.includes(String(item.ticket.id)),
  )
  return pending.length ? pending[pending.length - 1] : null
})
const ratingAgents = computed<string[]>(() => ratingTarget.value?.ticket.agentNames ?? [])
/** 服务端数据 + 本地已发送待回复的消息，保证消息发出后立刻出现在对话里。 */
const displayConversations = computed<any[]>(() => {
  if (!pending.value) return conversations.value
  const item = pending.value
  const bubble = {
    id: `pending-${item.at}`,
    senderType: 'PORTAL',
    senderName: '我',
    content: item.content,
    createdAt: item.at,
  }
  const target = conversations.value.find((conversation) => conversation.ticket.id === item.ticketId)
  if (target) {
    return conversations.value.map((conversation) => (
      conversation === target
        ? { ...conversation, messages: [...conversation.messages, bubble] }
        : conversation
    ))
  }
  return [
    ...conversations.value,
    {
      ticket: { id: `pending-${item.at}`, ticketNo: '', status: 'AI_SERVING', createdAt: item.at, rating: null },
      messages: [bubble],
    },
  ]
})

const statusLabels: Record<string, string> = {
  AI_SERVING: '智能客服接待中',
  PENDING: '排队等待人工',
  ASSIGNED: '已接单',
  PROCESSING: '沟通中',
  ARCHIVED: '已结束',
}

function formatTime(value?: string | null) {
  if (!value) return ''
  const date = new Date(value.replace(' ', 'T'))
  if (Number.isNaN(date.getTime())) return value
  return new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date)
}

function isNearBottom() {
  const el = messagesEl.value
  if (!el) return true
  return el.scrollHeight - el.scrollTop - el.clientHeight < 90
}

async function scrollToBottom() {
  await nextTick()
  if (messagesEl.value) {
    messagesEl.value.scrollTop = messagesEl.value.scrollHeight
  }
}

async function scrollToConversation(ticketId: string) {
  await nextTick()
  document.getElementById(`conversation-${ticketId}`)?.scrollIntoView({ block: 'start' })
}

async function loadConversations(keepScroll = false) {
  const stick = keepScroll ? isNearBottom() : false
  conversations.value = await portalApi.conversations()
  const current = active.value
  if (current) {
    const id = String(current.ticket.id)
    if (markedCount[id] !== current.messages.length) {
      markedCount[id] = current.messages.length
      await portalApi.markTicketRead(current.ticket.id).catch(() => undefined)
      window.dispatchEvent(new Event('notifications-updated'))
    }
  }
  if (stick) {
    await scrollToBottom()
  }
}

async function boot() {
  loading.value = true
  input.value = ''
  rating.value = 0
  ratingText.value = ''
  try {
    const targetTicketId = chatState.targetTicketId
    chatState.targetTicketId = null
    await loadConversations()
    if (targetTicketId) {
      await scrollToConversation(String(targetTicketId))
    } else {
      await scrollToBottom()
    }
  } finally {
    loading.value = false
    startPolling()
  }
}

function startPolling() {
  stopPolling()
  polling = window.setInterval(async () => {
    if (!chatState.open || sending.value || closing.value || ratingSending.value) return
    if (!active.value && !ratingTarget.value) return
    try {
      await loadConversations(true)
    } catch {
      // 轮询失败不打扰用户，下一轮重试
    }
  }, 4000)
}

function stopPolling() {
  if (polling) {
    window.clearInterval(polling)
    polling = null
  }
}

function close() {
  const ticketId = active.value?.ticket.id
  chatState.open = false
  stopPolling()
  if (ticketId) {
    void portalApi.leaveTicket(ticketId).catch(() => undefined)
  }
}

async function send() {
  const content = input.value.trim()
  if (!content || sending.value) return
  sending.value = true
  pending.value = {
    content,
    ticketId: active.value?.ticket.id ?? null,
    at: new Date().toISOString(),
  }
  input.value = ''
  await scrollToBottom()
  try {
    await portalApi.aiChat({
      ticketId: pending.value.ticketId,
      content,
    })
    pending.value = null
    await loadConversations()
    await scrollToBottom()
  } catch (error: any) {
    pending.value = null
    input.value = content
    ElMessage.error(error.message || '发送失败')
  } finally {
    sending.value = false
  }
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    send()
  }
}

async function endConversation() {
  const ticketId = active.value?.ticket.id
  if (!ticketId || closing.value) return
  try {
    await ElMessageBox.confirm('结束后本次对话将归档，无法继续发送消息。', '结束对话', {
      type: 'warning',
      confirmButtonText: '结束对话',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  closing.value = true
  try {
    await portalApi.closeTicket(ticketId)
    await loadConversations()
  } catch (error: any) {
    ElMessage.error(error.message || '结束对话失败')
  } finally {
    closing.value = false
  }
}

function dismissRating() {
  if (!ratingTarget.value) return
  dismissed.value = [...dismissed.value, String(ratingTarget.value.ticket.id)]
  rating.value = 0
  ratingText.value = ''
}

async function submitRating() {
  const ticketId = ratingTarget.value?.ticket.id
  if (!ticketId || !rating.value || ratingSending.value) return
  ratingSending.value = true
  try {
    await portalApi.feedback(ticketId, { rating: rating.value, feedback: ratingText.value.trim() })
    ElMessage.success('评价已提交')
    rating.value = 0
    ratingText.value = ''
    await loadConversations()
  } catch (error: any) {
    ElMessage.error(error.message || '评价失败')
  } finally {
    ratingSending.value = false
  }
}

watch(
  () => chatState.nonce,
  async () => {
    if (chatState.open) {
      await boot()
    }
  },
)

onUnmounted(() => {
  stopPolling()
  const ticketId = active.value?.ticket.id
  if (ticketId) {
    void portalApi.leaveTicket(ticketId).catch(() => undefined)
  }
})
</script>

<template>
  <Teleport to="body">
    <Transition name="chat-fade">
      <div v-if="isOpen" class="chat-overlay" @click.self="close">
        <section class="chat-sheet">
          <header class="chat-header">
            <button type="button" class="chat-icon" aria-label="关闭" @click="close">
              <svg viewBox="0 0 24 24"><path d="m6 9 6 6 6-6" /></svg>
            </button>
            <div class="chat-heading">
              <strong>在线客服</strong>
              <span>{{ active ? statusLabels[active.ticket.status] || active.ticket.status : '发送消息即可开始新对话' }}</span>
            </div>
            <button
              v-if="active"
              type="button"
              class="chat-icon danger"
              aria-label="结束对话"
              title="结束对话"
              :disabled="closing"
              @click="endConversation"
            >
              <svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6 6 18" /></svg>
            </button>
          </header>

          <div class="conversation">
            <div ref="messagesEl" class="message-list">
              <div v-if="loading" class="loading-line">加载中...</div>

              <div v-if="!loading && !displayConversations.length" class="chat-welcome">
                <div class="welcome-orbit">
                  <svg viewBox="0 0 24 24">
                    <path d="M4.8 13.3v-1.5a7.2 7.2 0 0 1 14.4 0v1.5" />
                    <rect x="3.5" y="13" width="4.2" height="6.2" rx="2.1" />
                    <rect x="16.3" y="13" width="4.2" height="6.2" rx="2.1" />
                  </svg>
                </div>
                <h2>你好，我是 Living Frame 客服</h2>
                <p>先由智能客服为你解答；需要人工客服时，连续回复两次「人工」即可转接。</p>
                <div class="suggestions">
                  <button type="button" @click="input = '如何修改登录密码？'">如何修改登录密码？</button>
                  <button type="button" @click="input = '我想了解工单处理进度'">我想了解工单处理进度</button>
                </div>
              </div>

              <section
                v-for="item in displayConversations"
                :key="item.ticket.id"
                :id="`conversation-${item.ticket.id}`"
                class="conversation-block"
              >
                <div class="conversation-divider">
                  <span>{{ formatTime(item.ticket.createdAt) }}</span>
                  <span class="status-pill" :class="item.ticket.status.toLowerCase()">
                    {{ statusLabels[item.ticket.status] || item.ticket.status }}
                  </span>
                </div>

                <div v-if="item.ticket.id === active?.ticket.id && queueText" class="queue-banner">
                  {{ queueText }}
                </div>

                <div
                  v-for="message in item.messages"
                  :key="message.id"
                  class="bubble-row"
                  :class="message.senderType.toLowerCase()"
                >
                  <div class="bubble-meta">
                    <span>{{ message.senderType === 'SYSTEM' ? '系统' : message.senderName }}</span>
                    <span>{{ formatTime(message.createdAt) }}</span>
                  </div>
                  <div class="bubble">{{ message.content }}</div>
                </div>

                <div v-if="item.ticket.status === 'ARCHIVED'" class="conversation-end">
                  <span>对话已结束 · {{ formatTime(item.ticket.closedAt) }}</span>
                  <span v-if="item.ticket.rating" class="rated-score">
                    评价 {{ item.ticket.rating }} 分
                    <template v-if="item.ticket.feedback">：{{ item.ticket.feedback }}</template>
                  </span>
                  <span v-else class="rated-score muted">未评价，按 3 分计入</span>
                </div>
              </section>

              <div v-if="pending" class="typing-row">
                <span class="typing-dots"><i></i><i></i><i></i></span>
                <span>智能客服正在输入…</span>
              </div>
            </div>

            <footer class="composer">
              <div class="composer-top">
                <span class="service-type-label">在线客服</span>
                <span v-if="active" class="ticket-label">{{ active.ticket.ticketNo }}</span>
                <span v-else class="ticket-label">发送消息后创建新对话</span>
              </div>
              <div class="composer-row">
                <el-input
                  v-model="input"
                  type="textarea"
                  :autosize="{ minRows: 1, maxRows: 3 }"
                  maxlength="5000"
                  placeholder="输入你想咨询的问题..."
                  class="chat-composer-input"
                  @keydown="onKeydown"
                />
                <el-button
                  type="primary"
                  class="send-button"
                  :loading="sending"
                  :disabled="!input.trim()"
                  aria-label="发送消息"
                  @click="send"
                >
                  <svg v-if="!sending" viewBox="0 0 24 24"><path d="m4 4 17 8-17 8 3.2-8L4 4Z" /><path d="M7.2 12H21" /></svg>
                </el-button>
              </div>
              <span class="composer-hint">向上滑动可以查看你之前的全部对话</span>
            </footer>
          </div>

          <Transition name="rating-rise">
            <div v-if="ratingTarget" class="rating-overlay">
              <div class="rating-sheet">
                <strong>本次对话感觉怎么样？</strong>
                <span v-if="ratingAgents.length">评价对象：{{ ratingAgents.join('、') }}</span>
                <span v-else>本次对话没有人工客服参与</span>
                <div class="stars">
                  <button
                    v-for="star in 5"
                    :key="star"
                    type="button"
                    :class="{ active: star <= rating }"
                    :aria-label="`${star} 分`"
                    @click="rating = star"
                  >★</button>
                </div>
                <el-input
                  v-model="ratingText"
                  type="textarea"
                  :rows="2"
                  maxlength="1000"
                  placeholder="补充评价（可选）"
                  class="feedback-input"
                />
                <div class="rating-actions">
                  <button type="button" class="ghost-button" @click="dismissRating">稍后再评</button>
                  <el-button type="primary" class="primary-button" :loading="ratingSending" :disabled="!rating" @click="submitRating">
                    提交评价
                  </el-button>
                </div>
              </div>
            </div>
          </Transition>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.chat-overlay {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background: rgba(23, 32, 51, 0.28);
  backdrop-filter: blur(3px);
}

.chat-sheet {
  position: relative;
  display: flex;
  flex-direction: column;
  width: min(100%, 480px);
  height: min(86vh, 760px);
  overflow: hidden;
  border-radius: 24px 24px 0 0;
  background: #f7f9fd;
  box-shadow: 0 -20px 60px rgba(24, 40, 75, 0.22);
}

.chat-header {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 14px 12px;
  border-bottom: 1px solid var(--portal-line);
  background: #ffffff;
}

.chat-heading {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  padding: 2px 6px;
  text-align: left;
}

.chat-heading strong {
  color: #182235;
  font-size: 15px;
}

.chat-heading span {
  color: var(--portal-muted);
  font-size: 10px;
}

.chat-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  padding: 0;
  border: 1px solid #edf0f5;
  border-radius: 11px;
  color: #5b687e;
  background: #fafbfe;
  cursor: pointer;
}

.chat-icon.danger {
  color: #d9534f;
}

.chat-icon:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.chat-icon svg {
  width: 18px;
  height: 18px;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.8;
}

.conversation {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
}

.message-list {
  flex: 1;
  padding: 18px 16px 8px;
  overflow-y: auto;
}

.conversation-block {
  padding-bottom: 6px;
}

.conversation-divider {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin: 4px 0 14px;
  color: #a0a9b8;
  font-size: 9px;
}

.queue-banner {
  margin-bottom: 12px;
  padding: 8px 12px;
  border: 1px solid #f3e6c8;
  border-radius: 10px;
  color: #8a6a2c;
  background: #fff8e8;
  font-size: 10px;
  line-height: 1.6;
}

.conversation-end {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  margin: 6px 0 18px;
  color: #a0a9b8;
  font-size: 9px;
}

.rated-score {
  color: #d49a16;
}

.rated-score.muted {
  color: #a0a9b8;
}

.typing-row {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 0 18px;
  color: #9ba4b5;
  font-size: 10px;
}

.typing-dots {
  display: inline-flex;
  gap: 3px;
}

.typing-dots i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #b9c2d6;
  animation: typing-bounce 1.2s ease-in-out infinite;
}

.typing-dots i:nth-child(2) {
  animation-delay: 0.15s;
}

.typing-dots i:nth-child(3) {
  animation-delay: 0.3s;
}

@keyframes typing-bounce {
  0%,
  60%,
  100% {
    opacity: 0.35;
    transform: translateY(0);
  }
  30% {
    opacity: 1;
    transform: translateY(-2px);
  }
}

.chat-welcome {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 26px 12px 14px;
  text-align: center;
}

.welcome-orbit {
  display: grid;
  place-items: center;
  width: 62px;
  height: 62px;
  border: 1px solid #e4e9ff;
  border-radius: 21px;
  color: #4f6bfb;
  background: linear-gradient(145deg, #eef2ff, #ffffff);
  box-shadow: 0 10px 30px rgba(79, 107, 251, 0.12);
}

.welcome-orbit svg {
  width: 29px;
  height: 29px;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.5;
}

.chat-welcome h2 {
  margin: 16px 0 6px;
  color: #172033;
  font-size: 17px;
}

.chat-welcome p {
  max-width: 280px;
  margin: 0;
  color: var(--portal-muted);
  font-size: 11px;
  line-height: 1.7;
}

.suggestions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 7px;
  margin-top: 18px;
}

.suggestions button {
  padding: 8px 11px;
  border: 1px solid #e8edf5;
  border-radius: 10px;
  color: #667389;
  background: #ffffff;
  font-size: 10px;
  cursor: pointer;
}

.bubble-row {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  margin-bottom: 14px;
}

.bubble-row.portal {
  align-items: flex-end;
}

.bubble-row.system {
  align-items: center;
}

.bubble-meta {
  display: flex;
  gap: 8px;
  margin-bottom: 4px;
  color: #9ba4b5;
  font-size: 9px;
}

.bubble {
  max-width: 78%;
  padding: 10px 13px;
  border: 1px solid #e9edf4;
  border-radius: 4px 14px 14px 14px;
  color: #354054;
  background: #ffffff;
  font-size: 12px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.bubble-row.portal .bubble {
  border-color: transparent;
  border-radius: 14px 4px 14px 14px;
  color: #ffffff;
  background: linear-gradient(135deg, #4f6bfb, #7658ff);
}

.bubble-row.system .bubble {
  color: #8d96a8;
  background: #eef1f6;
  font-size: 9px;
}

.bubble-row.ai .bubble {
  border-color: #dfe5ff;
  background: #f6f8ff;
}

.composer {
  padding: 8px 14px calc(12px + env(safe-area-inset-bottom, 0px));
  border-top: 1px solid var(--portal-line);
  background: #ffffff;
}

.composer-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  padding: 1px 2px 7px;
}

.service-type-label {
  padding: 3px 8px;
  border-radius: 6px;
  color: #4f6bfb;
  background: #eef2ff;
  font-size: 9px;
}

.ticket-label {
  overflow: hidden;
  max-width: 60%;
  color: #a0a9b8;
  font-family: "SFMono-Regular", Consolas, monospace;
  font-size: 9px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.composer-row {
  display: flex;
  align-items: flex-end;
  gap: 8px;
}

.composer-row .chat-composer-input {
  flex: 1;
  min-width: 0;
}

.composer-row .chat-composer-input :deep(.el-textarea__inner) {
  min-height: 42px !important;
  max-height: 96px;
  padding: 11px 13px;
  border: 1px solid #e7ecf4;
  border-radius: 14px;
  color: #263042;
  background: #f8fafe;
  box-shadow: none;
  resize: none;
  font-size: 12px;
  line-height: 1.5;
}

.send-button {
  width: 42px;
  height: 42px;
  flex: 0 0 42px;
  margin: 0;
  padding: 0;
  border: 0;
  border-radius: 13px;
  color: #ffffff;
  background: linear-gradient(135deg, #4f6bfb, #7658ff);
  box-shadow: 0 7px 16px rgba(79, 107, 251, 0.25);
}

.send-button:disabled {
  opacity: 0.42;
  box-shadow: none;
}

.send-button svg {
  width: 19px;
  height: 19px;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.8;
}

.composer-hint {
  display: block;
  margin-top: 6px;
  color: #b1b8c4;
  font-size: 9px;
  text-align: center;
}

.loading-line {
  padding: 20px 0;
  color: var(--portal-muted);
  font-size: 11px;
  text-align: center;
}

.status-pill {
  padding: 2px 6px;
  border-radius: 6px;
  color: #8d96a8;
  background: #f1f3f7;
  font-size: 9px;
  white-space: nowrap;
}

.status-pill.assigned,
.status-pill.processing {
  color: #4f6bfb;
  background: #eef2ff;
}

.status-pill.ai_serving {
  color: #7658ff;
  background: #f2efff;
}

.status-pill.pending {
  color: #8a6a2c;
  background: #fff8e8;
}

.status-pill.archived {
  color: #5f8a70;
  background: #effaf2;
}

.rating-overlay {
  position: absolute;
  inset: 0;
  z-index: 10;
  display: flex;
  align-items: flex-end;
  background: rgba(23, 32, 51, 0.35);
}

.rating-sheet {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
  padding: 18px 16px calc(18px + env(safe-area-inset-bottom, 0px));
  border-radius: 22px 22px 0 0;
  background: #ffffff;
  box-shadow: 0 -16px 40px rgba(24, 40, 75, 0.22);
}

.rating-sheet strong {
  color: #182235;
  font-size: 14px;
}

.rating-sheet > span {
  color: #8d96a8;
  font-size: 10px;
}

.stars {
  display: flex;
  gap: 6px;
  padding: 4px 0;
}

.stars button {
  padding: 0;
  border: 0;
  color: #ddd6ed;
  background: transparent;
  font-size: 30px;
  line-height: 1;
  cursor: pointer;
}

.stars button.active {
  color: #f4b740;
}

.feedback-input :deep(.el-textarea__inner) {
  padding: 9px 11px;
  border: 1px solid #e9e4f5;
  border-radius: 10px;
  color: #4b435f;
  background: #ffffff;
  box-shadow: none;
  resize: none;
  font-size: 11px;
}

.rating-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
}

.ghost-button {
  height: 36px;
  padding: 0 12px;
  border: 1px solid #e7ecf4;
  border-radius: 10px;
  color: #7c8799;
  background: #ffffff;
  font-size: 11px;
  cursor: pointer;
}

.rating-actions .primary-button {
  height: 36px;
  padding: 0 15px;
  font-size: 11px;
}

.rating-rise-enter-active,
.rating-rise-leave-active {
  transition: opacity 0.18s ease;
}

.rating-rise-enter-active .rating-sheet,
.rating-rise-leave-active .rating-sheet {
  transition: transform 0.22s ease;
}

.rating-rise-enter-from,
.rating-rise-leave-to {
  opacity: 0;
}

.rating-rise-enter-from .rating-sheet,
.rating-rise-leave-to .rating-sheet {
  transform: translateY(100%);
}

.chat-fade-enter-active,
.chat-fade-leave-active {
  transition: opacity 0.18s ease;
}

.chat-fade-enter-active .chat-sheet,
.chat-fade-leave-active .chat-sheet {
  transition: transform 0.2s ease;
}

.chat-fade-enter-from,
.chat-fade-leave-to {
  opacity: 0;
}

.chat-fade-enter-from .chat-sheet,
.chat-fade-leave-to .chat-sheet {
  transform: translateY(24px);
}
</style>
