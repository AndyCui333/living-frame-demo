<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import {
  ChatDotRound,
  CircleCheck,
  Lock,
  User,
} from '@element-plus/icons-vue'
import { getCaptcha, verifyCaptcha } from '@/api/auth'
import SliderCaptcha from '@/components/SliderCaptcha.vue'
import { useAuthStore } from '@/stores/auth'
import type { CaptchaResult } from '@/types/api'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const formRef = ref<FormInstance>()
const loading = ref(false)
const captchaLoading = ref(false)
const captchaVisible = ref(false)
const captchaDisabled = ref(false)
const captcha = ref<CaptchaResult>(emptyCaptcha())

const form = reactive({
  username: '',
  password: '',
})

const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

function emptyCaptcha(): CaptchaResult {
  return {
    captchaId: '',
    width: 300,
    height: 150,
    background: '',
    piece: '',
    pieceY: 0,
    pieceWidth: 60,
    pieceHeight: 60,
  }
}

async function loadCaptcha() {
  if (captchaLoading.value) {
    return
  }
  captchaLoading.value = true
  try {
    const result = await getCaptcha()
    captcha.value = result
    captchaDisabled.value = result.captchaId === 'disabled' && !result.background
  } catch {
    captcha.value = emptyCaptcha()
  } finally {
    captchaLoading.value = false
  }
}

async function handleLogin() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    return
  }
  if (captchaDisabled.value) {
    await submitLogin(0)
    return
  }
  captchaVisible.value = true
  await loadCaptcha()
}

function handleCaptchaSuccess(payload: { x: number }) {
  captchaVisible.value = false
  void submitLogin(payload.x)
}

async function submitLogin(captchaX: number) {
  loading.value = true
  try {
    await auth.login({
      username: form.username.trim(),
      password: form.password,
      captchaId: captcha.value.captchaId,
      captchaX,
    })
    ElMessage.success('登录成功')
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : auth.firstMenuPath
    router.replace(redirect || '/' )
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadCaptcha()
})
</script>

<template>
  <div class="login-page">
    <section class="brand-panel">
      <div class="brand-top">
        <div class="brand-mark">LF</div>
        <span class="brand-name">Living Frame</span>
      </div>

      <div class="brand-copy">
        <span class="eyebrow">MODERN ADMIN PLATFORM</span>
        <h1>让后台管理<br />更简单、更清晰。</h1>
        <p>
          Living Frame 集成用户权限、业务用户与 DeepSeek AI 能力，
          为你的管理系统提供统一的工作台。
        </p>

        <div class="feature-list">
          <div class="feature-item">
            <el-icon><Lock /></el-icon>
            <div>
              <strong>细粒度 RBAC</strong>
              <span>用户、角色、菜单与按钮权限统一管理</span>
            </div>
          </div>
          <div class="feature-item">
            <el-icon><ChatDotRound /></el-icon>
            <div>
              <strong>AI 助手与 Agent</strong>
              <span>对话、工具调用和业务数据洞察</span>
            </div>
          </div>
          <div class="feature-item">
            <el-icon><CircleCheck /></el-icon>
            <div>
              <strong>开箱即用</strong>
              <span>Vue 3 + TypeScript + Element Plus</span>
            </div>
          </div>
        </div>
      </div>

      <div class="brand-footer">
        <span>© 2026 Living Frame</span>
        <span>JDK 25 · Spring Boot 3.5</span>
      </div>
    </section>

    <section class="form-panel">
      <div class="login-card">
        <div class="card-heading">
          <span class="eyebrow">WELCOME BACK</span>
          <h2>登录管理后台</h2>
          <p>输入账号信息，继续你的工作。</p>
        </div>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          size="large"
          @submit.prevent="handleLogin"
        >
          <el-form-item label="用户名" prop="username" label-for="login-username">
            <el-input
              id="login-username"
              v-model="form.username"
              placeholder="请输入用户名"
              autocomplete="username"
              clearable
            >
              <template #prefix>
                <el-icon><User /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-form-item label="密码" prop="password" label-for="login-password">
            <el-input
              id="login-password"
              v-model="form.password"
              type="password"
              placeholder="请输入密码"
              show-password
              autocomplete="current-password"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-button
            class="login-button"
            type="primary"
            size="large"
            native-type="submit"
            :loading="loading"
          >
            登录
          </el-button>
        </el-form>

        <el-dialog
          v-model="captchaVisible"
          title="安全校验"
          width="340px"
          align-center
          class="captcha-dialog"
          :close-on-click-modal="false"
        >
          <template #header>
            <div class="captcha-head">
              <span class="captcha-badge">
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <path d="M12 3.5 5.5 6.2v5.2c0 4 2.7 7.5 6.5 9.1 3.8-1.6 6.5-5.1 6.5-9.1V6.2L12 3.5Z" />
                  <path d="M9.4 12.1l1.9 1.9 3.4-3.6" />
                </svg>
              </span>
              <div class="captcha-title">
                <strong>安全校验</strong>
                <span>拖动滑块，把拼图块对准缺口</span>
              </div>
            </div>
          </template>
          <SliderCaptcha
            v-if="captcha.background"
            :captcha="captcha"
            :verify="verifyCaptcha"
            :disabled="captchaLoading || loading"
            @success="handleCaptchaSuccess"
            @refresh="loadCaptcha"
          />
          <div v-else class="captcha-placeholder">
            <span>{{ captchaLoading ? '正在加载验证…' : '验证加载失败' }}</span>
            <button type="button" :disabled="captchaLoading" @click="loadCaptcha()">重新加载</button>
          </div>
        </el-dialog>
      </div>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(420px, 0.9fr);
  min-height: 100vh;
  background: #f6f7fc;
}

.brand-panel {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  min-height: 100vh;
  padding: 42px 56px;
  overflow: hidden;
  color: #ffffff;
  background:
    radial-gradient(circle at 82% 8%, rgba(139, 92, 246, 0.55), transparent 32%),
    radial-gradient(circle at 12% 86%, rgba(79, 107, 251, 0.42), transparent 38%),
    linear-gradient(145deg, #0c1222 0%, #111a2e 55%, #121a31 100%);
}

.brand-panel::after {
  position: absolute;
  right: -120px;
  bottom: -160px;
  width: 460px;
  height: 460px;
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: 50%;
  box-shadow: 0 0 0 70px rgba(255, 255, 255, 0.025), 0 0 0 140px rgba(255, 255, 255, 0.018);
  content: "";
}

.brand-top {
  display: flex;
  align-items: center;
  gap: 12px;
  position: relative;
  z-index: 1;
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  border-radius: 11px;
  font-size: 14px;
  font-weight: 800;
  letter-spacing: 0.5px;
  background: linear-gradient(135deg, #5b73ff, #8b5cf6);
  box-shadow: 0 8px 20px rgba(91, 115, 255, 0.35);
}

.brand-name {
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.2px;
}

.brand-copy {
  position: relative;
  z-index: 1;
  max-width: 520px;
  margin: 8vh 0;
}

.eyebrow {
  display: inline-block;
  margin-bottom: 16px;
  color: #8ea0ff;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 2.4px;
}

.brand-copy h1 {
  margin: 0;
  font-size: clamp(38px, 4.2vw, 58px);
  line-height: 1.12;
  letter-spacing: -1.8px;
}

.brand-copy > p {
  max-width: 440px;
  margin: 22px 0 0;
  color: #9ba8c0;
  font-size: 14px;
  line-height: 1.9;
}

.feature-list {
  display: grid;
  gap: 14px;
  margin-top: 36px;
}

.feature-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.035);
  backdrop-filter: blur(8px);
}

.feature-item .el-icon {
  margin-top: 2px;
  color: #8ea0ff;
  font-size: 18px;
}

.feature-item div {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.feature-item strong {
  font-size: 13px;
  font-weight: 600;
}

.feature-item span {
  color: #8f9bb2;
  font-size: 12px;
}

.brand-footer {
  display: flex;
  justify-content: space-between;
  position: relative;
  z-index: 1;
  color: #66738b;
  font-size: 11px;
}

.form-panel {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 48px;
}

.login-card {
  width: 100%;
  max-width: 420px;
}

.card-heading {
  margin-bottom: 28px;
}

.card-heading .eyebrow {
  margin-bottom: 10px;
  color: #7c8cff;
}

.card-heading h2 {
  margin: 0;
  color: #111827;
  font-size: 28px;
  letter-spacing: -0.8px;
}

.card-heading p {
  margin: 8px 0 0;
  color: #8a93a6;
  font-size: 13px;
}

.captcha-placeholder {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  width: 100%;
  height: 40px;
  padding: 0 12px;
  border: 1px dashed #e4e7f0;
  border-radius: 10px;
  color: #8a93a6;
  font-size: 12px;
}

.captcha-placeholder button {
  padding: 3px 10px;
  border: 1px solid #e4e7f0;
  border-radius: 6px;
  color: #5d6678;
  background: #ffffff;
  font-size: 12px;
  cursor: pointer;
}

.login-button {
  width: 100%;
  margin-top: 6px;
  height: 48px;
  border: none;
  border-radius: 12px;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.04em;
  background: linear-gradient(135deg, #4f6bfb, #7c5cff);
  box-shadow: 0 12px 24px rgba(79, 107, 251, 0.24);
  transition: transform 0.18s ease, box-shadow 0.18s ease, filter 0.18s ease;
}

.login-button:hover {
  transform: translateY(-1px);
  filter: brightness(1.04);
  box-shadow: 0 16px 30px rgba(79, 107, 251, 0.3);
}

.login-button:active {
  transform: translateY(0);
  box-shadow: 0 10px 20px rgba(79, 107, 251, 0.22);
}

.captcha-head {
  display: flex;
  align-items: center;
  gap: 12px;
  padding-right: 30px;
}

.captcha-badge {
  display: grid;
  flex: none;
  place-items: center;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  color: #ffffff;
  background: linear-gradient(135deg, #4f6bfb, #7c5cff);
  box-shadow: 0 6px 14px rgba(79, 107, 251, 0.25);
}

.captcha-badge svg {
  width: 19px;
  height: 19px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.captcha-title {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.captcha-title strong {
  color: #111827;
  font-size: 15px;
  font-weight: 600;
}

.captcha-title span {
  color: #8a93a6;
  font-size: 12px;
}

:global(.captcha-dialog.el-dialog) {
  max-width: calc(100vw - 32px);
  padding: 0;
  overflow: hidden;
  border-radius: 14px;
}

:global(.captcha-dialog .el-dialog__header) {
  padding: 18px 20px 14px;
  margin-right: 0;
  border-bottom: 1px solid #eef1f7;
}

:global(.captcha-dialog .el-dialog__headerbtn) {
  top: 16px;
  right: 14px;
}

:global(.captcha-dialog .el-dialog__body) {
  padding: 18px 20px 20px;
}

@media (max-width: 960px) {
  .login-page {
    grid-template-columns: 1fr;
  }

  .brand-panel {
    display: none;
  }

  .form-panel {
    min-height: 100vh;
    padding: 24px;
  }
}
</style>
