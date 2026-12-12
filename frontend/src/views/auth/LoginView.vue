<script setup>
import { reactive, ref } from 'vue'
import { navigate } from '../../router/index.js'
import { login, authState } from '../../stores/auth.js'
import { errorText } from '../../shared/view.js'

const props = defineProps({ route: { type: Object, default: () => ({}) } })
const form = reactive({ loginIdentifier: '', password: '' })
const submitted = ref(false)

async function submit() {
  submitted.value = true
  try {
    await login({ ...form })
    form.password = ''
    navigate(props.route?.redirect || '/')
  } catch {
    // 服务端错误已由下方统一转换为中性提示。
  }
}
</script>

<template>
  <main class="login-screen">
    <section class="login-card" aria-labelledby="login-title">
      <span class="eyebrow">FOOD MARKET PLATFORM</span>
      <h1 id="login-title">进入安全工作台</h1>
      <p class="lead">使用已由平台授予固定角色和当前范围的账户登录。组织、市集和责任范围由服务端会话确认。</p>

      <div v-if="submitted && authState.error" class="error-banner" role="alert">
        {{ errorText(authState.error) }}
      </div>

      <form class="login-form" @submit.prevent="submit">
        <div class="field">
          <label for="loginIdentifier">登录标识</label>
          <input id="loginIdentifier" v-model.trim="form.loginIdentifier" autocomplete="username" required maxlength="255" placeholder="请输入登录标识" />
        </div>
        <div class="field">
          <label for="password">密码</label>
          <input id="password" v-model="form.password" autocomplete="current-password" required maxlength="256" type="password" placeholder="请输入密码" />
        </div>
        <button class="button teal" type="submit" :disabled="authState.loading">
          {{ authState.loading ? '正在验证…' : '登录工作台' }}
        </button>
      </form>
      <p style="margin-top: 20px"><a href="#/public/markets">免登录浏览活动期市集</a></p>
    </section>
  </main>
</template>
