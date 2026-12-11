<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { api, ApiError } from '../api';

const router = useRouter();
const enabled = ref<boolean | null>(null);
const busy = ref(false);
const error = ref('');
const form = reactive({ studentNo: '', invitationCode: '', username: '', password: '', confirmation: '' });

onMounted(async () => {
  try {
    enabled.value = await api.localStudentRegistrationEnabled();
  } catch {
    enabled.value = false;
    error.value = '暂时无法检查注册服务，请稍后重试。';
  }
});

async function register() {
  if (!enabled.value || busy.value) return;
  error.value = '';
  if (form.password !== form.confirmation) {
    error.value = '两次输入的密码不一致。';
    return;
  }
  const bytes = new TextEncoder().encode(form.password).length;
  if (form.password.length < 12 || bytes > 72 || form.password.trim().length === 0) {
    error.value = '密码至少 12 个字符，最多 72 个 UTF-8 字节。';
    return;
  }
  busy.value = true;
  try {
    const { studentNo, invitationCode, username, password } = form;
    await api.registerStudent({ studentNo, invitationCode, username, password });
    await router.replace({ path: '/login', query: { registered: '1' } });
  } catch (cause) {
    error.value = cause instanceof ApiError && cause.status === 400
      ? '请核对学号、邀请码、用户名和密码格式。'
      : cause instanceof Error ? cause.message : '注册失败，请重试。';
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <section class="auth-page page-container">
    <div class="auth-story">
      <h1>注册学生账号</h1>
      <p v-if="enabled">使用演示名册分配给你的学号和一次性邀请码。</p>
    </div>
    <form v-if="enabled" class="auth-card" @submit.prevent="register">
      <label>学号 <input v-model.trim="form.studentNo" pattern="[A-Za-z0-9_.\-]{1,32}" maxlength="32" required /></label>
      <label>邀请码 <input v-model.trim="form.invitationCode" type="password" autocomplete="off" minlength="43" maxlength="43" required /></label>
      <label>用户名 <input v-model.trim="form.username" autocomplete="username" pattern="[A-Za-z0-9_.\-]{3,64}" maxlength="64" required /></label>
      <p class="muted">用户名使用 3–64 位英文字母、数字、点、下划线或连字符。</p>
      <label>密码 <input v-model="form.password" type="password" autocomplete="new-password" minlength="12" maxlength="72" required /></label>
      <label>确认密码 <input v-model="form.confirmation" type="password" autocomplete="new-password" minlength="12" maxlength="72" required /></label>
      <p v-if="error" class="alert alert-danger" role="alert">{{ error }}</p>
      <button class="button button-primary" type="submit" :disabled="busy">{{ busy ? '正在注册…' : '注册' }}</button>
      <RouterLink to="/login">返回登录</RouterLink>
    </form>
    <div v-else class="auth-card">
      <p v-if="enabled === null" role="status">正在检查注册服务…</p>
      <p v-else-if="error" role="alert">{{ error }}</p>
      <p v-else>此环境使用教务系统登录。</p>
      <RouterLink to="/login">返回登录</RouterLink>
    </div>
  </section>
</template>
