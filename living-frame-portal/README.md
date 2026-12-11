# Living Frame Portal

Living Frame 门户用户端，独立的移动端 Web App，采用 Vue 3 + Vite 编写。

## 特点

- 手机 App / 微信小程序风格
- 底部导航只保留「首页」「我的」
- 每个页面右下角固定圆形客服入口
- 客服入口支持拖拽，并自动保存位置
- 点击客服入口打开客服聊天弹层
- 同一个对话框里向上滑动即可回看全部历史对话
- 用户发送第一条消息时自动创建会话
- 未结束会话优先复用，会话结束前不会创建新会话
- 会话结束后再次咨询才开启新会话
- 会话结束只有两种判定：用户主动结束、5 分钟未回复自动结束
- 两种结束都会弹出评价面板：一次评价覆盖本次对话的所有客服，最高 5 分星标加评论备注
- 用户没有评价的对话按 3 分计入客服评分

## 开发

```bash
npm install
npm run dev
```

默认地址：`http://127.0.0.1:5175`

Vite 将 `/api` 代理到 `VITE_API_PROXY`，未设置时默认代理到 `http://127.0.0.1:8081`。

## 构建

```bash
npm run build
```

产物在 `dist/`。

## 环境变量

`.env.development` / `.env.production`：

```env
# 开发环境走 Vite 代理
VITE_API_BASE_URL=/api

# 打包后的 App 固定访问线上后端，不再提供运行时服务器设置
VITE_API_BASE_URL=https://admin.livingframe.cn/api
```

## Android

需要 Android SDK（安装 Android Studio 自带），首次构建前把 SDK 路径写入 `android/local.properties`：

```properties
sdk.dir=C\:\\Users\\<用户名>\\AppData\\Local\\Android\\Sdk
```

打包：

```bash
npm run build
npx cap sync android
cd android
./gradlew assembleDebug
```

`./gradlew` 首次会下载 Gradle 9.8.2；本机已装同版本区间的 Gradle（如 9.9.1）时也可以直接 `gradle assembleDebug`。

APK 产物在 `android/app/build/outputs/apk/debug/app-debug.apk`。

## 演示账号

```text
biz01 / Biz@123
```

## 页面

- `/login`：门户登录
- `/`：首页
- `/me`：我的
- `/me/profile`：个人资料二级页
- 客服聊天为全局弹层，不占用底部导航

## 我的

- 首页快捷服务只保留「在线客服」「我的工单」
- 「我的」首页只展示头像和昵称
- 个人资料二级页支持修改：
  - 昵称
  - 手机号
  - 邮箱
  - 头像
  - 登录密码
- 二级页不展示角色

客服 API 使用 `/api/biz/cs/tickets`，与后台客服工单模块共用同一套数据。
