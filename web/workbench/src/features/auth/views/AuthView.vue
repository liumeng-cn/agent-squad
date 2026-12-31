<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { registerApi } from '../../user/api/userApi'
import { useAuthStore } from '../stores/auth'
import { errorMessage } from '../../../shared/http/http'
import AppIcon from '../../../shared/components/AppIcon.vue'
const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const registering = computed(() => route.name === 'register')
const rememberedPhoneKey = 'squad.auth.rememberedPhone'
const phone = ref(readRememberedPhone())
const verificationCode = ref('')
const busy = ref(false)
const error = ref('')
const notice = ref('')

function readRememberedPhone(): string {
  try {
    return localStorage.getItem(rememberedPhoneKey) ?? ''
  } catch {
    return ''
  }
}

function rememberPhone(value: string) {
  try {
    localStorage.setItem(rememberedPhoneKey, value)
  } catch {
    // 浏览器禁用本地存储时仍允许正常登录。
  }
}

async function submit() {
  if (busy.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    if (registering.value) {
      await registerApi(phone.value.trim(), verificationCode.value.trim())
      await router.replace({ name: 'login' })
      notice.value = '注册成功，请使用手机号登录'
    } else {
      await auth.login(phone.value.trim(), verificationCode.value.trim())
      rememberPhone(phone.value.trim())
      await router.replace({ name: 'chat' })
    }
  } catch (reason) { error.value = errorMessage(reason) }
  finally { busy.value = false }
}
</script>
<template>
  <main class="auth-page">
    <div class="auth-shell">
      <div class="brand">
        <div class="brand-mark"><img src="/brand/squad-icon.svg?v=2" alt="Squad" width="40" height="40" /></div>
        <div class="brand-text"><div class="brand-name">Squad</div><div class="brand-sub">业务助手工作台</div></div>
      </div>
      <form class="auth-card" @submit.prevent="submit">
        <h1>{{ registering ? '创建账号' : '欢迎回来' }}</h1>
        <p class="description">{{ registering ? '使用手机号开启新的协作' : '登录后继续你的对话' }}</p>
        <label>{{ registering ? '手机号' : '账号 / 手机号' }}<input v-model="phone" :type="registering ? 'tel' : 'text'" :autocomplete="registering ? 'tel' : 'username'" :inputmode="registering ? 'tel' : 'text'" :pattern="registering ? '1[3-9][0-9]{9}' : '(1[3-9][0-9]{9}|[a-zA-Z][a-zA-Z0-9_-]{2,31})'" :maxlength="registering ? 11 : 32" :placeholder="registering ? '请输入手机号' : '请输入手机号或 admin'" required /></label>
        <label>验证码<input v-model="verificationCode" autocomplete="one-time-code" inputmode="numeric" maxlength="4" placeholder="请输入验证码" required /></label>
        <p class="hint"><AppIcon name="info" :size="13" />当前为测试模式，验证码为 8888</p>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
        <p v-if="notice" class="notice" role="status">{{ notice }}</p>
        <button class="submit" :disabled="busy">{{ busy ? '正在处理…' : registering ? '注册' : '登录' }}</button>
        <p class="switch">{{ registering ? '已有账号？' : '还没有账号？' }}<RouterLink :to="{ name: registering ? 'login' : 'register' }" @click="error = ''; notice = ''">{{ registering ? '去登录' : '注册账号' }}</RouterLink></p>
      </form>
      <p class="auth-foot">基于已授权的知识库与工具，回答业务问题并给出可追溯依据</p>
    </div>
  </main>
</template>
<style scoped>
.auth-page { min-height: 100dvh; display: grid; place-items: center; box-sizing: border-box; padding: 40px 24px; background: radial-gradient(900px 460px at 50% -10%, var(--ds-primary-soft), transparent 70%), var(--ds-bg); color: var(--ds-text); font-family: var(--ds-font); }
.auth-shell { width: 100%; max-width: 400px; }
.brand { display: flex; align-items: center; justify-content: center; gap: 10px; margin-bottom: 22px; }
.brand-mark { width: 40px; height: 40px; display: grid; place-items: center; }
.brand-mark img { width: 100%; height: 100%; display: block; filter: drop-shadow(0 3px 8px rgba(15, 23, 42, .10)); }
.brand-name { font-size: 16px; font-weight: 650; letter-spacing: .2px; }
.brand-sub { font-size: 11.5px; color: var(--ds-text-muted); margin-top: 1px; }
.auth-card { padding: 30px 30px 26px; background: var(--ds-surface); border: 1px solid var(--ds-border-2); border-radius: var(--ds-radius-xl); box-shadow: var(--ds-shadow-pop); }
h1 { font-size: 21px; font-weight: 620; margin: 0 0 6px; }
.description { font-size: 12.5px; color: var(--ds-text-muted); margin: 0 0 26px; }
label { display: block; font-size: 12.5px; font-weight: 550; color: var(--ds-text-body); margin-top: 18px; }
input { display: block; width: 100%; box-sizing: border-box; height: 42px; margin-top: 8px; padding: 0 13px; border: 1px solid var(--ds-border-3); border-radius: var(--ds-radius-md); background: var(--ds-surface); color: var(--ds-text); font: inherit; font-size: 13.5px; outline: 0; }
input::placeholder { color: var(--ds-text-muted); }
input:focus { border-color: var(--ds-primary-border); box-shadow: var(--ds-focus); }
.hint { display: flex; align-items: center; gap: 6px; margin: 16px 0 0; padding: 8px 11px; border-radius: var(--ds-radius-sm); background: var(--ds-primary-soft); color: var(--ds-primary); font-size: 11.5px; }
.error, .notice { font-size: 12.5px; margin: 12px 0 0; padding: 8px 11px; border-radius: var(--ds-radius-sm); }
.error { color: var(--ds-danger); background: var(--ds-danger-soft); }
.notice { color: var(--ds-success); background: var(--ds-success-soft); }
.submit { width: 100%; height: 42px; margin-top: 22px; border: 0; border-radius: var(--ds-radius-md); background: var(--ds-primary); color: #fff; font: inherit; font-size: 13.5px; font-weight: 550; box-shadow: 0 2px 6px rgba(47, 75, 255, .20); }
.submit:hover:not(:disabled) { background: var(--ds-primary-hover); }
.submit:disabled { background: var(--ds-primary-disabled); box-shadow: none; }
.switch { text-align: center; margin: 22px 0 0; font-size: 12px; color: var(--ds-text-muted); }
.switch a { color: var(--ds-primary); margin-left: 6px; text-decoration: none; }
.switch a:hover { text-decoration: underline; }
.auth-foot { margin: 20px 0 0; text-align: center; font-size: 11.5px; color: var(--ds-text-muted); }
</style>
