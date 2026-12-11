<script setup lang="ts">
import { openChat } from '../chatState'

function contact() {
  openChat()
}
</script>

<template>
  <div class="page-view home-page">
    <section class="home-hero">
      <div class="hero-glow"></div>
      <div class="hero-copy">
        <span class="hero-kicker">LIVING FRAME SERVICE</span>
        <h2>有问题，<br />随时找我们。</h2>
        <button type="button" class="hero-button" @click="contact()">
          开始咨询
          <svg viewBox="0 0 24 24"><path d="M5 12h13M13 6l6 6-6 6" /></svg>
        </button>
      </div>
      <div class="hero-orbit">
        <div class="orbit-ring ring-one"></div>
        <div class="orbit-ring ring-two"></div>
        <div class="orbit-center">
          <svg viewBox="0 0 24 24">
            <path d="M4.8 13.3v-1.5a7.2 7.2 0 0 1 14.4 0v1.5" />
            <rect x="3.5" y="13" width="4.2" height="6.2" rx="2.1" />
            <rect x="16.3" y="13" width="4.2" height="6.2" rx="2.1" />
          </svg>
        </div>
      </div>
    </section>

    <section class="service-status">
      <span class="status-pulse"></span>
      <div class="status-copy">
        <strong>客服在线</strong>
        <span>服务时间 09:00 - 21:00</span>
      </div>
      <span class="status-response">平均响应 1 分钟</span>
    </section>

    <div class="section-title">
      <strong>快捷服务</strong>
      <span>为你精选</span>
    </div>
    <section class="quick-grid">
      <button type="button" class="quick-card" @click="contact()">
        <span class="quick-icon">
          <svg viewBox="0 0 24 24"><path d="M5 6.5h14v9H9l-4 3v-12Z" /><path d="M8.5 10h7M8.5 13h4" /></svg>
        </span>
        <span class="quick-copy">
          <strong>在线客服</strong>
          <span>智能客服接待，可转人工</span>
        </span>
        <svg class="quick-chevron" viewBox="0 0 24 24"><path d="m9 5 7 7-7 7" /></svg>
      </button>
    </section>
  </div>
</template>

<style scoped>
.home-page {
  display: flex;
  flex-direction: column;
  padding-top: calc(env(safe-area-inset-top, 0px) + 22px);
  padding-bottom: calc(76px + env(safe-area-inset-bottom, 0px));
}

.home-hero {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 8px;
  padding: 18px;
  overflow: hidden;
  border-radius: 22px;
  color: #ffffff;
  background:
    radial-gradient(circle at 92% 12%, rgba(124, 92, 255, 0.55), transparent 34%),
    linear-gradient(135deg, #18234a 0%, #253a8f 55%, #4f47d8 100%);
  box-shadow: 0 18px 38px rgba(31, 47, 119, 0.24);
}

.hero-glow {
  position: absolute;
  top: -70px;
  right: -40px;
  width: 150px;
  height: 150px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.2);
  filter: blur(6px);
}

.hero-copy {
  position: relative;
  z-index: 2;
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: flex-start;
  min-width: 0;
}

.hero-kicker {
  color: rgba(255, 255, 255, 0.7);
  font-size: 8px;
  letter-spacing: 0.16em;
}

.hero-copy h2 {
  margin: 7px 0 0;
  font-size: 17px;
  font-weight: 750;
  letter-spacing: -0.03em;
  line-height: 1.24;
}

.hero-button {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  margin-top: 12px;
  padding: 0 12px;
  border: 1px solid rgba(255, 255, 255, 0.28);
  border-radius: 10px;
  color: #ffffff;
  background: rgba(255, 255, 255, 0.16);
  font-size: 10px;
  cursor: pointer;
}

.hero-button svg {
  width: 13px;
  height: 13px;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.8;
}

.hero-orbit {
  position: relative;
  z-index: 2;
  width: 84px;
  height: 84px;
  flex: 0 0 84px;
}

.orbit-ring {
  position: absolute;
  border: 1px solid rgba(255, 255, 255, 0.18);
  border-radius: 50%;
}

.ring-one {
  inset: 4px;
}

.ring-two {
  inset: 18px;
}

.orbit-center {
  position: absolute;
  top: 50%;
  left: 50%;
  display: grid;
  place-items: center;
  width: 42px;
  height: 42px;
  transform: translate(-50%, -50%);
  border: 1px solid rgba(255, 255, 255, 0.34);
  border-radius: 14px;
  color: #ffffff;
  background: rgba(255, 255, 255, 0.18);
  box-shadow: 0 12px 28px rgba(39, 39, 131, 0.24);
  backdrop-filter: blur(8px);
}

.orbit-center svg {
  width: 20px;
  height: 20px;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.5;
}

.service-status {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 12px;
  padding: 12px 14px;
  border: 1px solid #e8edf5;
  border-radius: 15px;
  background: #ffffff;
  box-shadow: 0 8px 20px rgba(48, 66, 103, 0.05);
}

.status-pulse {
  width: 8px;
  height: 8px;
  flex: 0 0 8px;
  border-radius: 50%;
  background: #22b07d;
  box-shadow: 0 0 0 5px rgba(34, 176, 125, 0.1);
}

.status-copy {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 3px;
}

.status-copy strong {
  color: #263042;
  font-size: 11px;
}

.status-copy span {
  color: #9aa3b5;
  font-size: 9px;
}

.status-response {
  padding: 5px 8px;
  border-radius: 7px;
  color: #4f6bfb;
  background: #eef2ff;
  font-size: 9px;
  white-space: nowrap;
}

.quick-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.quick-card {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 13px 12px;
  border: 1px solid #e8eef7;
  border-radius: 16px;
  background: linear-gradient(160deg, #ffffff 0%, #f5f8ff 100%);
  box-shadow: 0 10px 24px rgba(48, 66, 103, 0.07);
  text-align: left;
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease, border-color 0.18s ease;
}

.quick-card:hover {
  transform: translateY(-2px);
  border-color: #d9e3ff;
  box-shadow: 0 14px 30px rgba(79, 107, 251, 0.13);
}

.quick-icon {
  display: grid;
  place-items: center;
  width: 36px;
  height: 36px;
  flex: 0 0 36px;
  border-radius: 12px;
  color: #4f6bfb;
  background: linear-gradient(145deg, #eef2ff, #e1e9ff);
  box-shadow: inset 0 0 0 1px rgba(79, 107, 251, 0.08);
}

.quick-icon svg {
  width: 18px;
  height: 18px;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.6;
}

.quick-copy {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.quick-copy strong {
  overflow: hidden;
  color: #1c2740;
  font-size: 12.5px;
  font-weight: 650;
  letter-spacing: -0.01em;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.quick-copy span {
  overflow: hidden;
  color: #8b95a7;
  font-size: 9px;
  line-height: 1.5;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.quick-chevron {
  width: 13px;
  height: 13px;
  flex: 0 0 13px;
  fill: none;
  stroke: #b9c3d4;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 2;
  transition: transform 0.18s ease, stroke 0.18s ease;
}

.quick-card:hover .quick-chevron {
  transform: translateX(2px);
  stroke: #4f6bfb;
}
</style>
