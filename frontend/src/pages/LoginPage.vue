<script setup lang="ts">
import { ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, ApiError } from '../api';
import { useSession } from '../session';

const route = useRoute();
const router = useRouter();
const session = useSession();
const ticket = ref('');
const submitting = ref(false);
const errorMessage = ref('');
const localLogin = ref(false);
const username = ref('');
const password = ref('');

async function exchange() {
  if (!ticket.value.trim() || submitting.value) return;
  submitting.value = true;
  errorMessage.value = '';
  try {
    await session.signInWithTicket(ticket.value);
    await continueToCourse();
  } catch (error) {
    const requestId = error instanceof ApiError && error.requestId ? `（请求 ${error.requestId}）` : '';
    errorMessage.value = `${error instanceof Error ? error.message : '登录失败'}${requestId}`;
  } finally {
    submitting.value = false;
  }
}

async function continueToCourse() {
  const redirect = route.query.redirect;
  await router.replace(typeof redirect === 'string' && /^\/(?![\/\\])/.test(redirect)
    ? redirect : '/courses');
}

async function signInLocally() {
  if (submitting.value) return;
  submitting.value = true;
  errorMessage.value = '';
  try {
    await session.signInWithStudentAccount(username.value, password.value);
    await continueToCourse();
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '登录失败，请重试';
  } finally {
    password.value = '';
    submitting.value = false;
  }
}

watch(() => [route.path, route.query.ticket], async ([path, queryTicket], _, onCleanup) => {
  localLogin.value = false;
  errorMessage.value = '';
  ticket.value = typeof queryTicket === 'string' ? queryTicket : '';
  if (ticket.value) {
    await exchange();
  } else if (path === '/login') {
    let current = true;
    onCleanup(() => { current = false; });
    const enabled = await api.localStudentRegistrationEnabled().catch(() => false);
    if (current) localLogin.value = enabled;
  }
}, { immediate: true });
</script>

<template>
  <section class="auth-page page-container" :class="{ 'demo-login': localLogin }">
    <div v-if="localLogin && route.path === '/login'" class="auth-story demo-login-story">
      <p class="eyebrow">CampusEnroll · 学生工作区</p>
      <h1>演示学生登录</h1>
      <p>请使用合成名册中的演示账号。请勿输入真实学校的账号或密码。</p>
    </div>
    <div v-else class="auth-story">
      <p class="eyebrow">统一身份入口</p>
      <h1>从原教务系统，一步进入选课</h1>
      <p>CampusEnroll 不保存你的旧系统密码。一次性 Ticket 完成兑换后，只在本机保存短期访问令牌。</p>
      <ol class="auth-steps">
        <li><span>01</span>在学校教务系统完成登录</li>
        <li><span>02</span>点击“进入智慧选课”获取一次性 Ticket</li>
        <li><span>03</span>安全兑换并进入课程广场</li>
      </ol>
    </div>
    <form v-if="localLogin && route.path === '/login'" class="auth-card" @submit.prevent="signInLocally">
      <h2>登录学生工作区</h2>
      <p v-if="route.query.registered === '1'" role="status">注册成功，请登录。</p>
      <label>用户名 <input v-model.trim="username" autocomplete="username" maxlength="64" required /></label>
      <label>密码 <input v-model="password" type="password" autocomplete="current-password" maxlength="72" required /></label>
      <p v-if="errorMessage" class="alert alert-danger" role="alert">{{ errorMessage }}</p>
      <button class="button button-primary" type="submit" :disabled="submitting">登录</button>
      <RouterLink to="/register">注册学生账号</RouterLink>
      <RouterLink :to="{ path: '/sso', query: { redirect: route.query.redirect } }">使用教务系统 Ticket</RouterLink>
    </form>
    <form v-else class="auth-card" @submit.prevent="exchange">
      <div>
        <p class="eyebrow">SSO Ticket</p>
        <h2>验证登录凭证</h2>
        <p class="muted">正常情况下，Ticket 会由旧教务系统自动附加到跳转链接。</p>
      </div>
      <label>
        一次性 Ticket
        <textarea v-model="ticket" rows="4" autocomplete="one-time-code" placeholder="粘贴开发环境签发的 Ticket" />
      </label>
      <p v-if="errorMessage" class="alert alert-danger" role="alert">{{ errorMessage }}</p>
      <button class="button button-primary" type="submit" :disabled="submitting || !ticket.trim()">
        {{ submitting ? '正在验证…' : '验证并进入' }}
      </button>
      <RouterLink class="back-link" to="/courses">暂不登录，先浏览课程</RouterLink>
    </form>
  </section>
</template>
