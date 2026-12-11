<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { Refresh, View } from '@element-plus/icons-vue'
import { getCsTicketDetail, getCsTickets, markCsTicketRead } from '@/api/customerService'
import { useAuthStore } from '@/stores/auth'
import type { CsMessage, CsTicket } from '@/types/api'

const auth = useAuthStore()
const rows = ref<CsTicket[]>([])
const loading = ref(false)
const typeFilter = ref('')
const activeTicket = ref<CsTicket | null>(null)
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailMessages = ref<CsMessage[]>([])

const isSuperAdmin = computed(() => auth.isSuperAdmin)
const filteredRows = computed(() => rows.value.filter((row) => {
  if (typeFilter.value && row.ticketType !== typeFilter.value) return false
  return true
}))

/** 用户没有评价的对话按 3 分计入。 */
function effectiveRating(ticket: CsTicket): number {
  return ticket.rating ?? 3
}

function typeLabel(type: string): string {
  return type === 'TECH' ? '技术客服' : '在线聊天'
}

function formatTime(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value.replace(' ', 'T'))
  if (Number.isNaN(date.getTime())) return value
  return new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit',
  }).format(date)
}

async function loadTickets() {
  loading.value = true
  try {
    rows.value = await getCsTickets('CLOSED')
  } finally {
    loading.value = false
  }
}

async function openDetail(ticket: CsTicket) {
  detailVisible.value = true
  detailLoading.value = true
  activeTicket.value = ticket
  try {
    const detail = await getCsTicketDetail(ticket.id)
    activeTicket.value = detail.ticket
    detailMessages.value = detail.messages
    if (detail.ticket.assignedAgentId && detail.ticket.assignedAgentId === auth.user?.id) {
      await markCsTicketRead(detail.ticket.id).catch(() => undefined)
    }
  } finally {
    detailLoading.value = false
  }
}

onMounted(() => {
  void loadTickets()
  refreshTimer = window.setInterval(refreshTickets, 5000)
})

onUnmounted(() => {
  if (refreshTimer) window.clearInterval(refreshTimer)
})

let refreshTimer: number | undefined

async function refreshTickets() {
  if (loading.value) return
  try {
    rows.value = await getCsTickets('CLOSED')
  } catch {
    // 下一轮继续刷新
  }
}
</script>

<template>
  <div class="page">
    <div class="page-heading">
      <div>
        <h1 class="page-title">工单流程</h1>
        <p class="page-subtitle">每次对话结束（用户主动结束或 5 分钟未回复自动结束）都会生成一张工单；所有客服都能查看。</p>
      </div>
      <div class="heading-actions">
        <el-button :icon="Refresh" :loading="loading" @click="loadTickets">刷新</el-button>
      </div>
    </div>

    <div class="card">
      <div class="toolbar">
        <div class="toolbar-left">
          <el-select v-if="isSuperAdmin" v-model="typeFilter" placeholder="客服类型" clearable style="width: 140px">
            <el-option label="在线聊天" value="CHAT" />
            <el-option label="技术客服" value="TECH" />
          </el-select>
        </div>
        <div class="toolbar-right">
          <span class="text-muted">共 {{ filteredRows.length }} 个工单</span>
        </div>
      </div>

      <div class="table-wrap">
        <el-table v-loading="loading" :data="filteredRows" row-key="id">
          <el-table-column prop="ticketNo" label="工单编号" width="160" />
          <el-table-column label="标题" min-width="220">
            <template #default="{ row }">
              <div class="ticket-title-cell">
                <strong>{{ row.title }}</strong>
                <span>{{ row.portalUserName }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="类型" width="105">
            <template #default="{ row }">
              <el-tag size="small" effect="plain">{{ typeLabel(row.ticketType) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="参与客服" min-width="160">
            <template #default="{ row }">
              {{ row.agentNames.length ? row.agentNames.join('、') : '无人工客服参与' }}
            </template>
          </el-table-column>
          <el-table-column label="结束时间" width="130">
            <template #default="{ row }">{{ formatTime(row.closedAt) }}</template>
          </el-table-column>
          <el-table-column label="评分" width="130">
            <template #default="{ row }">
              <span class="rating-value">{{ effectiveRating(row as CsTicket) }} 分</span>
              <el-tag v-if="row.rating == null" size="small" type="info" effect="plain">默认</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="评价内容" min-width="200">
            <template #default="{ row }">
              <span class="feedback-cell">{{ row.feedback || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="90" fixed="right">
            <template #default="{ row }">
              <el-tooltip content="详情" placement="top">
                <el-button link type="primary" :icon="View" @click="openDetail(row as CsTicket)" />
              </el-tooltip>
            </template>
          </el-table-column>
          <template #empty>
            <el-empty description="暂时没有工单" :image-size="70" />
          </template>
        </el-table>
      </div>
    </div>

    <el-drawer v-model="detailVisible" title="工单详情" size="500px">
      <div v-loading="detailLoading" class="ticket-detail">
        <template v-if="activeTicket">
          <h2>{{ activeTicket.title }}</h2>
          <div class="detail-tags">
            <el-tag type="info" effect="plain">已结束</el-tag>
            <el-tag effect="plain">{{ typeLabel(activeTicket.ticketType) }}</el-tag>
            <el-tag effect="plain" type="info">{{ activeTicket.ticketNo }}</el-tag>
          </div>
          <p class="ticket-content">{{ activeTicket.content }}</p>
          <div class="ticket-info">
            <span>门户用户：{{ activeTicket.portalUserName }}</span>
            <span>参与客服：{{ activeTicket.agentNames.length ? activeTicket.agentNames.join('、') : '无人工客服参与' }}</span>
            <span>结束时间：{{ formatTime(activeTicket.closedAt) }}</span>
            <span>
              评分：{{ effectiveRating(activeTicket) }} 分
              <template v-if="activeTicket.rating == null">（用户未评价，默认 3 分）</template>
            </span>
            <span v-if="activeTicket.feedback">评价内容：{{ activeTicket.feedback }}</span>
          </div>
          <el-divider content-position="left">对话记录</el-divider>
          <div v-for="message in detailMessages" :key="message.id" class="timeline-message">
            <strong>{{ message.senderName }}</strong>
            <span>{{ message.content }}</span>
            <small>{{ formatTime(message.createdAt) }}</small>
          </div>
          <el-empty v-if="!detailMessages.length" description="暂无消息" :image-size="60" />
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.heading-actions {
  display: flex;
  gap: 8px;
}

.ticket-title-cell {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.ticket-title-cell strong {
  color: #263042;
  font-size: 12px;
}

.ticket-title-cell span {
  color: #9aa3b5;
  font-size: 10px;
}

.rating-value {
  margin-right: 6px;
  color: #d49a16;
  font-weight: 650;
}

.feedback-cell {
  color: #4b5563;
  font-size: 12px;
}

.ticket-detail h2 {
  margin: 0;
  color: #111827;
  font-size: 18px;
}

.detail-tags {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.ticket-content {
  margin: 18px 0;
  color: #4b5563;
  font-size: 13px;
  line-height: 1.8;
  white-space: pre-wrap;
}

.ticket-info {
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 14px;
  border-radius: 10px;
  background: #f8f9fc;
  color: #6b7280;
  font-size: 12px;
}

.timeline-message {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px 0;
  border-bottom: 1px solid #f1f3f8;
}

.timeline-message strong {
  color: #263042;
  font-size: 12px;
}

.timeline-message span {
  color: #4b5563;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
}

.timeline-message small {
  color: #9aa3b5;
  font-size: 10px;
}
</style>
