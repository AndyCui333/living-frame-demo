<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { portalApi } from '../api'
import SliderCaptcha from '../components/SliderCaptcha.vue'
import { login, session } from '../session'

const route = useRoute()
const router = useRouter()
const form = reactive({ username: '', password: '' })
const captcha = ref(emptyCaptcha())
const captchaVisible = ref(false)
const captchaDisabled = ref(false)
const captchaLoading = ref(false)
const error = ref('')

function emptyCaptcha() {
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
    const data = await portalApi.captcha()
    captcha.value = data
    captchaDisabled.value = data.captchaId === 'disabled' && !data.background
  } catch {
    captcha.value = emptyCaptcha()
  } finally {
    captchaLoading.value = false
  }
}

async function submit() {
  error.value = ''
  if (!form.username.trim() || !form.password) {
    error.value = '请输入账号和密码'
    return
  }
  if (captchaDisabled.value) {
    await doLogin(0)
    return
  }
  captchaVisible.value = true
  await loadCaptcha()
}

function handleCaptchaSuccess(payload) {
  captchaVisible.value = false
  void doLogin(payload.x)
}

async function doLogin(captchaX) {
  try {
    await login({
      username: form.username.trim(),
      password: form.password,
      captchaId: captcha.value.captchaId,
      captchaX,
    })
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    router.replace(redirect)
  } catch (err) {
    error.value = err.message || '登录失败'
  }
}

onMounted(loadCaptcha)
</script>

<template>
  <div class="login-page">
    <div class="login-glow glow-one"></div>
    <div class="login-glow glow-two"></div>

    <header class="login-brand">
      <div class="brand-mark">
        <span>LF</span>
      </div>
      <div>
        <strong>Living Frame</strong>
        <span>PORTAL</span>
      </div>
    </header>

    <section class="login-copy">
      <span class="eyebrow">WELCOME BACK</span>
      <h1>让每一次沟通，<br />都被认真对待。</h1>
      <p>登录你的门户账号，随时联系专属客服、查看工单进度。</p>
    </section>

    <section class="login-card">
      <div class="login-card-head">
        <strong>登录门户</strong>
        <span>使用业务账号继续</span>
      </div>

      <form @submit.prevent="submit">
        <div class="field">
          <label for="portal-username">账号</label>
          <el-input id="portal-username" v-model="form.username" size="large" autocomplete="username" placeholder="请输入门户账号" />
        </div>
        <div class="field">
          <label for="portal-password">密码</label>
          <el-input
            id="portal-password"
            v-model="form.password"
            type="password"
            size="large"
            show-password
            autocomplete="current-password"
            placeholder="请输入登录密码"
          />
        </div>
        <p v-if="error" class="login-error">{{ error }}</p>

        <el-button type="primary" native-type="submit" class="login-button" :loading="session.loading">
          {{ session.loading ? '登录中...' : '进入门户' }}
          <svg v-if="!session.loading" viewBox="0 0 24 24"><path d="M5 12h13M13 6l6 6-6 6" /></svg>
        </el-button>
      </form>
    </section>

    <el-dialog
      v-model="captchaVisible"
      title="完成验证"
      width="340px"
      align-center
      class="captcha-dialog"
      :close-on-click-modal="false"
    >
      <template #header>
        <div class="captcha-head">
          <strong>完成验证</strong>
          <span>验证通过后立即为你登录</span>
        </div>
      </template>
      <SliderCaptcha
        v-if="captcha.background"
        :captcha="captcha"
        :verify="portalApi.verifyCaptcha"
        :disabled="captchaLoading || session.loading"
        @success="handleCaptchaSuccess"
        @refresh="loadCaptcha"
      />
      <div v-else class="captcha-placeholder">
        <span>{{ captchaLoading ? '正在加载验证…' : '验证加载失败' }}</span>
        <button type="button" :disabled="captchaLoading" @click="loadCaptcha()">重新加载</button>
      </div>
    </el-dialog>

    <p class="login-footer">Living Frame · 安全登录</p>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: calc(env(safe-area-inset-top, 0px) + 28px) 24px 30px;
  overflow: hidden;
  background:
    radial-gradient(circle at 80% 0%, rgba(124, 92, 255, 0.22), transparent 30%),
    linear-gradient(160deg, #f7f9ff 0%, #eef3fb 58%, #e8eef8 100%);
}

@media (min-width: 560px) {
  .login-page {
    min-height: calc(100vh - 48px);
  }
}

.login-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(10px);
  pointer-events: none;
}

.glow-one {
  top: -100px;
  right: -80px;
  width: 260px;
  height: 260px;
  background: rgba(99, 122, 255, 0.16);
}

.glow-two {
  bottom: -120px;
  left: -100px;
  width: 280px;
  height: 280px;
  background: rgba(124, 92, 255, 0.12);
}

.login-brand {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  border-radius: 12px;
  color: #ffffff;
  background: linear-gradient(135deg, #4f6bfb, #7c5cff);
  box-shadow: 0 8px 20px rgba(79, 107, 251, 0.28);
  font-size: 12px;
  font-weight: 800;
  letter-spacing: 0.02em;
}

.login-brand > div:last-child {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.login-brand strong {
  color: #1c2638;
  font-size: 13px;
}

.login-brand span {
  color: #9aa3b5;
  font-size: 8px;
  letter-spacing: 0.16em;
}

.login-copy {
  position: relative;
  z-index: 2;
  margin-top: 38px;
}

.login-copy h1 {
  margin: 10px 0 10px;
  color: #172033;
  font-size: 28px;
  font-weight: 760;
  letter-spacing: -0.04em;
  line-height: 1.28;
}

.login-copy p {
  max-width: 290px;
  margin: 0;
  color: #8e98aa;
  font-size: 11px;
  line-height: 1.75;
}

.login-card {
  position: relative;
  z-index: 2;
  margin-top: 28px;
  padding: 22px 20px 18px;
  border: 1px solid rgba(255, 255, 255, 0.9);
  border-radius: 24px;
  background: rgba(255, 255, 255, 0.9);
  box-shadow: 0 18px 46px rgba(46, 66, 108, 0.13);
  backdrop-filter: blur(18px);
}

.login-card-head {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 20px;
}

.login-card-head strong {
  color: #1d2738;
  font-size: 18px;
}

.login-card-head span {
  color: #9aa3b5;
  font-size: 10px;
}

.field :deep(.el-input__wrapper) {
  min-height: 48px;
  padding: 0 14px;
  border: 1px solid #e5eaf2;
  border-radius: 14px;
  background: #f9fbfe;
  box-shadow: none;
}

.field :deep(.el-input__wrapper.is-focus) {
  border-color: #b9c6ff;
  box-shadow: 0 0 0 4px rgba(79, 107, 251, 0.08);
}

.field :deep(.el-input__inner) {
  height: 46px;
  padding: 0;
  border: 0;
  border-radius: 0;
  color: #1f2937;
  background: transparent;
  box-shadow: none;
  font-size: 13px;
}

.captcha-placeholder {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  height: 48px;
  padding: 0 14px;
  border: 1px dashed #e5eaf2;
  border-radius: 14px;
  color: #8d96a8;
  font-size: 10px;
}

.captcha-placeholder button {
  padding: 4px 10px;
  border: 1px solid #e5eaf2;
  border-radius: 10px;
  color: #5d6678;
  background: #ffffff;
  font-size: 10px;
  cursor: pointer;
}

.login-error {
  margin: 0 0 12px;
  padding: 9px 11px;
  border-radius: 10px;
  color: #b24b4b;
  background: #fff3f3;
  font-size: 10px;
  line-height: 1.5;
}

.login-button {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  height: 48px;
  margin-top: 4px;
  border: 0;
  border-radius: 14px;
  color: #ffffff;
  background: linear-gradient(135deg, #4f6bfb, #7658ff);
  box-shadow: 0 12px 26px rgba(79, 107, 251, 0.26);
  font-size: 12px;
  font-weight: 650;
  cursor: pointer;
}

.login-button svg {
  width: 16px;
  height: 16px;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.8;
}

.login-button:disabled {
  opacity: 0.6;
}

.login-footer {
  position: relative;
  z-index: 2;
  margin: auto 0 0;
  padding-top: 22px;
  color: #b3bbc8;
  font-size: 9px;
  letter-spacing: 0.08em;
  text-align: center;
}

.captcha-head {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 0 30px;
  text-align: center;
}

.captcha-head strong {
  color: #172033;
  font-size: 18px;
  font-weight: 700;
}

.captcha-head span {
  color: #8e98aa;
  font-size: 12px;
}

:global(.captcha-dialog.el-dialog) {
  max-width: calc(100vw - 32px);
  padding: 0;
  overflow: hidden;
  border-radius: 24px;
}

:global(.captcha-dialog .el-dialog__header) {
  padding: 26px 20px 0;
  margin-right: 0;
}

:global(.captcha-dialog .el-dialog__headerbtn) {
  top: 18px;
  right: 14px;
}

:global(.captcha-dialog .el-dialog__body) {
  padding: 18px 20px 24px;
}
</style>
